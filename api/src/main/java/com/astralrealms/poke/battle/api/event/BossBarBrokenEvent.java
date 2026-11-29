package com.astralrealms.poke.battle.api.event;

import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import lombok.Getter;

/**
 * A boss ({@code BossSpec}) lost an HP bar that was not its last: its HP was refilled. Fired once per bar as the
 * battle shows it (a recovery or a resync does not fire it again), on the server showing the battle, usually off the
 * main thread. The last bar is a faint: see {@link BattleEndEvent#boss()}.
 */
@Getter
public class BossBarBrokenEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final UUID battleId;
    /** The player fighting the boss. */
    private final UUID playerId;
    private final String format;
    /** The bar that fell, 1 for the first. */
    private final int barIndex;
    private final int bars;
    /** Bars left, the refilled one included. */
    private final int barsLeft;
    private final int turn;
    private final @Nullable String tag;

    public BossBarBrokenEvent(UUID battleId, UUID playerId, String format, int barIndex, int bars, int barsLeft,
                              int turn, @Nullable String tag) {
        super(!Bukkit.isPrimaryThread());
        this.battleId = battleId;
        this.playerId = playerId;
        this.format = format;
        this.barIndex = barIndex;
        this.bars = bars;
        this.barsLeft = barsLeft;
        this.turn = turn;
        this.tag = tag;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
