package com.astralrealms.poke.battle.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.astralrealms.poke.battle.api.model.BattleRequest;
import com.astralrealms.poke.battle.api.model.BattleRules;
import com.astralrealms.poke.battle.api.model.BossSpec;
import com.astralrealms.poke.battle.api.model.BossState;
import com.astralrealms.poke.battle.api.model.TrainerOpponent;
import com.astralrealms.poke.core.mechanics.generation.GeneratedCreature;
import com.astralrealms.poke.core.mechanics.generation.SignedRoll;
import com.astralrealms.poke.core.model.Gender;
import com.astralrealms.poke.core.model.stat.StatSpread;
import com.astralrealms.poke.core.team.TrainerMember;

class BossSpecTest {

    private static BattleRequest wild() {
        GeneratedCreature creature = new GeneratedCreature("fakemon", null, 7, StatSpread.of(12), "calm", "ability-a",
                false, Gender.MALE, false, List.of("move-a"), 70);
        return BattleRequest.wild(null, new SignedRoll(UUID.randomUUID(), 1L, creature, "sig"), Set.of());
    }

    @Test
    void aFreshBossHasEveryBarFullAndCannotBeCaught() {
        BossSpec boss = BossSpec.of(3);
        assertThat(boss.barsLeft()).isEqualTo(3);
        assertThat(boss.hpLeft()).isEqualTo(BossSpec.FULL);
        assertThat(boss.ivs()).isEqualTo(BossSpec.KEEP_IVS);
        assertThat(boss.captureForbidden()).isTrue();
        assertThat(boss.withIvs(31).withState(2, 40)).isEqualTo(new BossSpec(3, 2, 40, 31, true));
    }

    @Test
    void refusesImpossibleStates() {
        assertThatThrownBy(() -> BossSpec.of(0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> BossSpec.of(2).withState(3, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> BossSpec.of(2).withState(0, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> BossSpec.of(2).withState(1, -1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> BossSpec.of(2).withIvs(32)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void resumesWhereTheLastBattleLeftIt() {
        BossSpec boss = BossSpec.of(5).withIvs(31);
        assertThat(boss.resume(new BossState(5, 2, 17, 120, false))).isEqualTo(new BossSpec(5, 2, 17, 31, true));
        // Knocked out: whoever fights it next fights a new boss
        assertThat(boss.resume(new BossState(5, 0, 0, 120, true))).isEqualTo(boss);
    }

    @Test
    void stateFractionCountsEveryBar() {
        assertThat(new BossState(2, 2, 100, 100, false).fraction()).isEqualTo(1.0);
        assertThat(new BossState(2, 1, 50, 100, false).fraction()).isEqualTo(0.25);
        assertThat(new BossState(2, 0, 0, 100, true).fraction()).isZero();
    }

    @Test
    void theBossSurvivesTheOtherWithers() {
        BossSpec boss = BossSpec.of(2);
        BattleRequest request = wild().withBoss(boss).withTag("baron").withLead(UUID.randomUUID())
                .withRules(BattleRules.WILD).withStandIns(null).withMega(false);
        assertThat(request.boss()).isEqualTo(boss);
        assertThat(wild().boss()).isNull();
        assertThat(request.withBoss(null).boss()).isNull();
    }

    @Test
    void onlyAWildCreatureCanBeABoss() {
        BattleRequest trainer = BattleRequest.trainer(null, new TrainerOpponent("Pierre",
                List.of(TrainerMember.of("fakemon", null, 12)), "gym"), BattleRequest.GYM_FORMAT, BattleRules.GYM, null);
        assertThatThrownBy(() -> trainer.withBoss(BossSpec.of(2))).isInstanceOf(IllegalArgumentException.class);
    }
}
