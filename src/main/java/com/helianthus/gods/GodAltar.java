package com.helianthus.gods;

import javax.annotation.Nullable;

// A block entity that belongs to one god. Null until an operator binds it
public interface GodAltar
{
    @Nullable
    String god();

    void setGod(@Nullable String god);
}
