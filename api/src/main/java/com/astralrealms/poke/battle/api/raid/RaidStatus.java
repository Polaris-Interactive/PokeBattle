package com.astralrealms.poke.battle.api.raid;

/**
 * Where a raid stands, network-wide ({@link RaidService#status}). Read from the raid's records in Redis, so any server
 * can ask, its host included after a restart.
 */
public enum RaidStatus {
    /**
     * It runs: its worker beats, or its worker died while its host still holds its lease (a player's server recovers it
     * on another worker; the host aborts it if none does within {@code raid.dead-worker-grace}).
     */
    RUNNING,
    /**
     * It ended: {@link RaidService#result} gives how. A raid found dead (its worker gone and its host's lease lapsed, or
     * its records lost) is stored as {@link RaidOutcome#ABORTED} the first time it is asked about, so it ends up here.
     */
    ENDED,
    /** No record of it: never started, or ended more than {@code raid.result-ttl} (7 days by default) ago. */
    UNKNOWN,
}
