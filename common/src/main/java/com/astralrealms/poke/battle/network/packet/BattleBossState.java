package com.astralrealms.poke.battle.network.packet;

import com.astralrealms.core.packet.binary.BinaryMessage;

/**
 * How a boss ({@link BattleBoss}) left the battle, in {@link BattleEndedPacket#boss()}.
 *
 * @param slot       the boss's side, {@code p2}...
 * @param bars       total HP bars
 * @param barsLeft   bars left including the active one, 0 when knocked out
 * @param hpLeft     HP of the active bar, 0 when knocked out
 * @param maxHp      HP of a full bar (the creature's maximum HP)
 * @param knockedOut its last bar fell
 */
public record BattleBossState(String slot, int bars, int barsLeft, int hpLeft, int maxHp, boolean knockedOut) {

    void write(BinaryMessage buffer) {
        buffer.writeString(this.slot);
        buffer.writeVarInt(this.bars);
        buffer.writeVarInt(this.barsLeft);
        buffer.writeVarInt(this.hpLeft);
        buffer.writeVarInt(this.maxHp);
        buffer.writeBoolean(this.knockedOut);
    }

    static BattleBossState read(BinaryMessage buffer) {
        String slot = buffer.readString();
        int bars = buffer.readVarInt();
        int barsLeft = buffer.readVarInt();
        int hpLeft = buffer.readVarInt();
        int maxHp = buffer.readVarInt();
        boolean knockedOut = buffer.readBoolean();
        return new BattleBossState(slot, bars, barsLeft, hpLeft, maxHp, knockedOut);
    }
}
