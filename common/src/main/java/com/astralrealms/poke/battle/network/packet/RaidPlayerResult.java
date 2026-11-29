package com.astralrealms.poke.battle.network.packet;

import java.util.UUID;

import com.astralrealms.core.packet.binary.BinaryMessage;

/**
 * One player in a {@link RaidEndedPacket}.
 *
 * @param battleId their mirror battle
 * @param damage   damage dealt to the boss
 * @param present  still in the raid at its end (not withdrawn by their shard)
 */
public record RaidPlayerResult(UUID playerId, UUID battleId, int damage, int livesLost, int livesLeft,
                               boolean present) {

    void write(BinaryMessage buffer) {
        buffer.writeUUID(this.playerId);
        buffer.writeUUID(this.battleId);
        buffer.writeVarInt(this.damage);
        buffer.writeVarInt(this.livesLost);
        buffer.writeVarInt(this.livesLeft);
        buffer.writeBoolean(this.present);
    }

    static RaidPlayerResult read(BinaryMessage buffer) {
        UUID playerId = buffer.readUUID();
        UUID battleId = buffer.readUUID();
        int damage = buffer.readVarInt();
        int livesLost = buffer.readVarInt();
        int livesLeft = buffer.readVarInt();
        boolean present = buffer.readBoolean();
        return new RaidPlayerResult(playerId, battleId, damage, livesLost, livesLeft, present);
    }
}
