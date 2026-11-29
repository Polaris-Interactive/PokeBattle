package com.astralrealms.poke.battle.network;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.astralrealms.core.packet.Packet;
import com.astralrealms.core.packet.io.PacketDeserializer;
import com.astralrealms.core.packet.io.PacketSerializer;
import com.astralrealms.poke.battle.network.packet.RaidEndedPacket;
import com.astralrealms.poke.battle.network.packet.RaidPlayerResult;
import com.astralrealms.poke.battle.network.packet.RaidPlayerSpec;
import com.astralrealms.poke.battle.network.packet.RaidShieldSpec;
import com.astralrealms.poke.battle.network.packet.RaidStartPacket;
import com.astralrealms.poke.battle.network.packet.RaidTurnPacket;
import com.astralrealms.poke.battle.network.packet.RaidPlayerTurn;

class RaidPacketsTest {

    private final PokeBattlePacketRegistry registry = new PokeBattlePacketRegistry();
    private final PacketSerializer serializer = new PacketSerializer(this.registry);
    private final PacketDeserializer deserializer = new PacketDeserializer(this.registry);

    private Packet roundTrip(Packet packet) {
        return this.deserializer.deserialize(this.serializer.serialize(packet));
    }

    @Test
    void aRaidStartRoundTripsWithItsPlayersAndShields() {
        UUID raidId = UUID.randomUUID();
        RaidStartPacket start = new RaidStartPacket(raidId, "host-1", "polarisraid", "", 40, true,
                List.of(new RaidPlayerSpec(UUID.randomUUID(), UUID.randomUUID(), "A", "packed-a", true),
                        new RaidPlayerSpec(UUID.randomUUID(), UUID.randomUUID(), "B", "packed-b", false)),
                "packed-boss", 12_000, "trainer", 4, 30,
                List.of(new RaidShieldSpec(500, 2, 500, ""), new RaidShieldSpec(250, 2, 500, "move-a")));

        RaidStartPacket read = (RaidStartPacket) this.roundTrip(start);

        assertThat(read.raidId()).isEqualTo(raidId);
        assertThat(read.players()).isEqualTo(start.players());
        assertThat(read.shields()).isEqualTo(start.shields());
        assertThat(read.bossMaxHp()).isEqualTo(12_000);
        assertThat(read.lives()).isEqualTo(4);
        assertThat(read.turnLimit()).isEqualTo(30);
        assertThat(read.allowBag()).isTrue();
    }

    @Test
    void aRaidTurnAndEndRoundTrip() {
        UUID raidId = UUID.randomUUID();
        UUID player = UUID.randomUUID();
        RaidTurnPacket turn = new RaidTurnPacket(raidId, 3, 30, 900, 1200, 1, true,
                List.of(new RaidPlayerTurn(player, 2, 300, "skip")));
        RaidTurnPacket readTurn = (RaidTurnPacket) this.roundTrip(turn);
        assertThat(readTurn.players()).isEqualTo(turn.players());
        assertThat(readTurn.shieldTriggered()).isTrue();

        RaidEndedPacket ended = new RaidEndedPacket(raidId, RaidEndedPacket.VICTORY, "victory", 12, 0, 1200,
                List.of(new RaidPlayerResult(player, UUID.randomUUID(), 1200, 1, 3, true)));
        RaidEndedPacket readEnded = (RaidEndedPacket) this.roundTrip(ended);
        assertThat(readEnded.outcome()).isEqualTo(RaidEndedPacket.VICTORY);
        assertThat(readEnded.players()).isEqualTo(ended.players());
        assertThat(readEnded.turns()).isEqualTo(12);
    }
}
