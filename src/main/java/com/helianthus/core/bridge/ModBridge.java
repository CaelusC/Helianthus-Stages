package com.helianthus.core.bridge;

// Wraps an optional mod. Every call must be safe, and do nothing, while that mod is absent.
public interface ModBridge
{
    boolean isAvailable();
}
