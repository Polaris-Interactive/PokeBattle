package com.astralrealms.poke.battle.api.event;

import java.util.Optional;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import com.astralrealms.poke.battle.api.model.BattleOutcome;
import com.astralrealms.poke.battle.api.model.BossState;

import lombok.Getter;

/**
 * A battle is over for a player and its outcome is settled (conditions and rewards written, or refused). The player
 * may be offline. Usually called off the main thread (async then).
 *
 * @see #settled() false when PokeCore refused the settlement: nothing was written
 * @see #endMayFollow() true when the worker's real end may still come: another event for the same battle may follow
 */
@Getter
public class BattleEndEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final UUID battleId;
    private final UUID playerId;
    private final String format;
    private final BattleOutcome outcome;
    private final int turns;
    private final boolean settled;
    /** The request's tag, null when it had none: the same on whichever server ends the battle. */
    private final @Nullable String tag;
    @Getter(lombok.AccessLevel.NONE)
    private final @Nullable BossState boss;
    /**
     * The player was released as {@link BattleOutcome#ABORTED} because the worker did not confirm a stop in time
     * ({@code battle.end-timeout}): the battle may still have run on, and if the worker's end arrives later (within the
     * same timeout again) it is settled and a second {@code BattleEndEvent} fires for the same {@link #battleId()},
     * carrying the real outcome and {@link #boss()}. This event's empty {@link #boss()} then does not mean "unchanged":
     * a boss owner keeps the boss locked until that second event, or that timeout, passes. False for every other end.
     */
    private final boolean endMayFollow;

    public BattleEndEvent(UUID battleId, UUID playerId, String format, BattleOutcome outcome, int turns,
                          boolean settled, @Nullable String tag) {
        this(battleId, playerId, format, outcome, turns, settled, tag, null);
    }

    /**
     * @param boss how the battle's boss left it, null when it had none (or it never started)
     */
    public BattleEndEvent(UUID battleId, UUID playerId, String format, BattleOutcome outcome, int turns,
                          boolean settled, @Nullable String tag, @Nullable BossState boss) {
        this(battleId, playerId, format, outcome, turns, settled, tag, boss, false);
    }

    /**
     * @param boss         how the battle's boss left it, null when it had none (or it never started)
     * @param endMayFollow the worker did not confirm a stop: its real end may still come ({@link #endMayFollow()})
     */
    public BattleEndEvent(UUID battleId, UUID playerId, String format, BattleOutcome outcome, int turns,
                          boolean settled, @Nullable String tag, @Nullable BossState boss, boolean endMayFollow) {
        super(!Bukkit.isPrimaryThread());
        this.boss = boss;
        this.endMayFollow = endMayFollow;
        this.battleId = battleId;
        this.playerId = playerId;
        this.format = format;
        this.outcome = outcome;
        this.turns = turns;
        this.settled = settled;
        this.tag = tag;
    }

    /**
     * How the battle's boss ({@code BattleRequest.withBoss}) left it: bars and HP left, whether it was knocked out.
     * Empty for a battle with no boss, or one that never started (the boss is as it was), and on a release whose real
     * end may still come ({@link #endMayFollow()}: the boss state is then unknown, not unchanged).
     * <p>
     * This event may fire twice for one battle. Apply it by {@link #battleId()} with these rules: an event carrying
     * {@code boss()} supersedes an earlier one with {@code boss()} empty for the same battle (never first-wins); once an
     * event with {@code boss()} present was applied, a later one for the same battle is ignored.
     */
    public Optional<BossState> boss() {
        return Optional.ofNullable(this.boss);
    }

    /**
     * The player who knocked the boss out: this battle's player when its last bar fell here, else empty.
     */
    public Optional<UUID> bossKnockedOutBy() {
        return this.boss != null && this.boss.knockedOut() ? Optional.of(this.playerId) : Optional.empty();
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
