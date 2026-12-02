package com.astralrealms.poke.battle.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.astralrealms.poke.battle.protocol.ProtocolLine;
import com.astralrealms.poke.core.mechanics.progression.ExperienceGain;
import com.astralrealms.poke.core.model.stat.StatSpread;

class BattleTrackerTest {

    private static BattleTracker feed(String... lines) {
        BattleTracker tracker = new BattleTracker("p1");
        for (String line : lines) {
            ProtocolLine parsed = ProtocolLine.parse(line);
            if (parsed != null)
                tracker.accept(parsed);
        }
        return tracker;
    }

    @Test
    void tracksTheFieldAndTheConditions() {
        BattleTracker tracker = feed(
                "|switch|p1a: 1|Emberling, L10, M|31/31",
                "|switch|p2a: 1|Pebblit, L7|100/100",
                "|turn|1",
                "|move|p1a: 1|Ember Tap|p2a: 1",
                "|-damage|p2a: 1|40/100",
                "|-status|p2a: 1|brn",
                "|turn|2");

        assertThat(tracker.active("p1")).isEqualTo("1");
        assertThat(tracker.active("p2")).isEqualTo("1");
        assertThat(tracker.turn()).isEqualTo(2);
        assertThat(tracker.condition("p2", "1").percent()).isEqualTo(40);
        assertThat(tracker.condition("p2", "1").status()).isEqualTo("brn");
        assertThat(tracker.condition("p1", "1").hp()).isEqualTo(31);
    }

    @Test
    void recordsACatchWithTheCreaturesThatFought() {
        BattleTracker tracker = feed(
                "|switch|p1a: 1|Emberling, L10, M|31/31",
                "|switch|p2a: 1|Pebblit, L7|100/100",
                "|polaris-ball|p2a: 1|duskorb|2|free",
                "|switch|p1a: 2|Leafkit, L12|38/38");
        assertThat(tracker.capture()).isNull();

        tracker.accept(ProtocolLine.parse("|polaris-ball|p2a: 1|duskorb|3|caught"));
        assertThat(tracker.capture()).isEqualTo(new BattleTracker.Capture("1", "duskorb", java.util.Set.of("1", "2"),
                1));
        assertThat(tracker.defeats()).isEmpty();
    }

    @Test
    void recordsTheTurnOfTheCatchingThrow() {
        BattleTracker tracker = feed(
                "|switch|p1a: 1|Emberling, L10, M|31/31",
                "|switch|p2a: 1|Pebblit, L7|100/100",
                "|turn|1",
                "|polaris-ball|p2a: 1|duskorb|1|free",
                "|turn|2",
                "|turn|3",
                "|polaris-ball|p2a: 1|duskorb|3|caught");
        assertThat(tracker.capture()).isNotNull();
        assertThat(tracker.capture().turn()).isEqualTo(3);
    }

    @Test
    void creditsEveryCreatureThatFoughtAndStillStands() {
        BattleTracker tracker = feed(
                "|switch|p1a: 1|Emberling, L10, M|31/31",
                "|switch|p2a: 1|Pebblit, L7|100/100",
                "|switch|p1a: 2|Leafkit, L12|38/38",
                "|faint|p2a: 1",
                "|switch|p2a: 2|Pebblit, L8|100/100",
                "|faint|p1a: 2",
                "|switch|p1a: 3|Mossling, L5|20/20",
                "|faint|p2a: 2");

        assertThat(tracker.defeats()).containsExactly(
                new BattleTracker.Defeat("1", java.util.Set.of("1", "2")),
                new BattleTracker.Defeat("2", java.util.Set.of("3")));

        Map<String, RewardCalculator.Ally> allies = new java.util.LinkedHashMap<>();
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        UUID third = UUID.randomUUID();
        allies.put("1", new RewardCalculator.Ally(first, 4, 10, true));
        allies.put("2", new RewardCalculator.Ally(second, 2, 12, false));
        allies.put("3", new RewardCalculator.Ally(third, 9, 5, true));
        Map<String, RewardCalculator.Foe> foes = Map.of(
                "1", new RewardCalculator.Foe(60, 7, new StatSpread(0, 0, 1, 0, 0, 0)),
                "2", new RewardCalculator.Foe(60, 8, new StatSpread(0, 0, 1, 0, 0, 0)));

        List<ExperienceGain> gains = RewardCalculator.gains(tracker.defeats(), allies, foes,
                new RewardCalculator.Rules(1.0, true, 1));

        // The fainted creature earns nothing; the others get the full share of what they fought
        assertThat(gains).extracting(ExperienceGain::pokemonId).containsExactly(first, third);
        assertThat(gains.get(0).expectedVersion()).isEqualTo(4);
        assertThat(gains.get(0).experience()).isPositive();
        assertThat(gains.get(0).evs().def()).isEqualTo(1);
        assertThat(gains.get(1).evs().def()).isEqualTo(1);
        assertThat(gains.get(1).friendship()).isEqualTo(1);
    }

