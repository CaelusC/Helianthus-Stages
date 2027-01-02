package com.helianthus.stages.client;

import com.helianthus.gods.rule.Ledger;
import com.helianthus.stages.HelianthusStages;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The debts of the houses, the players who owe the most, and what each god is owed. Shows one snapshot and changes nothing.
 */
public final class LedgerPlaqueScreen extends Screen
{
    private record Row(Component left, Component right)
    {
    }

    private static final int PANEL_WIDTH = 300;
    private static final int PANEL_HEIGHT = 200;
    private static final int PADDING = 8;
    private static final int ROW_HEIGHT = 12;
    private static final int TITLE_HEIGHT = 24;
    private static final int BACKGROUND = 0xF0141414;
    private static final int TRIM = 0xFFB08D3C;
    private static final int FORSAKEN_TRIM = 0xFFD03030;
    private static final ChatFormatting[] TIER_COLORS = {ChatFormatting.GRAY, ChatFormatting.YELLOW, ChatFormatting.GOLD, ChatFormatting.RED, ChatFormatting.DARK_RED};

    private final Ledger ledger;
    private final List<Row> rows;
    private int scroll;

    private LedgerPlaqueScreen(Ledger ledger)
    {
        super(text("title"));
        this.ledger = ledger;
        this.rows = rows(ledger);
    }

    public static void open(Ledger ledger)
    {
        Minecraft.getInstance().setScreen(new LedgerPlaqueScreen(ledger));
    }

    static ChatFormatting tierColor(int tier)
    {
        return TIER_COLORS[Mth.clamp(tier, 0, TIER_COLORS.length - 1)];
    }

    private static List<Row> rows(Ledger ledger)
    {
        List<Row> rows = new ArrayList<>();
        rows.add(header("houses"));
        for (Ledger.House house : ledger.houses())
            rows.add(new Row(house.name().isEmpty() ? text("no_house") : Component.literal(house.name()),
                    text("house", house.debt(), String.format(Locale.ROOT, "%.1f", house.average()), house.tributes())));
        rows.add(new Row(Component.empty(), Component.empty()));
        rows.add(header("debtors"));
        if (ledger.debtors().isEmpty())
            rows.add(new Row(text("nobody").withStyle(ChatFormatting.GRAY), Component.empty()));
        for (Ledger.Debtor debtor : ledger.debtors())
            rows.add(new Row(Component.literal(debtor.name()), Component.literal(debtor.debt() + "  ")
                    .append(Component.literal(debtor.tierName()).withStyle(tierColor(debtor.tier())))));
        rows.add(new Row(Component.empty(), Component.empty()));
        rows.add(header("gods"));
        for (Ledger.Creditor god : ledger.gods())
        {
            ChatFormatting color = ChatFormatting.getByName(god.color());
            rows.add(new Row(Component.literal(god.name()).withStyle(color == null ? ChatFormatting.WHITE : color), text("god", god.debt(), god.debtors())));
        }
        return rows;
    }

    private static Row header(String key)
    {
        return new Row(text(key).withStyle(ChatFormatting.GOLD), text(key + ".columns").withStyle(ChatFormatting.DARK_GRAY));
    }

    @Override
    public boolean isPauseScreen()
    {
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta)
    {
        scroll = Mth.clamp(scroll - (int) Math.signum(delta), 0, Math.max(0, rows.size() - visibleRows()));
        return true;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick)
    {
        renderBackground(graphics);
        int left = (width - PANEL_WIDTH) / 2;
        int top = (height - PANEL_HEIGHT) / 2;
        int trim = ledger.forsaken() ? FORSAKEN_TRIM : TRIM;
        graphics.fill(left, top, left + PANEL_WIDTH, top + PANEL_HEIGHT, BACKGROUND);
        graphics.renderOutline(left, top, PANEL_WIDTH, PANEL_HEIGHT, trim);
        graphics.drawCenteredString(font, title, width / 2, top + PADDING, trim);
        int y = top + TITLE_HEIGHT;
        for (Row row : rows.subList(scroll, Math.min(rows.size(), scroll + visibleRows())))
        {
            graphics.drawString(font, row.left(), left + PADDING, y, 0xFFFFFF);
            graphics.drawString(font, row.right(), left + PANEL_WIDTH - PADDING - font.width(row.right()), y, 0xFFFFFF);
            y += ROW_HEIGHT;
        }
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    private static int visibleRows()
    {
        return (PANEL_HEIGHT - TITLE_HEIGHT - PADDING) / ROW_HEIGHT;
    }

    private static MutableComponent text(String key, Object... args)
    {
        return Component.translatable("gui." + HelianthusStages.MODID + ".ledger." + key, args);
    }
}
