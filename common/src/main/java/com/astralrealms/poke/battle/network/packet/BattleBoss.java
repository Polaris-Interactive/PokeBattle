package com.astralrealms.poke.battle.network.packet;

import com.astralrealms.core.packet.binary.BinaryMessage;

/**
 * A boss on an AI side ({@link BattleSide#boss()}): its first team member has several HP bars, each worth its maximum
 * HP. When the active bar falls to 0 and bars remain, the worker refills its HP, takes one bar off and logs
 * {@code |polaris-boss|<creature>|<bars left>|<bars>|broken} (no faint, no experience); the last bar faints as usual.
 * The worker logs {@code |polaris-boss|<side>|<bars left>|<bars>|start} before the creatures come in.
 *
 * @param bars             total HP bars, at least 1
 * @param barsLeft         bars left at the start, including the active one (1 to {@code bars}): HP lost in earlier
 *                         battles stays lost
 * @param hpLeft           HP of the active bar at the start, 0 for a full bar
 * @param ivs              every IV but HP of the boss creature at the start (0 to 31), {@link #KEEP_IVS} to keep its
 *                         own; its HP IV stays its own (a bar is its own maximum HP)
 * @param captureForbidden no ball can be thrown at it (the worker refuses the choice)
 */
public record BattleBoss(int bars, int barsLeft, int hpLeft, int ivs, boolean captureForbidden) {

    public static final int KEEP_IVS = -1;

    public BattleBoss {
        if (bars < 1 || barsLeft < 1 || barsLeft > bars || hpLeft < 0 || ivs < KEEP_IVS || ivs > 31)
            throw new IllegalArgumentException("Invalid boss " + bars + "/" + barsLeft + "/" + hpLeft + "/" + ivs);
    }

    void write(BinaryMessage buffer) {
        buffer.writeVarInt(this.bars);
        buffer.writeVarInt(this.barsLeft);
        buffer.writeVarInt(this.hpLeft);
        // +1: varints stay non-negative (KEEP_IVS is 0 on the wire)
        buffer.writeVarInt(this.ivs + 1);
        buffer.writeBoolean(this.captureForbidden);
    }

    static BattleBoss read(BinaryMessage buffer) {
        int bars = buffer.readVarInt();
        int barsLeft = buffer.readVarInt();
        int hpLeft = buffer.readVarInt();
        int ivs = buffer.readVarInt() - 1;
        boolean captureForbidden = buffer.readBoolean();
        return new BattleBoss(bars, barsLeft, hpLeft, ivs, captureForbidden);
    }
}
