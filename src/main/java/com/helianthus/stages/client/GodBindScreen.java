package com.helianthus.stages.client;

import com.helianthus.stages.HelianthusStages;
import com.helianthus.stages.network.GodBindPacket;
import com.helianthus.stages.network.GodBindScreenPacket;
import com.helianthus.stages.network.HelianthusNetwork;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * Lets an operator pick the god of a Godly Altar. Closing it leaves the altar unbound, and a right-click opens it again.
 */
public final class GodBindScreen extends Screen
{
    private static final int TOP = 50;
    private static final int BUTTON_WIDTH = 150;
    private static final int ROW_HEIGHT = 24;

    private final BlockPos pos;
    private final List<GodBindScreenPacket.Choice> gods;

    private GodBindScreen(BlockPos pos, List<GodBindScreenPacket.Choice> gods)
    {
        super(text("title"));
        this.pos = pos;
        this.gods = gods;
    }

    public static void open(BlockPos pos, List<GodBindScreenPacket.Choice> gods)
    {
        Minecraft.getInstance().setScreen(new GodBindScreen(pos, gods));
    }

    @Override
    protected void init()
    {
        int rows = Math.max(1, (height - TOP) / ROW_HEIGHT);
        int columns = (gods.size() + rows - 1) / rows;
        int left = (width - columns * (BUTTON_WIDTH + 4)) / 2;
        for (int i = 0; i < gods.size(); i++)
        {
            GodBindScreenPacket.Choice god = gods.get(i);
            ChatFormatting color = ChatFormatting.getByName(god.color());
            Component name = Component.literal(god.name()).withStyle(color == null ? ChatFormatting.WHITE : color);
            addRenderableWidget(Button.builder(name, pressed -> bind(god))
                    .bounds(left + i / rows * (BUTTON_WIDTH + 4), TOP + i % rows * ROW_HEIGHT, BUTTON_WIDTH, 20).build());
        }
    }

    private void bind(GodBindScreenPacket.Choice god)
    {
        HelianthusNetwork.CHANNEL.sendToServer(new GodBindPacket(pos, god.id()));
        onClose();
    }

    @Override
    public boolean isPauseScreen()
    {
        return false;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick)
    {
        renderBackground(graphics);
        graphics.drawCenteredString(font, title, width / 2, 18, 0xFFFFFF);
        graphics.drawCenteredString(font, text(gods.isEmpty() ? "none" : "hint"), width / 2, 32, 0xAAAAAA);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    private static Component text(String key)
    {
        return Component.translatable("gui." + HelianthusStages.MODID + ".god_bind." + key);
    }
}
