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
 * Worker to host: the raid is over, always its last packet. Also kept in Redis (base64, the raid's {@code ended}
 * field) for a host that missed it.
 *
 * @param outcome {@code victory}, {@code defeat-lives}, {@code defeat-turns} or {@code aborted}
 * @param turns   turns played
 */
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class RaidEndedPacket implements Packet {

    public static final String VICTORY = "victory";
    public static final String DEFEAT_LIVES = "defeat-lives";
    public static final String DEFEAT_TURNS = "defeat-turns";
    public static final String ABORTED = "aborted";

    private UUID raidId;
    private String outcome;
    private String reason;
    private int turns;
    private int bossHp;
    private int bossMaxHp;
    private List<RaidPlayerResult> players;

    @Override
    public void write(BinaryMessage buffer) {
        buffer.writeUUID(this.raidId);
        buffer.writeString(this.outcome);
        buffer.writeString(this.reason);
        buffer.writeVarInt(this.turns);
        buffer.writeVarInt(this.bossHp);
        buffer.writeVarInt(this.bossMaxHp);
        buffer.writeList(this.players, (message, player) -> player.write(message));
    }

    @Override
    public void read(BinaryMessage buffer) {
        this.raidId = buffer.readUUID();
        this.outcome = buffer.readString();
        this.reason = buffer.readString();
        this.turns = buffer.readVarInt();
        this.bossHp = buffer.readVarInt();
        this.bossMaxHp = buffer.readVarInt();
        this.players = buffer.readList(RaidPlayerResult::read, ArrayList::new);
    }
}
