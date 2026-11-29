package com.astralrealms.poke.battle.network.packet;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.astralrealms.core.packet.Packet;
import com.astralrealms.core.packet.binary.BinaryMessage;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Worker to host: a raid turn begins (every player finished the last one). Not ordered with the other packets: a turn
 * older than one already seen, or after the raid ended, is dropped.
 *
 * @param shield          the active shield, 1-based; 0 for none
 * @param shieldTriggered that shield went up this turn
 */
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class RaidTurnPacket implements Packet {

    private UUID raidId;
    private int turn;
    private int turnLimit;
    private int bossHp;
    private int bossMaxHp;
    private int shield;
    private boolean shieldTriggered;
    private List<RaidPlayerTurn> players;

    @Override
    public void write(BinaryMessage buffer) {
        buffer.writeUUID(this.raidId);
        buffer.writeVarInt(this.turn);
        buffer.writeVarInt(this.turnLimit);
        buffer.writeVarInt(this.bossHp);
        buffer.writeVarInt(this.bossMaxHp);
        buffer.writeVarInt(this.shield);
        buffer.writeBoolean(this.shieldTriggered);
        buffer.writeList(this.players, (message, player) -> player.write(message));
    }

    @Override
    public void read(BinaryMessage buffer) {
        this.raidId = buffer.readUUID();
        this.turn = buffer.readVarInt();
        this.turnLimit = buffer.readVarInt();
        this.bossHp = buffer.readVarInt();
        this.bossMaxHp = buffer.readVarInt();
        this.shield = buffer.readVarInt();
        this.shieldTriggered = buffer.readBoolean();
        this.players = buffer.readList(RaidPlayerTurn::read, ArrayList::new);
    }
}
