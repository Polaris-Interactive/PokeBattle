package com.astralrealms.poke.battle.api.raid;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import org.jetbrains.annotations.Nullable;

/**
 * Raids: 1 to 4 players against one boss. Showdown has no 4-vs-1 format: each player fights their own battle against a
 * mirror of the boss, shown by their server like any battle, and the battle worker coordinates them turn by turn (the
 * boss's real HP, status and stat stages, its target, shields, lives, the turn limit, the damage of each player).
 * <p>
 * The server that starts a raid is its host: it gets {@code RaidTurnEvent} and {@code RaidEndedEvent} and keeps a lease
 * in Redis while it runs. A worker that dies has the raid replayed on another one (it resumes where it was). A host
 * that stops aborts its raids; a host that crashes has them aborted by the worker once its lease is gone. Every end is
 * kept for {@link #result} on any server, a week by default.
 */
public interface RaidService {

    /**
     * Starts a raid. Completes once a worker took it, or exceptionally with a {@link RaidStartException} (a player in a
     * battle, nothing to fight with, no worker...). Fires {@code RaidStartPreEvent} first (cancelled: completes with
     * {@link com.astralrealms.poke.battle.api.model.BattleStartResult#REFUSED}).
     */
    CompletableFuture<RaidHandle> start(RaidRequest request);

    /** A raid this server hosts, while it runs. */
    Optional<RaidHandle> find(UUID raidId);

    /** The raid hosted here a player is in, while it runs. */
    Optional<RaidHandle> raidOf(UUID playerId);

    /**
     * How a raid ended, on any server: read from the raid's durable record in Redis ({@code pokebattle:raid:<id>:result},
     * kept {@code raid.result-ttl}, 7 days by default, after its end), so a host that restarted or crashed still gets
     * it. The first end stored is the raid's result for good: the worker's, or {@link RaidOutcome#ABORTED} stored by the
     * host when it stops or gives up on an abort its worker never confirms, or by any server that finds the raid dead
     * (its worker gone and its host's lease lapsed, or its records lost). Asking about a dead raid stores that abort, so
     * a dead raid never stays without a result.
     * <p>
     * Empty means no result <b>yet or ever</b>: the raid is still running, or is unknown (never started, or forgotten
     * past the TTL). {@link #status} tells them apart. The result's tag is null.
     */
    CompletableFuture<Optional<RaidResult>> result(UUID raidId);

    /**
     * Where a raid stands, on any server: {@link RaidStatus#RUNNING}, {@link RaidStatus#ENDED} ({@link #result} has it)
     * or {@link RaidStatus#UNKNOWN}. Like {@link #result}, it stores a dead raid as aborted, which is then
     * {@code ENDED}.
     */
    CompletableFuture<RaidStatus> status(UUID raidId);

    /**
     * A creature's own maximum HP at a level with every IV at 31 and no EV: what {@link RaidBoss#maxHp()} multiplies.
     *
     * @return 0 for an unknown species
     */
    int ownMaxHp(String species, @Nullable String form, int level);
}
