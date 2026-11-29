package com.astralrealms.poke.battle.network;

import org.jetbrains.annotations.Nullable;

import com.astralrealms.core.packet.Packet;
import com.astralrealms.core.packet.listeners.PacketListener;
import com.astralrealms.poke.battle.PokeBattle;
import com.astralrealms.poke.battle.network.packet.BattleEndPacket;
import com.astralrealms.poke.battle.service.BattleServiceImpl;

/**
 * Packets other servers send every server ({@link PokeBattleExchanges#SHARD_CONTROL}): a raid's host stopping the
 * players' battles wherever they are shown. Only an abort is obeyed, and only for a battle shown here (stopping one that
 * is not here does nothing). Never throws: a throwing handler gets the delivery again.
 */
public class ShardControlListener implements PacketListener {

    private final PokeBattle plugin;
    private final BattleServiceImpl battles;

    public ShardControlListener(PokeBattle plugin, BattleServiceImpl battles) {
        this.plugin = plugin;
        this.battles = battles;
    }

    @Override
    public void handle(Packet packet) {
        BattleEndPacket abort = abortOf(packet);
        if (abort == null)
            return;
        try {
            this.battles.abort(abort.battleId(), abort.reason());
        } catch (RuntimeException e) {
            this.plugin.getSLF4JLogger().error("Stopping battle {} for another server failed", abort.battleId(), e);
        }
    }

    /**
     * The abort a control packet asks for; null for anything else (a win, a forfeit, another packet): another server
     * never decides a battle's winner here.
     */
    public static @Nullable BattleEndPacket abortOf(Packet packet) {
        return packet instanceof BattleEndPacket end && BattleServiceImpl.abortFromShard(end) ? end : null;
    }
}
