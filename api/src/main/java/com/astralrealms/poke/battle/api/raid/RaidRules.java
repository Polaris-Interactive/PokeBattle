package com.astralrealms.poke.battle.api.raid;

import java.util.List;

import org.jetbrains.annotations.Nullable;

/**
 * How a raid is fought. Every number comes from the caller's content (PokeRaids' configuration); build it with
 * {@link #of} and the {@code with...} methods.
 * <ul>
 *     <li>Each turn the boss attacks one player creature still standing at random, before every player acts. The
 *     players' choices then resolve, and the damage they dealt is summed onto the boss.</li>
 *     <li>A knocked-out creature costs its player one of their {@code lives}, skips the next turn, then comes back at
 *     full HP (the player may switch it out with their action). A player out of lives only watches. Capture is always
 *     forbidden during the fight.</li>
 *     <li>The raid fails when every player is out of lives ({@link RaidOutcome#DEFEAT_LIVES}) or after
 *     {@code turnLimit} turns ({@link RaidOutcome#DEFEAT_TURNS}).</li>
 * </ul>
 *
 * @param lives            per player, at least 1 (Raids GDD: 4)
 * @param turnLimit        at least 1 (GDD: 30)
 * @param shields          in the order they go up, empty for none
 * @param bag              the players may use their bag
 * @param mega             the players may Mega Evolve (each still needs the Mega Ring)
 * @param ai               the AI profile choosing the boss's move (a worker {@code ai-profiles.json} id)
 * @param turnTimerSeconds a player who does not choose in time loses the turn; 0 for PokeBattle's
 *                         {@code battle.turn-timer-seconds}
 */
public record RaidRules(int lives, int turnLimit, List<RaidShield> shields, boolean bag, boolean mega, String ai,
                        int turnTimerSeconds) {

    /** The boss's AI when none is given: the deterministic most-damaging-move profile. */
    public static final String DEFAULT_AI = "trainer";

    public RaidRules {
        if (lives < 1)
            throw new IllegalArgumentException("A raid needs at least one life, got " + lives);
        if (turnLimit < 1)
            throw new IllegalArgumentException("A raid needs at least one turn, got " + turnLimit);
        shields = shields == null ? List.of() : List.copyOf(shields);
        ai = ai == null || ai.isBlank() ? DEFAULT_AI : ai;
        if (turnTimerSeconds < 0)
            throw new IllegalArgumentException("Invalid raid turn timer " + turnTimerSeconds);
    }

    /**
     * No shield, no bag, no Mega Evolution, the default AI and turn timer.
     */
    public static RaidRules of(int lives, int turnLimit) {
        return new RaidRules(lives, turnLimit, List.of(), false, false, DEFAULT_AI, 0);
    }

    public RaidRules withShields(@Nullable List<RaidShield> shields) {
        return new RaidRules(this.lives, this.turnLimit, shields, this.bag, this.mega, this.ai, this.turnTimerSeconds);
    }

    public RaidRules withBag(boolean bag) {
        return new RaidRules(this.lives, this.turnLimit, this.shields, bag, this.mega, this.ai, this.turnTimerSeconds);
    }

    public RaidRules withMega(boolean mega) {
        return new RaidRules(this.lives, this.turnLimit, this.shields, this.bag, mega, this.ai, this.turnTimerSeconds);
    }

    public RaidRules withAi(@Nullable String ai) {
        return new RaidRules(this.lives, this.turnLimit, this.shields, this.bag, this.mega, ai, this.turnTimerSeconds);
    }

    public RaidRules withTurnTimer(int seconds) {
        return new RaidRules(this.lives, this.turnLimit, this.shields, this.bag, this.mega, this.ai, seconds);
    }
}
