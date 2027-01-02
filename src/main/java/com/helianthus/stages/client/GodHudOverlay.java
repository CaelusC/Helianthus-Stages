package com.helianthus.stages.client;

import com.helianthus.gods.rule.GodHud;
import com.helianthus.stages.HelianthusStages;
import com.helianthus.stages.network.ClientSyncCache;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;

/**
 * Two small lines in the top left corner: the debt, a warning when a limit is close and the time left for the global request, then the debt tier.
 */
public final class GodHudOverlay implements IGuiOverlay
{
    public static final String ID = "gods";

    private static final int MARGIN = 4;
    private static final float SCALE = 0.75F;

    @Override
    public void render(ForgeGui gui, GuiGraphics graphics, float partialTick, int screenWidth, int screenHeight)
    {
        Minecraft minecraft = Minecraft.getInstance();
        GodHud hud = ClientSyncCache.getGodHud();
        if (minecraft.player == null || minecraft.options.hideGui || minecraft.options.renderDebug || hud.debt() == 0 && hud.request().isEmpty())
            return;

        MutableComponent line = Component.empty();
        if (hud.debt() > 0)
            line.append(text("debt", hud.debt()).withStyle(ChatFormatting.GRAY));
        hud.warning().ifPresent(warning -> {
            long left = ClientSyncCache.godHudMillisLeft(warning.at());
            MutableComponent limit = text("limit", warning.godName(), warning.amount(), warning.cap());
            limit.append(" ").append(warning.overdue() || left == 0 ? text("overdue") : text("due", time(left)));
            line.append("  ").append(limit.withStyle(warning.overdue() || left == 0 ? ChatFormatting.RED : ChatFormatting.YELLOW));
        });
        hud.request().ifPresent(request -> line.append(hud.debt() > 0 ? "  " : "")
                .append(text("request", request.godName(), time(ClientSyncCache.godHudMillisLeft(request.at()))).withStyle(ChatFormatting.GOLD)));

        graphics.pose().pushPose();
        graphics.pose().scale(SCALE, SCALE, 1);
        graphics.drawString(minecraft.font, line, (int) (MARGIN / SCALE), (int) (MARGIN / SCALE), 0xFFFFFF);
        hud.curse().ifPresent(curse -> {
            MutableComponent tier = Component.literal(curse.name()).withStyle(LedgerPlaqueScreen.tierColor(curse.tier()));
            if (!curse.upside().isEmpty())
                tier.append("  ").append(Component.literal(curse.upside()).withStyle(ChatFormatting.GREEN));
            tier.append("  ").append(Component.literal(curse.downside()).withStyle(ChatFormatting.RED));
            graphics.drawString(minecraft.font, tier, (int) (MARGIN / SCALE), (int) (MARGIN / SCALE) + minecraft.font.lineHeight + 1, 0xFFFFFF);
        });
        graphics.pose().popPose();
    }

    // Rounded up, so the last minute is not shown as 0
    private static String time(long millis)
    {
        long minutes = (millis + 59_999) / 60_000;
        return minutes >= 60 ? minutes / 60 + "h " + minutes % 60 + "m" : minutes + "m";
    }

    private static MutableComponent text(String key, Object... args)
    {
        return Component.translatable("gui." + HelianthusStages.MODID + ".god_hud." + key, args);
    }
}
