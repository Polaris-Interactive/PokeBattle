package com.astralrealms.poke.battle.raid;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.astralrealms.poke.battle.api.raid.RaidBoss;
import com.astralrealms.poke.battle.api.raid.RaidOutcome;
import com.astralrealms.poke.battle.api.raid.RaidResult;
import com.astralrealms.poke.battle.api.raid.RaidRules;
import com.astralrealms.poke.battle.api.raid.RaidShield;
import com.astralrealms.poke.battle.network.packet.RaidEndedPacket;
import com.astralrealms.poke.battle.network.packet.RaidPlayerResult;
import com.astralrealms.poke.battle.network.packet.RaidShieldSpec;

class RaidMappingTest {

    @Test
    void theWorkersEndBecomesTheResultTheEndEventCarries() {
        UUID raidId = UUID.randomUUID();
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        RaidEndedPacket packet = new RaidEndedPacket(raidId, RaidEndedPacket.DEFEAT_TURNS, "defeat-turns", 30, 400, 1600,
                List.of(new RaidPlayerResult(first, UUID.randomUUID(), 800, 0, 4, true),
                        new RaidPlayerResult(second, UUID.randomUUID(), 400, 4, 0, false)));

        RaidResult result = RaidServiceImpl.result(packet, "den-7");

        assertThat(result.outcome()).isEqualTo(RaidOutcome.DEFEAT_TURNS);
        assertThat(result.turns()).isEqualTo(30);
        assertThat(result.tag()).isEqualTo("den-7");
        assertThat(result.player(first).orElseThrow().damageFraction()).isEqualTo(0.5);
        assertThat(result.player(second).orElseThrow()).satisfies(player -> {
            assertThat(player.damage()).isEqualTo(400);
            assertThat(player.damageFraction()).isEqualTo(0.25);
            assertThat(player.livesLost()).isEqualTo(4);
            assertThat(player.present()).isFalse();
        });
    }

    @Test
    void everyWorkerOutcomeMaps() {
        assertThat(RaidServiceImpl.outcome("victory")).isEqualTo(RaidOutcome.VICTORY);
        assertThat(RaidServiceImpl.outcome("defeat-lives")).isEqualTo(RaidOutcome.DEFEAT_LIVES);
        assertThat(RaidServiceImpl.outcome("defeat-turns")).isEqualTo(RaidOutcome.DEFEAT_TURNS);
        assertThat(RaidServiceImpl.outcome("aborted")).isEqualTo(RaidOutcome.ABORTED);
        assertThat(RaidServiceImpl.outcome("anything else")).isEqualTo(RaidOutcome.ABORTED);
    }

    @Test
    void shieldsGoToTheWorkerInPermille() {
        assertThat(RaidServiceImpl.shield(RaidShield.bossPick(0.5, 2, 0.5)))
                .isEqualTo(new RaidShieldSpec(500, 2, 500, ""));
        assertThat(RaidServiceImpl.shield(new RaidShield(0.25, 3, 0.4, "move-a")))
                .isEqualTo(new RaidShieldSpec(250, 3, 400, "move-a"));
        // "boss-pick" in content reads as the boss's pick
        assertThat(new RaidShield(0.25, 2, 0.5, "boss-pick").areaMove()).isNull();
    }

    @Test
    void rulesAndBossRefuseNonsense() {
        assertThatThrownBy(() -> RaidRules.of(0, 30)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RaidRules.of(4, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new RaidShield(1.5, 2, 0.5, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RaidBoss.of("fakemon", null, 50).withMoves(List.of("a", "b", "c", "d", "e")))
                .isInstanceOf(IllegalArgumentException.class);
        RaidRules rules = RaidRules.of(4, 30).withShields(List.of(RaidShield.bossPick(0.5, 2, 0.5))).withAi(null);
        assertThat(rules.ai()).isEqualTo(RaidRules.DEFAULT_AI);
        assertThat(RaidBoss.of("fakemon", null, 50)).satisfies(boss -> {
            assertThat(boss.moves()).isEmpty();
            assertThat(boss.ivs()).isEqualTo(31);
            assertThat(boss.maxHp()).isZero();
        });
    }
}
