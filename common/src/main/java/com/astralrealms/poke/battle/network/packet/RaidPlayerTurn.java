package com.astralrealms.poke.battle.network.packet;

import java.util.UUID;

import com.astralrealms.core.packet.binary.BinaryMessage;

/**
 * One player in a {@link RaidTurnPacket}.
 *
 * @param damage damage dealt to the boss so far
 * @param state  {@code act}, {@code skip} (knocked out last turn), {@code out} (no lives left) or {@code left}
 *               (withdrawn)
 */
public record RaidPlayerTurn(UUID playerId, int livesLeft, int damage, String state) {

    void write(BinaryMessage buffer) {
        buffer.writeUUID(this.playerId);
        buffer.writeVarInt(this.livesLeft);
        buffer.writeVarInt(this.damage);
        buffer.writeString(this.state);
    }

    static RaidPlayerTurn read(BinaryMessage buffer) {
        UUID playerId = buffer.readUUID();
        int livesLeft = buffer.readVarInt();
        int damage = buffer.readVarInt();
        String state = buffer.readString();
        return new RaidPlayerTurn(playerId, livesLeft, damage, state);
    }
}
