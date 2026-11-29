package com.astralrealms.poke.battle.network.packet;

import com.astralrealms.core.packet.binary.BinaryMessage;

/**
 * One kind of item an AI side carries in its bag ({@link BattleSide#bag()}): the worker's AI uses it through the
 * {@code item <item> <position> <effects>} choice, like a player's bag item.
 *
 * @param item    the battle engine id ({@code ItemKeys.showdownId} of the item's global key)
 * @param count   how many the side carries
 * @param effects the effects the item's blueprint fixes, as the choice takes them ({@code heal=200}, {@code cure}...)
 */
public record BattleBagItem(String item, int count, String effects) {

    void write(BinaryMessage buffer) {
        buffer.writeString(this.item);
        buffer.writeVarInt(this.count);
        buffer.writeString(this.effects);
    }

    static BattleBagItem read(BinaryMessage buffer) {
        String item = buffer.readString();
        int count = buffer.readVarInt();
        String effects = buffer.readString();
        return new BattleBagItem(item, count, effects);
    }
}
