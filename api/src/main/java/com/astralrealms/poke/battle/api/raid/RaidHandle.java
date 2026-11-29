package com.astralrealms.poke.battle.api.raid;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import org.jetbrains.annotations.Nullable;

/**
 * A raid this server started (its host), once a worker took it.
 */
public interface RaidHandle {

    UUID raidId();

    /** The players, in the request's order. */
    List<UUID> players();

    /** A player's own battle in the raid. */
    Optional<UUID> battleOf(UUID playerId);

    @Nullable String tag();

    /** Completes when the raid ends, after {@code RaidEndedEvent}. */
    CompletableFuture<RaidResult> result();

    /**
     * Stops the raid with no winner ({@link RaidOutcome#ABORTED}). If its worker never confirms, the raid is taken as
     * aborted after twice {@code battle.end-timeout} (final: the players' battles are stopped too, a later end from the
     * worker is dropped).
     */
    void abort(String reason);
}
