package com.helianthus.stages.block;

import net.minecraft.util.StringRepresentable;

import java.util.Locale;

/**
 * What an altar looks like. Purely visual: the block entity derives it from the ceremony and never reads it back.
 */
public enum AltarState implements StringRepresentable
{
    IDLE(3), ACTIVE(13), SEALED(0), COMPLETE(10);

    private final int light;

    AltarState(int light)
    {
        this.light = light;
    }

    public int light()
    {
        return light;
    }

    @Override
    public String getSerializedName()
    {
        return name().toLowerCase(Locale.ROOT);
    }
}
