package com.astralrealms.poke.battle.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.astralrealms.poke.core.mechanics.ExperienceCalculator;
import com.astralrealms.poke.core.mechanics.progression.ExperienceGain;
import com.astralrealms.poke.core.model.stat.StatSpread;

class RewardCalculatorTest {

    private static final UUID FIGHTER = UUID.randomUUID();
    private static final UUID BENCHED = UUID.randomUUID();
    private static final UUID FAINTED = UUID.randomUUID();
    private static final RewardCalculator.Rules RULES = new RewardCalculator.Rules(1.0, true, 2);
    private static final Map<String, RewardCalculator.Foe> FOES = Map.of(
            "1", new RewardCalculator.Foe(64, 10, new StatSpread(0, 1, 0, 0, 0, 0)));
    private static final List<BattleTracker.Defeat> DEFEATS = List.of(new BattleTracker.Defeat("1", Set.of("1")));

    private static Map<String, RewardCalculator.Ally> allies() {
        Map<String, RewardCalculator.Ally> allies = new LinkedHashMap<>();
        allies.put("1", new RewardCalculator.Ally(FIGHTER, 1, 12, true));
        allies.put("2", new RewardCalculator.Ally(BENCHED, 1, 12, true));
        allies.put("3", new RewardCalculator.Ally(FAINTED, 1, 12, false));
        return allies;
    }

    @Test
    void withoutTheSwitchOnlyTheCreaturesThatFoughtEarn() {
        List<ExperienceGain> gains = RewardCalculator.gains(DEFEATS, allies(), FOES, RULES, false);

        assertThat(gains).extracting(ExperienceGain::pokemonId).containsExactly(FIGHTER);
    }

    @Test
    void theSwitchGivesHalfTheExperienceToTheStandingCreaturesThatDidNotFight() {
        List<ExperienceGain> gains = RewardCalculator.gains(DEFEATS, allies(), FOES, RULES, true);

        assertThat(gains).extracting(ExperienceGain::pokemonId).containsExactly(FIGHTER, BENCHED);
        ExperienceGain fighter = gains.get(0);
        ExperienceGain benched = gains.get(1);
        assertThat(fighter.experience()).isEqualTo(ExperienceCalculator.gain(64, 10, 12, 1, 1.0));
        assertThat(benched.experience()).isEqualTo(ExperienceCalculator.gain(64, 10, 12, 2, 1.0));
        assertThat(benched.experience()).isLessThan(fighter.experience());
        // The share carries the EV yield; the win's friendship goes to the creatures that fought only
        assertThat(benched.evs().atk()).isEqualTo(1);
        assertThat(fighter.friendship()).isEqualTo(2);
        assertThat(benched.friendship()).isZero();
    }

    @Test
    void aCreatureThatFoughtOneOpponentSharesTheOther() {
        List<BattleTracker.Defeat> defeats = List.of(
                new BattleTracker.Defeat("1", Set.of("1")),
                new BattleTracker.Defeat("2", Set.of("2")));
        Map<String, RewardCalculator.Foe> foes = Map.of(
                "1", new RewardCalculator.Foe(64, 10, StatSpread.ZERO),
                "2", new RewardCalculator.Foe(64, 10, StatSpread.ZERO));

        List<ExperienceGain> gains = RewardCalculator.gains(defeats, allies(), foes, RULES, true);

        int expected = ExperienceCalculator.gain(64, 10, 12, 1, 1.0) + ExperienceCalculator.gain(64, 10, 12, 2, 1.0);
        assertThat(gains).extracting(ExperienceGain::experience).containsExactly(expected, expected);
        assertThat(gains).extracting(ExperienceGain::friendship).containsExactly(2, 2);
    }
}
