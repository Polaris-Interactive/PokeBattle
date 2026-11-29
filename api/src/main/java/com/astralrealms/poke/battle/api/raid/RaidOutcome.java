package com.astralrealms.poke.battle.api.raid;

/**
 * How a raid ended.
 */
public enum RaidOutcome {
    /** The boss's HP fell to 0. */
    VICTORY,
    /** Every player still in the raid ran out of lives. */
    DEFEAT_LIVES,
    /** The turn limit was played. */
    DEFEAT_TURNS,
    /** Stopped with no winner: its host aborted it or stopped, the worker lost it, or every player withdrew. */
    ABORTED,
    ;

    public boolean victory() {
        return this == VICTORY;
    }
}
