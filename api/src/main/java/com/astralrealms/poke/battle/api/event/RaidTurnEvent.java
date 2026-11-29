package com.astralrealms.poke.battle.api.event;

import java.util.List;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import lombok.Getter;

/**
 * A raid turn begins: every player finished the last one and the boss's real state was set back in every battle. Fired
 * on the raid's host once per turn, in order, usually off the main thread (a turn the host missed is skipped, never
 * fired out of order).
 */
@Getter
public class RaidTurnEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    /**
     * One player at the turn's start.
     *
     * @param damage damage dealt to the boss so far
     * @param state  {@code act}, {@code skip} (knocked out last turn), {@code out} (no lives left) or {@code left}
     */
    public record Player(UUID playerId, int livesLeft, int damage, String state) {
    }

    private final UUID raidId;
    private final int turn;
    private final int turnLimit;
    private final int bossHp;
    private final int bossMaxHp;
    /** The shield up this turn, 1 for the first; 0 for none. */
    private final int shield;
    /** {@link #shield} went up this turn. */
    private final boolean shieldTriggered;
    private final List<Player> players;
    private final @Nullable String tag;

    public RaidTurnEvent(UUID raidId, int turn, int turnLimit, int bossHp, int bossMaxHp, int shield,
                         boolean shieldTriggered, List<Player> players, @Nullable String tag) {
        super(!Bukkit.isPrimaryThread());
        this.raidId = raidId;
        this.turn = turn;
        this.turnLimit = turnLimit;
        this.bossHp = bossHp;
        this.bossMaxHp = bossMaxHp;
        this.shield = shield;
        this.shieldTriggered = shieldTriggered;
        this.players = List.copyOf(players);
        this.tag = tag;
    }

    /** The boss's HP left, 0 to 1. */
    public double bossHpFraction() {
        return this.bossMaxHp <= 0 ? 0 : Math.max(0, Math.min(1, (double) this.bossHp / this.bossMaxHp));
    }

    public boolean shieldActive() {
        return this.shield > 0;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
