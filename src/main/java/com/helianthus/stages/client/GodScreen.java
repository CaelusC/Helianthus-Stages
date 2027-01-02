package com.helianthus.stages.client;

import com.helianthus.core.time.Clock;
import com.helianthus.gods.rule.GodView;
import com.helianthus.stages.HelianthusStages;
import com.helianthus.stages.network.DebtTransferPacket;
import com.helianthus.stages.network.GodAnswerPacket;
import com.helianthus.stages.network.GodTithePacket;
import com.helianthus.stages.network.GodTributePacket;
import com.helianthus.stages.network.HelianthusNetwork;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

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
    private static final int AMOUNT_STEP = 5;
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
    private Button tithe;
    // The choice for a debt transfer
    private UUID helper;
    private int amount;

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
        tithe = null;
        if (tab == Tab.DEBTS)
        {
            state.view().tithe().ifPresent(price -> tithe = addRenderableWidget(Button.builder(text("debts.tithe", price.cost(), price.debt()),
                    pressed -> HelianthusNetwork.CHANNEL.sendToServer(new GodTithePacket()))
                    .bounds(left + PADDING, top + PANEL_HEIGHT - PADDING - BUTTON_HEIGHT, inner, BUTTON_HEIGHT).build()));
            addTransferButtons(inner);
            updateButtons();
        }
        if (tab == Tab.REQUEST && state.view().request().isPresent())
            addRenderableWidget(Button.builder(text("request.give"), pressed -> HelianthusNetwork.CHANNEL.sendToServer(new GodTributePacket()))
                    .bounds(left + PADDING, top + PANEL_HEIGHT - PADDING - BUTTON_HEIGHT, inner, BUTTON_HEIGHT).build());
    }

    // Above the tithe: the answer to a request of another player, or a request of one's own
    private void addTransferButtons(int inner)
    {
        int y = transferTop();
        if (state.view().transfer().isPresent())
        {
            String token = state.view().transfer().get().token();
            addRenderableWidget(Button.builder(text("transfer.accept"), pressed -> HelianthusNetwork.CHANNEL.sendToServer(DebtTransferPacket.answer(token, true)))
                    .bounds(left + PADDING, y, inner / 2 - 2, BUTTON_HEIGHT).build());
            addRenderableWidget(Button.builder(text("transfer.decline"), pressed -> HelianthusNetwork.CHANNEL.sendToServer(DebtTransferPacket.answer(token, false)))
                    .bounds(left + PADDING + inner / 2 + 2, y, inner / 2 - 2, BUTTON_HEIGHT).build());
            return;
        }
        List<PlayerInfo> others = others();
        int min = state.view().transferMin();
        if (others.isEmpty() || owed() < min)
            return;
        PlayerInfo target = others.stream().filter(other -> other.getProfile().getId().equals(helper)).findFirst().orElse(others.get(0));
        helper = target.getProfile().getId();
        amount = Mth.clamp(amount, min, owed());
        addRenderableWidget(Button.builder(Component.literal(target.getProfile().getName()), pressed -> {
            helper = others.get((others.indexOf(target) + 1) % others.size()).getProfile().getId();
            rebuildWidgets();
        }).bounds(left + PADDING, y, 92, BUTTON_HEIGHT).build());
        addRenderableWidget(Button.builder(text("transfer.amount", amount), pressed -> {
            amount = amount >= owed() ? min : Math.min(owed(), amount + AMOUNT_STEP);
            rebuildWidgets();
        }).bounds(left + PADDING + 94, y, 56, BUTTON_HEIGHT).build());
        addRenderableWidget(Button.builder(text("transfer.ask"), pressed -> HelianthusNetwork.CHANNEL.sendToServer(DebtTransferPacket.offer(helper, amount)))
                .bounds(left + PADDING + 152, y, inner - 152, BUTTON_HEIGHT).build());
    }

    // The debt to the god of this altar
    private int owed()
    {
        return state.view().debts().stream().filter(debt -> debt.godName().equals(state.view().godName())).mapToInt(GodView.Debt::amount).findFirst().orElse(0);
    }

    private List<PlayerInfo> others()
    {
        return minecraft.getConnection().getOnlinePlayers().stream().filter(other -> !other.getProfile().getId().equals(minecraft.player.getUUID()))
                .sorted(Comparator.comparing(other -> other.getProfile().getName())).toList();
    }

    private int transferTop()
    {
        return top + PANEL_HEIGHT - PADDING - BUTTON_HEIGHT - (state.view().tithe().isPresent() ? BUTTON_HEIGHT + 2 : 0);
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
        if (tithe != null)
            tithe.active = owed() > 0 && state.view().tithe().filter(price -> state.secondsLeft(price.millisLeft()) == 0).isPresent();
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
            case DEBTS -> debtRows(state.view());
        };
    }

    private List<Row> debtRows(GodView view)
    {
        List<Row> rows = new ArrayList<>();
        view.transfer().filter(transfer -> state.secondsLeft(transfer.millisLeft()) > 0).ifPresent(transfer -> {
            rows.add(new Row(transfer.fromName() + ": " + transfer.amount() + " / " + transfer.godName(), transfer.color(),
                    text("transfer.left", time(state.secondsLeft(transfer.millisLeft())))));
            rows.add(new Row("", "white", transfer.millisDue() > 0 ? text("transfer.added_due", transfer.added(), time(state.secondsLeft(transfer.millisDue())))
                    : text("transfer.added", transfer.added())));
        });
        view.debts().forEach(debt -> rows.add(new Row(debt.godName(), debt.color(), debt(debt))));
        view.curse().ifPresent(curse -> {
            String color = LedgerPlaqueScreen.tierColor(curse.tier()).getName();
            rows.add(new Row(curse.name(), color, Component.literal(curse.upside()).withStyle(ChatFormatting.GREEN)));
            rows.add(new Row("", color, Component.literal(curse.downside()).withStyle(ChatFormatting.RED)));
        });
        view.tithe().ifPresent(price -> {
            long wait = state.secondsLeft(price.millisLeft());
            if (wait > 0 || price.surchargePercent() > 0)
                rows.add(new Row(text("debts.surcharge", price.surchargePercent()).getString(), "gray",
                        wait > 0 ? text("debts.tithe_wait", time(wait)) : Component.empty()));
        });
        return rows;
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
        int bottom = tab == Tab.DEBTS ? transferTop() : top + PANEL_HEIGHT - PADDING;
        return (bottom - contentTop()) / ROW_HEIGHT;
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
