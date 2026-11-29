package com.astralrealms.poke.battle.api.raid;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

/**
 * How a raid ended.
 *
 * @param reason why, for the logs ({@code victory}, {@code host stopping}...)
 * @param turns  turns played
 * @param tag    the request's tag; null when it had none, and in a result read back from Redis
 *               ({@link RaidService#result})
 */
public record RaidResult(UUID raidId, RaidOutcome outcome, String reason, int turns, int bossHp, int bossMaxHp,
                         List<RaidPlayerResult> players, @Nullable String tag) {

    public RaidResult {
        players = List.copyOf(players);
    }

    public Optional<RaidPlayerResult> player(UUID playerId) {
        return this.players.stream().filter(player -> player.playerId().equals(playerId)).findFirst();
    }
}
