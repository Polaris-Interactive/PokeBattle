package com.astralrealms.poke.battle.api.raid;

import org.jetbrains.annotations.Nullable;

/**
 * A boss shield ({@link RaidRules#shields()}): once the boss's HP falls to {@code atHpFraction} of its maximum, for
 * {@code turns} turns it takes {@code damageTakenMultiplier} of the damage and, each of those turns, uses
 * {@code areaMove} on every player instead of attacking one. Shields go up in the order given, one at a time.
 *
 * @param atHpFraction          0 to 1 (Raids GDD: 0.5 then 0.25)
 * @param turns                 at least 1 (GDD: 2)
 * @param damageTakenMultiplier 0 to 1 (GDD: 0.5)
 * @param areaMove              a move id, null for the boss's pick ({@link #BOSS_PICK}): its strongest spread damaging
 *                              move, else its strongest damaging move
 */
public record RaidShield(double atHpFraction, int turns, double damageTakenMultiplier, @Nullable String areaMove) {

    /** {@link #areaMove()} written in content for the boss's pick. */
    public static final String BOSS_PICK = "boss-pick";

    public RaidShield {
        if (!(atHpFraction >= 0 && atHpFraction <= 1))
            throw new IllegalArgumentException("A shield's HP fraction is 0 to 1, got " + atHpFraction);
        if (turns < 1)
            throw new IllegalArgumentException("A shield lasts at least one turn, got " + turns);
        if (!(damageTakenMultiplier >= 0 && damageTakenMultiplier <= 1))
            throw new IllegalArgumentException("A shield's damage multiplier is 0 to 1, got " + damageTakenMultiplier);
        if (areaMove != null && (areaMove.isBlank() || areaMove.equalsIgnoreCase(BOSS_PICK)))
            areaMove = null;
    }

    /**
     * A shield whose area move is the boss's pick.
     */
    public static RaidShield bossPick(double atHpFraction, int turns, double damageTakenMultiplier) {
        return new RaidShield(atHpFraction, turns, damageTakenMultiplier, null);
    }
}
