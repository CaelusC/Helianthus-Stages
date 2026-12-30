package com.helianthus.core.bridge;

import java.util.Optional;

// Team lookup, generic over the player type so logic using it needs no Minecraft classes.
// Without a team mod no player has a team.
public interface TeamBridge<P> extends ModBridge
{
    Optional<String> getTeamShortName(P player);
}
