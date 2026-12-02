package com.astralrealms.poke.battle.model;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.astralrealms.poke.core.mechanics.ExperienceCalculator;
import com.astralrealms.poke.core.mechanics.progression.ExperienceGain;
import com.astralrealms.poke.core.model.stat.StatSpread;

import lombok.experimental.UtilityClass;

/**
 * Experience, EVs and friendship a side earns from the opponents it defeated. Every creature that fought a defeated
 * opponent and is still standing at the end gets the full experience for it (modern rule: no split between
 * participants) and the opponent's EV yield.
 * <p>
 * With the party-wide experience switch on (Multi Exp, PokeCore's {@code TrainerFlags.EXP_SHARE}), every other
 * standing creature of the side gets a share of each defeat: half the experience (PokeCore's
 * {@code ExperienceCalculator} share divisor of 2 for a non-participant, the mainline Gen 6+ Exp. Share rule).
 */
@UtilityClass
public class RewardCalculator {

    /**
     * @param experienceMultiplier product of every bonus (format, events...), 1.0 when none
     * @param friendship           friendship each rewarded creature gains for the win
     */
    public record Rules(double experienceMultiplier, boolean effortValues, int friendship) {
    }

    /**
     * A creature of the rewarded side.
     *
     * @param standing still standing when the battle ended
     */
    public record Ally(UUID pokemonId, long version, int level, boolean standing) {
    }

    /**
     * A defeated opponent's yield.
     */
    public record Foe(int baseExperience, int level, StatSpread evYield) {
    }

    /** {@code ExperienceCalculator} share divisor of a creature that fought the defeated opponent. */
    static final int PARTICIPANT_DIVISOR = 1;
    /** {@code ExperienceCalculator} share divisor of a creature that only gets the shared experience. */
    static final int SHARE_DIVISOR = 2;

    /**
     * Gains without the party-wide experience switch.
     */
    public static List<ExperienceGain> gains(List<BattleTracker.Defeat> defeats, Map<String, Ally> allies,
                                             Map<String, Foe> foes, Rules rules) {
        return gains(defeats, allies, foes, rules, false);
    }

    /**
     * @param allies   by label
     * @param foes     by label
     * @param expShare the party-wide experience switch is on: the standing creatures that did not fight a defeated
     *                 opponent get a share of it too
     * @return one gain per rewarded creature, in the order of {@code allies}
     */
    public static List<ExperienceGain> gains(List<BattleTracker.Defeat> defeats, Map<String, Ally> allies,
                                             Map<String, Foe> foes, Rules rules, boolean expShare) {
        Map<String, int[]> experience = new LinkedHashMap<>();
        Map<String, StatSpread> evs = new LinkedHashMap<>();
        Set<String> fought = new HashSet<>();
        allies.keySet().forEach(label -> {
            experience.put(label, new int[1]);
            evs.put(label, StatSpread.ZERO);
        });

        for (BattleTracker.Defeat defeat : defeats) {
            Foe foe = foes.get(defeat.label());
            if (foe == null)
                continue;
            allies.forEach((label, ally) -> {
                if (!ally.standing())
                    return;
                boolean participant = defeat.participants().contains(label);
                if (!participant && !expShare)
                    return;
                if (participant)
                    fought.add(label);
                experience.get(label)[0] += ExperienceCalculator.gain(foe.baseExperience(), foe.level(), ally.level(),
                        participant ? PARTICIPANT_DIVISOR : SHARE_DIVISOR, rules.experienceMultiplier());
                // PROVISIONAL: a share gets the full EV yield, as the mainline Gen 6+ Exp. Share gives it
                if (rules.effortValues())
                    evs.put(label, add(evs.get(label), foe.evYield()));
            });
        }

        List<ExperienceGain> gains = new ArrayList<>();
        allies.forEach((label, ally) -> {
            int gained = experience.get(label)[0];
            if (gained <= 0)
                return;
            // PROVISIONAL: the win's friendship only for the creatures that fought, not for a share alone
            int friendship = fought.contains(label) ? rules.friendship() : 0;
            gains.add(new ExperienceGain(ally.pokemonId(), ally.version(), gained, evs.get(label), friendship));
        });
        return gains;
    }

    private static StatSpread add(StatSpread a, StatSpread b) {
        return new StatSpread(a.hp() + b.hp(), a.atk() + b.atk(), a.def() + b.def(), a.spa() + b.spa(),
                a.spd() + b.spd(), a.spe() + b.spe());
    }
}
