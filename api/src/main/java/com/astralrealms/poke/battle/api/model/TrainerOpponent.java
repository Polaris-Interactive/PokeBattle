package com.astralrealms.poke.battle.api.model;

import java.util.List;

import org.jetbrains.annotations.Nullable;

import com.astralrealms.poke.core.team.TrainerMember;

/**
 * An NPC trainer the player battles. Its team is completed by PokeCore when the battle starts (defaults rolled once,
 * {@code CreationService.complete}) and refused if invalid ({@code CreationService.validate}).
 *
 * @param name shown in the battle log (plain text); {@code |} and line breaks are left out
 * @param team 1 to 6 members, in order: the first leads
 * @param ai   the worker AI profile that plays it, an id of the worker's {@code config/ai-profiles.json}
 *             ({@code trainer}, {@code champion}, {@code league}...); null or blank for {@link #DEFAULT_AI}. A start
 *             naming a profile the worker does not know is refused
 * @param bag  the items its AI may use, empty for none; the format must allow the bag
 */
public record TrainerOpponent(String name, List<TrainerMember> team, String ai, List<AiBagItem> bag) {

    public static final int MAX_TEAM = 6;
    /** The worker's profile for ordinary NPC trainers: the most damaging move, switches only when forced. */
    public static final String DEFAULT_AI = "trainer";

    public TrainerOpponent {
        if (name == null || name.isBlank())
            throw new IllegalArgumentException("A trainer needs a name");
        if (team == null || team.isEmpty() || team.size() > MAX_TEAM)
            throw new IllegalArgumentException("A trainer needs 1 to " + MAX_TEAM + " creatures");
        if (ai == null || ai.isBlank())
            ai = DEFAULT_AI;
        team = List.copyOf(team);
        bag = bag == null ? List.of() : List.copyOf(bag);
    }

    /**
     * A trainer with no bag (the opponent as it was before AI bags).
     */
    public TrainerOpponent(String name, List<TrainerMember> team, @Nullable String ai) {
        this(name, team, ai, List.of());
    }

    /**
     * The same trainer played by another AI profile; null for {@link #DEFAULT_AI}.
     */
    public TrainerOpponent withAi(@Nullable String ai) {
        return new TrainerOpponent(this.name, this.team, ai, this.bag);
    }

    /**
     * The same trainer with another bag; null or empty for none.
     */
    public TrainerOpponent withBag(@Nullable List<AiBagItem> bag) {
        return new TrainerOpponent(this.name, this.team, this.ai, bag);
    }
}
