package com.astralrealms.poke.battle.network.packet;

import com.astralrealms.core.packet.binary.BinaryMessage;

/**
 * A raid boss's shield ({@link RaidStartPacket#shields()}): once its HP falls to {@code atPermille}/1000 of its maximum,
 * for {@code turns} turns it takes {@code damagePermille}/1000 of the damage and uses {@code areaMove} on every player.
 *
 * @param areaMove a battle engine move id, empty for the boss's own pick (its strongest spread move, else its strongest
 *                 damaging move)
 */
public record RaidShieldSpec(int atPermille, int turns, int damagePermille, String areaMove) {

    void write(BinaryMessage buffer) {
        buffer.writeVarInt(this.atPermille);
        buffer.writeVarInt(this.turns);
        buffer.writeVarInt(this.damagePermille);
        buffer.writeString(this.areaMove);
    }

    static RaidShieldSpec read(BinaryMessage buffer) {
        int atPermille = buffer.readVarInt();
        int turns = buffer.readVarInt();
        int damagePermille = buffer.readVarInt();
        String areaMove = buffer.readString();
        return new RaidShieldSpec(atPermille, turns, damagePermille, areaMove);
    }
}
