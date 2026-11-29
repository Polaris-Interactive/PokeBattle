package com.astralrealms.poke.battle.api.raid;

import java.util.List;

import org.jetbrains.annotations.Nullable;

/**
 * The creature every player of a raid fights. Build it with {@link #of} and the {@code with...} methods: components may
 * be added later with the same defaults.
 *
 * @param species  PokeCore species id
 * @param form     PokeCore form id, null for the base form
 * @param moves    move ids, at most 4; <b>empty for the worker's pick</b>: the first Random Battle set of a final form,
 *                 else its last four moves learnt by level up to its level (Raids GDD, "Attaques du boss")
 * @param ability  ability id, null for one of its regular abilities
 * @param nature   nature id, null for a rolled one
 * @param ivs      every IV of the boss, 0 to 31 (Raids GDD: 31)
 * @param maxHp    <b>the boss's absolute maximum HP</b> for the whole raid: the caller applies the star and the
 *                 player-count multipliers to the creature's own maximum HP ({@link RaidService#ownMaxHp}). 0 keeps
 *                 its own
 * @param nickname display name given by content, null for the species name
 */
public record RaidBoss(String species, @Nullable String form, int level, List<String> moves, @Nullable String ability,
                       @Nullable String nature, int ivs, int maxHp, @Nullable String nickname) {

    public static final int MAX_MOVES = 4;
    public static final int MAX_IV = 31;

    public RaidBoss {
        if (species == null || species.isBlank())
            throw new IllegalArgumentException("A raid boss needs a species");
        if (level < 1 || level > 100)
            throw new IllegalArgumentException("Invalid raid boss level " + level);
        moves = moves == null ? List.of() : List.copyOf(moves);
        if (moves.size() > MAX_MOVES)
            throw new IllegalArgumentException("A raid boss has at most " + MAX_MOVES + " moves");
        if (ivs < 0 || ivs > MAX_IV)
            throw new IllegalArgumentException("Invalid raid boss IVs " + ivs);
        if (maxHp < 0)
            throw new IllegalArgumentException("Invalid raid boss HP " + maxHp);
    }

    /**
     * A boss with the worker's moves, regular ability, rolled nature, every IV at 31 and its own maximum HP.
     */
    public static RaidBoss of(String species, @Nullable String form, int level) {
        return new RaidBoss(species, form, level, List.of(), null, null, MAX_IV, 0, null);
    }

    public RaidBoss withMaxHp(int maxHp) {
        return new RaidBoss(this.species, this.form, this.level, this.moves, this.ability, this.nature, this.ivs, maxHp,
                this.nickname);
    }

    public RaidBoss withMoves(List<String> moves) {
        return new RaidBoss(this.species, this.form, this.level, moves, this.ability, this.nature, this.ivs, this.maxHp,
                this.nickname);
    }

    public RaidBoss withAbility(@Nullable String ability) {
        return new RaidBoss(this.species, this.form, this.level, this.moves, ability, this.nature, this.ivs, this.maxHp,
                this.nickname);
    }

    public RaidBoss withNature(@Nullable String nature) {
        return new RaidBoss(this.species, this.form, this.level, this.moves, this.ability, nature, this.ivs, this.maxHp,
                this.nickname);
    }

    public RaidBoss withIvs(int ivs) {
        return new RaidBoss(this.species, this.form, this.level, this.moves, this.ability, this.nature, ivs, this.maxHp,
                this.nickname);
    }

    public RaidBoss withNickname(@Nullable String nickname) {
        return new RaidBoss(this.species, this.form, this.level, this.moves, this.ability, this.nature, this.ivs,
                this.maxHp, nickname);
    }
}
