package com.astralrealms.poke.battle.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.astralrealms.poke.battle.api.model.BossSpec;
import com.astralrealms.poke.battle.api.model.BossState;
import com.astralrealms.poke.battle.network.packet.BattleBoss;
import com.astralrealms.poke.battle.network.packet.BattleBossState;
import com.astralrealms.poke.battle.network.packet.BattleEndedPacket;

class BossMappingTest {

    @Test
    void theSpecGoesToTheWorkerAsIs() {
        assertThat(BattleServiceImpl.bossOf(null)).isNull();
        assertThat(BattleServiceImpl.bossOf(BossSpec.of(3).withState(2, 40).withIvs(31)))
                .isEqualTo(new BattleBoss(3, 2, 40, 31, true));
        assertThat(BattleServiceImpl.bossOf(BossSpec.of(2).withCaptureForbidden(false)))
                .isEqualTo(new BattleBoss(2, 2, 0, BattleBoss.KEEP_IVS, false));
    }

    @Test
    void theEndTellsHowTheBossLeft() {
        BattleEndedPacket ended = new BattleEndedPacket(UUID.randomUUID(), 4, "p1", "", 7, List.of(),
                new BattleBossState("p2", 3, 0, 0, 118, true));
        assertThat(BattleServiceImpl.bossState(ended)).isEqualTo(new BossState(3, 0, 0, 118, true));
        assertThat(BattleServiceImpl.bossState(new BattleEndedPacket(UUID.randomUUID(), 4, "p2", "", 7, List.of())))
                .isNull();
        assertThat(BattleServiceImpl.bossState(null)).isNull();
    }
}
