package com.astralrealms.poke.battle.api.raid;

import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import com.astralrealms.poke.battle.api.model.BattleStartResult;

import lombok.Getter;

/**
 * Why {@link RaidService#start} failed: its future completes exceptionally with this.
 */
@Getter
public class RaidStartException extends RuntimeException {

    private final BattleStartResult result;
    /** The player that kept it from starting (in a battle, nothing to fight with), null when it was not one. */
    private final @Nullable UUID playerId;

    public RaidStartException(BattleStartResult result, @Nullable UUID playerId) {
        super("Raid not started: " + result + (playerId == null ? "" : " (" + playerId + ")"));
        this.result = result;
        this.playerId = playerId;
    }
}
