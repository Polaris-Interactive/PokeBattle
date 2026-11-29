package com.astralrealms.poke.battle.api.raid;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.jetbrains.annotations.Nullable;

/**
 * A raid to start ({@link RaidService#start}): 1 to {@link #MAX_PLAYERS} players on this server against one boss.
 * Joining late is not possible.
 *
 * @param tag opaque to PokeBattle, given back by every raid event and on each player's {@code BattleEndEvent}; null
 *            for none
 */
public record RaidRequest(List<RaidPlayer> players, RaidBoss boss, RaidRules rules, @Nullable String tag) {

    public static final int MAX_PLAYERS = 4;
    /** The worker format every player's battle runs in. */
    public static final String FORMAT = "polarisraid";

    public RaidRequest {
        players = players == null ? List.of() : List.copyOf(players);
        if (players.isEmpty() || players.size() > MAX_PLAYERS)
            throw new IllegalArgumentException("A raid has 1 to " + MAX_PLAYERS + " players, got " + players.size());
        Set<Object> seen = new HashSet<>();
        for (RaidPlayer player : players)
            if (!seen.add(player.player().getUniqueId()))
                throw new IllegalArgumentException("A player joins a raid once");
        if (boss == null || rules == null)
            throw new IllegalArgumentException("A raid needs a boss and rules");
    }
}
