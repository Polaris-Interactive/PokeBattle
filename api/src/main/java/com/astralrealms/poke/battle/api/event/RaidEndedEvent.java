package com.astralrealms.poke.battle.api.event;

import java.util.List;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import com.astralrealms.poke.battle.api.raid.RaidOutcome;
import com.astralrealms.poke.battle.api.raid.RaidPlayerResult;
import com.astralrealms.poke.battle.api.raid.RaidResult;

import lombok.Getter;

/**
 * A raid is over. Fired once on its host, usually off the main thread, before {@code RaidHandle.result()} completes.
 * Rewards are the caller's (the raid writes nothing: no condition, no experience, no capture). Each player's own
 * battle also ends with a {@code BattleEndEvent} on the server showing it ({@code WON} for a victory, {@code LOST} for
 * a defeat, {@code ABORTED}).
 */
@Getter
public class RaidEndedEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final RaidResult result;

    public RaidEndedEvent(RaidResult result) {
        super(!Bukkit.isPrimaryThread());
        this.result = result;
    }

    public UUID raidId() {
        return this.result.raidId();
    }

    public RaidOutcome outcome() {
        return this.result.outcome();
    }

    public int turns() {
        return this.result.turns();
    }

    /** Per player: damage dealt (absolute and as a fraction of the boss's maximum HP), lives lost, still present. */
    public List<RaidPlayerResult> players() {
        return this.result.players();
    }

    public @Nullable String tag() {
        return this.result.tag();
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
