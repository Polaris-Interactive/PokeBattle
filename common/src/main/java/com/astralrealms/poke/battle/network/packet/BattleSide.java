package com.astralrealms.poke.battle.network.packet;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import com.astralrealms.core.packet.binary.BinaryMessage;

/**
 * One side of a battle in a {@link BattleStartPacket}.
 *
 * @param slot     simulator side id: {@code p1}, {@code p2} (and {@code p3}, {@code p4} for multi battles)
 * @param playerId the player on this side, null for a creature or an NPC
 * @param team     the team in the simulator's packed format (PokeCore's {@code PackedTeam})
 * @param ai       the AI that plays this side ({@code wild}, {@code trainer}...), empty when a player chooses
 * @param state    the condition of each team member, in team order; empty when the whole team is fresh (full HP and
 *                 PP, no status). A fainted member never leads
 * @param mega     this side may Mega Evolve once (a creature holding its Mega Stone); the format must allow it too. For
 *                 a player, the shard checked their Mega Ring
 * @param bag      an AI side's bag, empty for a player (their bag is their inventory) or an AI with none
 * @param boss     an AI side's first member is a boss with several HP bars; null for none
 */
public record BattleSide(String slot, String name, @Nullable UUID playerId, String team, String ai,
                         List<BattleMemberState> state, boolean mega, List<BattleBagItem> bag,
                         @Nullable BattleBoss boss) {

    public BattleSide {
        state = List.copyOf(state);
        bag = List.copyOf(bag);
    }

    /**
     * A side that may not Mega Evolve and has no bag (the side as it was before them).
     */
    public BattleSide(String slot, String name, @Nullable UUID playerId, String team, String ai,
                      List<BattleMemberState> state) {
        this(slot, name, playerId, team, ai, state, false, List.of(), null);
    }

    /**
     * A side with no boss (the side as it was before bosses).
     */
    public BattleSide(String slot, String name, @Nullable UUID playerId, String team, String ai,
                      List<BattleMemberState> state, boolean mega, List<BattleBagItem> bag) {
        this(slot, name, playerId, team, ai, state, mega, bag, null);
    }

    public boolean human() {
        return this.ai.isEmpty();
    }

    void write(BinaryMessage buffer) {
        buffer.writeString(this.slot);
        buffer.writeString(this.name);
        buffer.writeOptional(this.playerId, BinaryMessage::writeUUID);
        buffer.writeString(this.team);
        buffer.writeString(this.ai);
        buffer.writeList(this.state, (message, member) -> member.write(message));
        buffer.writeBoolean(this.mega);
        buffer.writeList(this.bag, (message, item) -> item.write(message));
        buffer.writeOptional(this.boss, (message, boss) -> boss.write(message));
    }

    static BattleSide read(BinaryMessage buffer) {
        String slot = buffer.readString();
        String name = buffer.readString();
        UUID playerId = buffer.readOptional(BinaryMessage::readUUID).orElse(null);
        String team = buffer.readString();
        String ai = buffer.readString();
        List<BattleMemberState> state = buffer.readList(BattleMemberState::read, ArrayList::new);
        boolean mega = buffer.readBoolean();
        List<BattleBagItem> bag = buffer.readList(BattleBagItem::read, ArrayList::new);
        BattleBoss boss = buffer.readOptional(BattleBoss::read).orElse(null);
        return new BattleSide(slot, name, playerId, team, ai, state, mega, bag, boss);
    }
}
