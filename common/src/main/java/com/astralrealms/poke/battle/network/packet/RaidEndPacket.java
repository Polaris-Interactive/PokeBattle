package com.astralrealms.poke.battle.network.packet;

import java.util.UUID;

import com.astralrealms.core.packet.Packet;
import com.astralrealms.core.packet.binary.BinaryMessage;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Host to worker: stops a raid with no winner. Its end comes back as {@link RaidEndedPacket} (outcome
 * {@code aborted}) and every player's {@link BattleEndedPacket}.
 */
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class RaidEndPacket implements Packet {

    private UUID raidId;
    private String reason;

    @Override
    public void write(BinaryMessage buffer) {
        buffer.writeUUID(this.raidId);
        buffer.writeString(this.reason);
    }

    @Override
    public void read(BinaryMessage buffer) {
        this.raidId = buffer.readUUID();
        this.reason = buffer.readString();
    }
}
