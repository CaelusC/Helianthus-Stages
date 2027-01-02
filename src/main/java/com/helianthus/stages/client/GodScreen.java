package com.helianthus.stages.client;

import com.helianthus.core.time.Clock;
import com.helianthus.gods.rule.GodView;
import com.helianthus.stages.HelianthusStages;
import com.helianthus.stages.network.GodAnswerPacket;
import com.helianthus.stages.network.GodTithePacket;
import com.helianthus.stages.network.GodTributePacket;
import com.helianthus.stages.network.HelianthusNetwork;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.List;
import java.util.Locale;

/**
 * A god's offer, and the player's active pacts and debts, and the request to the server, in four tabs. The server decides everything; this only shows it.
 */
public final class GodScreen extends Screen
{
    private enum Tab
    {
        OFFER, PACTS, DEBTS, REQUEST
    }

    private record Row(String label, String color, Component value)
    {
    }

    private static final int PANEL_WIDTH = 260;
    private static final int PANEL_HEIGHT = 200;
    private static final int PADDING = 8;
    private static final int BUTTON_HEIGHT = 20;
    private static final int ROW_HEIGHT = 12;
    private static final int BACKGROUND = 0xE0101010;
    private static final int TEXT_COLOR = 0xFFFFFF;
    private static final int MUTED_COLOR = 0xAAAAAA;
    private static final int GOOD_COLOR = 0x55FF55;
    private static final int BAD_COLOR = 0xFF5555;

    private final GodScreenState state;
    private Tab tab = Tab.OFFER;
    private int scroll;
    private int left;
    private int top;
    private Button accept;
    private Button decline;

    private GodScreen(GodView view)
    {
        super(Component.literal(view.godName()));
        state = new GodScreenState(Clock.SYSTEM, view);
    }

    public static void receive(GodView view, boolean open)
    {
        Minecraft minecraft = Minecraft.getInstance();
        if (open)
            minecraft.setScreen(new GodScreen(view));
        else if (minecraft.screen instanceof GodScreen screen)
        {
            screen.state.update(view);
            screen.rebuildWidgets();
        }
    }

    @Override
    protected void init()
    {
        left = (width - PANEL_WIDTH) / 2;
        top = (height - PANEL_HEIGHT) / 2;
        int inner = PANEL_WIDTH - 2 * PADDING;

        int tabWidth = inner / Tab.values().length;
        for (Tab target : Tab.values())
        {
            Button button = addRenderableWidget(Button.builder(text("tab." + key(target)), pressed -> select(target))
                    .bounds(left + PADDING + target.ordinal() * tabWidth, top + 22, tabWidth - 2, BUTTON_HEIGHT).build());
            button.active = target != tab;
        }

        accept = null;
        decline = null;
        if (tab == Tab.OFFER)
            state.view().offer().ifPresent(offer -> {
                int y = top + PANEL_HEIGHT - PADDING - BUTTON_HEIGHT;
                accept = addRenderableWidget(Button.builder(Component.literal(offer.acceptLabel()), pressed -> answer(true))
                        .bounds(left + PADDING, y, inner / 2 - 2, BUTTON_HEIGHT).build());
                decline = addRenderableWidget(Button.builder(Component.literal(offer.declineLabel()), pressed -> answer(false))
                        .bounds(left + PADDING + inner / 2 + 2, y, inner / 2 - 2, BUTTON_HEIGHT).build());
                updateButtons();
            });
        if (tab == Tab.DEBTS)
            state.view().tithe().ifPresent(tithe -> addRenderableWidget(Button.builder(text("debts.tithe", tithe.cost(), tithe.debt()),
                    pressed -> HelianthusNetwork.CHANNEL.sendToServer(new GodTithePacket()))
                    .bounds(left + PADDING, top + PANEL_HEIGHT - PADDING - BUTTON_HEIGHT, inner, BUTTON_HEIGHT).build()));
        if (tab == Tab.REQUEST && state.view().request().isPresent())
            addRenderableWidget(Button.builder(text("request.give"), pressed -> HelianthusNetwork.CHANNEL.sendToServer(new GodTributePacket()))
                    .bounds(left + PADDING, top + PANEL_HEIGHT - PADDING - BUTTON_HEIGHT, inner, BUTTON_HEIGHT).build());
    }

    private Component debt(GodView.Debt debt)
    {
        if (debt.amount() == 0)
            return text("debts.clear");
        if (debt.cap() == 0)
            return text("debts.owed", debt.amount());
        long seconds = state.secondsLeft(debt.millisLeft());
        return seconds > 0 ? text("debts.limit", debt.amount(), debt.cap(), time(seconds)) : text("debts.overdue", debt.amount(), debt.cap());
    }

    private void select(Tab target)
    {
        tab = target;
        scroll = 0;
        rebuildWidgets();
    }

    private void answer(boolean accepted)
    {
        state.answer().ifPresent(token -> HelianthusNetwork.CHANNEL.sendToServer(new GodAnswerPacket(token, accepted)));
        updateButtons();
    }

    private void updateButtons()
    {
        if (accept != null)
            accept.active = decline.active = state.canAnswer();
    }

    @Override
    public void tick()
    {
        updateButtons();
    }

