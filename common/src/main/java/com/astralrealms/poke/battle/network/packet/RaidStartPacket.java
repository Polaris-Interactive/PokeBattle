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
 * Shard (the raid's host) to the shared start queue, with a reply: a raid of 1 to 4 players against one boss. The
 * worker that takes it answers {@link BattleStartReplyPacket} with the raid id as {@code battleId}. Each player fights
 * a mirror of the boss in their own battle ({@link RaidPlayerSpec#battleId()}), coordinated by the worker.
 *
 * @param shardId          the host: it gets {@link RaidTurnPacket} and {@link RaidEndedPacket}; every mirror starts on it
 * @param seed             the raid's seed (every mirror's and the boss's targets come from it), empty for a new one
 * @param turnTimerSeconds 0 for the worker's default: a raid never waits for an absent player
 * @param bossTeam         packed team of one, the boss; its moves empty for the worker's pick (the first Random
 *                         Battle set of a final form, else its last four level-up moves)
 * @param bossMaxHp        the boss's absolute maximum HP (star and player-count multipliers already applied), 0 for
 *                         its own
 * @param bossAi           the AI profile choosing the boss's move against its target
 */
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class RaidStartPacket implements Packet {

    private UUID raidId;
    private String shardId;
    private String format;
    private String seed;
    private int turnTimerSeconds;
    private boolean allowBag;
    private List<RaidPlayerSpec> players;
    private String bossTeam;
    private int bossMaxHp;
    private String bossAi;
    private int lives;
    private int turnLimit;
    private List<RaidShieldSpec> shields;

    @Override
    public void write(BinaryMessage buffer) {
        buffer.writeUUID(this.raidId);
        buffer.writeString(this.shardId);
        buffer.writeString(this.format);
        buffer.writeString(this.seed);
        buffer.writeVarInt(this.turnTimerSeconds);
        buffer.writeBoolean(this.allowBag);
        buffer.writeList(this.players, (message, player) -> player.write(message));
        buffer.writeString(this.bossTeam);
        buffer.writeVarInt(this.bossMaxHp);
        buffer.writeString(this.bossAi);
        buffer.writeVarInt(this.lives);
        buffer.writeVarInt(this.turnLimit);
        buffer.writeList(this.shields, (message, shield) -> shield.write(message));
    }

    @Override
    public void read(BinaryMessage buffer) {
        this.raidId = buffer.readUUID();
        this.shardId = buffer.readString();
        this.format = buffer.readString();
        this.seed = buffer.readString();
        this.turnTimerSeconds = buffer.readVarInt();
        this.allowBag = buffer.readBoolean();
        this.players = buffer.readList(RaidPlayerSpec::read, ArrayList::new);
        this.bossTeam = buffer.readString();
        this.bossMaxHp = buffer.readVarInt();
        this.bossAi = buffer.readString();
        this.lives = buffer.readVarInt();
        this.turnLimit = buffer.readVarInt();
        this.shields = buffer.readList(RaidShieldSpec::read, ArrayList::new);
    }
}