    @Test
    void recordsAMegaEvolutionAndItsForme() {
        BattleTracker tracker = feed(
                "|switch|p1a: 1|Emberling, L10, M|31/31",
                "|switch|p2a: 1|Pebblit, L9|100/100",
                "|turn|1",
                "|detailschange|p1a: 1|Emberling-Mega, L10, M",
                "|-mega|p1a: 1|Emberling|Emberlingite");

        assertThat(tracker.megaEvolved("p1", "1")).isTrue();
        assertThat(tracker.forme("p1", "1")).isEqualTo("emberlingmega");
        assertThat(tracker.megaEvolved("p2", "1")).isFalse();
        assertThat(tracker.forme("p2", "1")).isNull();
        // It is still the same creature on the field
        assertThat(tracker.active("p1")).isEqualTo("1");
    }

    @Test
    void tracksABossBarsFromTheStartAndEachBreak() {
        BattleTracker tracker = feed(
                "|polaris-boss|p2|2|3|start",
                "|switch|p1a: 1|Emberling, L10, M|31/31",
                "|switch|p2a: 1|Pebblit, L7|100/100");
        assertThat(tracker.boss("p2")).isEqualTo(new BattleTracker.BossBars(2, 3));
        assertThat(tracker.boss("p2").current()).isEqualTo(2);
        assertThat(tracker.boss("p1")).isNull();

        ProtocolLine broken = ProtocolLine.parse("|polaris-boss|p2a: 1|1|3|broken");
        assertThat(BattleTracker.barBroken(broken)).isTrue();
        assertThat(BattleTracker.barBroken(ProtocolLine.parse("|polaris-boss|p2|2|3|start"))).isFalse();
        tracker.accept(broken);
        tracker.accept(ProtocolLine.parse("|-heal|p2a: 1|100/100|[from] polaris-boss|[silent]"));
        assertThat(tracker.boss("p2")).isEqualTo(new BattleTracker.BossBars(1, 3));
        assertThat(tracker.condition("p2", "1").percent()).isEqualTo(100);
        // An intermediate bar is no defeat: no experience for it
        assertThat(tracker.defeats()).isEmpty();
    }

    @Test
    void ignoresAMalformedBossLine() {
        assertThat(feed("|polaris-boss|p2|4|3|start").boss("p2")).isNull();
        assertThat(feed("|polaris-boss|p2|x|3|start").boss("p2")).isNull();
    }

    @Test
    void tracksTheRaidStatusOfEachTurn() {
        BattleTracker tracker = feed(
                "|switch|p1a: 1|Emberling, L10, M|31/31",
                "|switch|p2a: 1|Pebblit, L9|100/100",
                "|polaris-raid|status|1|30|4|4|0|act",
                "|turn|1",
                "|polaris-raid|shield|p2a: 1|1",
                "|polaris-raid|life|p1|3|4",
                "|polaris-raid|status|2|30|3|4|1|skip");

        assertThat(tracker.raid()).isEqualTo(new BattleTracker.RaidStatus(2, 30, 3, 4, true, "skip"));
        assertThat(feed("|switch|p2a: 1|Pebblit, L9|100/100").raid()).isNull();
        // A malformed status changes nothing
        assertThat(feed("|polaris-raid|status|1|30|4|4|0|act", "|polaris-raid|status|x|30|4|4|0|act").raid())
                .isEqualTo(new BattleTracker.RaidStatus(1, 30, 4, 4, false, "act"));
    }
}