    // Offers and pacts keep running, also in singleplayer
    @Override
    public boolean isPauseScreen()
    {
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta)
    {
        scroll = Mth.clamp(scroll - (int) Math.signum(delta), 0, Math.max(0, rows().size() - visibleRows()));
        return true;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick)
    {
        renderBackground(graphics);
        GodView view = state.view();
        graphics.fill(left, top, left + PANEL_WIDTH, top + PANEL_HEIGHT, BACKGROUND);
        graphics.renderOutline(left, top, PANEL_WIDTH, PANEL_HEIGHT, 0xFF000000 | color(view.color()));
        graphics.drawCenteredString(font, view.godName(), width / 2, top + PADDING, color(view.color()));
        if (tab == Tab.OFFER)
            renderOffer(graphics, view);
        else if (tab == Tab.REQUEST)
            renderRequest(graphics, view);
        else
            renderRows(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    private void renderOffer(GuiGraphics graphics, GodView view)
    {
        int y = contentTop();
        if (view.offer().isPresent())
        {
            GodView.Offer offer = view.offer().get();
            long seconds = state.secondsLeft(offer.millisLeft());
            y = paragraph(graphics, Component.literal(offer.dealName()).withStyle(ChatFormatting.BOLD), y, TEXT_COLOR);
            y = paragraph(graphics, Component.literal(offer.pitch()), y, TEXT_COLOR);
            y = paragraph(graphics, Component.literal(offer.gainLine()), y, GOOD_COLOR);
            y = paragraph(graphics, Component.literal(offer.costLine()), y, MUTED_COLOR);
            y = paragraph(graphics, seconds > 0 ? text("offer.expires", time(seconds)) : text("notice.offer_closed"), y, seconds > 0 ? MUTED_COLOR : BAD_COLOR);
        }
        if (view.notice() == GodView.Notice.NONE && view.offer().isEmpty())
            paragraph(graphics, text("offer.none"), y, MUTED_COLOR);
        else if (view.notice() != GodView.Notice.NONE && view.notice() != GodView.Notice.OFFERED)
            paragraph(graphics, text("notice." + key(view.notice()), view.detail()), y, switch (view.notice())
            {
                case ACCEPTED -> GOOD_COLOR;
                case LOCKED, REFUSED, OFFER_CLOSED -> BAD_COLOR;
                default -> MUTED_COLOR;
            });
    }

    private void renderRequest(GuiGraphics graphics, GodView view)
    {
        int y = contentTop();
        if (view.request().isEmpty())
        {
            paragraph(graphics, text("request.none"), y, MUTED_COLOR);
            return;
        }
        GodView.Request request = view.request().get();
        y = paragraph(graphics, Component.literal(request.godName() + ": " + request.name()).withStyle(ChatFormatting.BOLD), y, color(request.color()));
        y = paragraph(graphics, Component.literal(request.text()), y, TEXT_COLOR);
        y = paragraph(graphics, text("request.progress", request.given(), request.tribute()), y, GOOD_COLOR);
        y = paragraph(graphics, text("request.penalty", request.penalty()), y, BAD_COLOR);
        paragraph(graphics, text("pacts.left", time(state.secondsLeft(request.millisLeft()))), y, MUTED_COLOR);
    }

    private void renderRows(GuiGraphics graphics)
    {
        List<Row> rows = rows();
        int y = contentTop();
        if (rows.isEmpty())
            paragraph(graphics, text(key(tab) + ".none"), y, MUTED_COLOR);
        // An update can leave fewer rows than were scrolled past
        scroll = Mth.clamp(scroll, 0, Math.max(0, rows.size() - visibleRows()));
        for (Row row : rows.subList(scroll, Math.min(rows.size(), scroll + visibleRows())))
        {
            int right = left + PANEL_WIDTH - PADDING - font.width(row.value());
            graphics.drawString(font, font.plainSubstrByWidth(row.label(), right - left - 2 * PADDING), left + PADDING, y, color(row.color()));
            graphics.drawString(font, row.value(), right, y, TEXT_COLOR);
            y += ROW_HEIGHT;
        }
    }

    private List<Row> rows()
    {
        return switch (tab)
        {
            case OFFER, REQUEST -> List.of();
            case PACTS -> state.view().pacts().stream().map(pact -> new Row(pact.godName() + ": " + pact.dealName(), pact.color(),
                    text("pacts.left", time(state.secondsLeft(pact.millisLeft()))))).toList();
            case DEBTS -> state.view().debts().stream().map(debt -> new Row(debt.godName(), debt.color(), debt(debt))).toList();
        };
    }

    private int paragraph(GuiGraphics graphics, Component content, int y, int color)
    {
        int inner = PANEL_WIDTH - 2 * PADDING;
        graphics.drawWordWrap(font, content, left + PADDING, y, inner, color);
        return y + font.split(content, inner).size() * font.lineHeight + 4;
    }

    private int contentTop()
    {
        return top + 22 + BUTTON_HEIGHT + 6;
    }

    private int visibleRows()
    {
        int button = tab == Tab.DEBTS && state.view().tithe().isPresent() ? BUTTON_HEIGHT + PADDING : 0;
        return (top + PANEL_HEIGHT - PADDING - button - contentTop()) / ROW_HEIGHT;
    }

    private static int color(String name)
    {
        ChatFormatting format = ChatFormatting.getByName(name);
        return format == null || format.getColor() == null ? TEXT_COLOR : format.getColor();
    }

    private static String time(long seconds)
    {
        return seconds < 3600 ? String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)
                : String.format(Locale.ROOT, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60);
    }

    private static String key(Enum<?> value)
    {
        return value.name().toLowerCase(Locale.ROOT);
    }

    private static Component text(String key, Object... args)
    {
        return Component.translatable("gui." + HelianthusStages.MODID + ".god." + key, args);
    }
}
