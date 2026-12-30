package com.helianthus.core.bridge;

// Server-scoped stages. Without a stage mod, changes are ignored and no stage is ever present.
public interface StageBridge extends ModBridge
{
    void addServerStage(String stage);

    void removeServerStage(String stage);

    boolean serverHasStage(String stage);
}
