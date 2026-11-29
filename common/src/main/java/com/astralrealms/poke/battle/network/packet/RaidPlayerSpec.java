package com.astralrealms.poke.battle.network.packet;

import java.util.UUID;

import com.astralrealms.core.packet.binary.BinaryMessage;

/**
 * One player of a raid ({@link RaidStartPacket#players()}): they fight their own battle, {@code battleId}, against a
 * mirror of the boss (side p1), shown by their shard like any battle.
 *
 * @param team packed team, the creature they lead with first; every member fresh (a raid reads and writes no condition)
 * @param mega the player may Mega Evolve once (the raid allows it and they carry the ring)
 */
public record RaidPlayerSpec(UUID battleId, UUID playerId, String name, String team, boolean mega) {

    void write(BinaryMessage buffer) {
        buffer.writeUUID(this.battleId);
        buffer.writeUUID(this.playerId);
        buffer.writeString(this.name);
        buffer.writeString(this.team);
        buffer.writeBoolean(this.mega);
    }

    static RaidPlayerSpec read(BinaryMessage buffer) {
        UUID battleId = buffer.readUUID();
        UUID playerId = buffer.readUUID();
        String name = buffer.readString();
        String team = buffer.readString();
        boolean mega = buffer.readBoolean();
        return new RaidPlayerSpec(battleId, playerId, name, team, mega);
    }
}
