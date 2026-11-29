package com.astralrealms.poke.battle.network;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.astralrealms.core.packet.binary.BinaryMessage;
import com.astralrealms.poke.battle.network.packet.BattleBossState;
import com.astralrealms.poke.battle.network.packet.BattleEndedPacket;

class BattleEndedPacketTest {

    @Test
    void anEndStoredBeforeBossesStillDecodes() {
        UUID battleId = UUID.randomUUID();
        // The packet as the code before bosses wrote it: no trailing boss optional
        BinaryMessage old = BinaryMessage.create();
        old.writeUUID(battleId);
        old.writeVarLong(7);
        old.writeString("p1");
        old.writeString("");
        old.writeVarInt(4);
        old.writeList(List.of(), (_, _) -> {
        });

        BattleEndedPacket read = new BattleEndedPacket();
        read.read(BinaryMessage.wrap(old.toArray()));

        assertThat(read.battleId()).isEqualTo(battleId);
        assertThat(read.result()).isEqualTo("p1");
        assertThat(read.turns()).isEqualTo(4);
        assertThat(read.teams()).isEmpty();
        assertThat(read.boss()).isNull();
    }

    @Test
    void aBossStateRoundTrips() {
        BattleBossState boss = new BattleBossState("p2", 3, 2, 40, 120, false);
        BinaryMessage written = BinaryMessage.create();
        new BattleEndedPacket(UUID.randomUUID(), 1, "aborted", "test", 2, List.of(), boss).write(written);

        BattleEndedPacket read = new BattleEndedPacket();
        read.read(BinaryMessage.wrap(written.toArray()));

        assertThat(read.boss()).isEqualTo(boss);
    }
}
