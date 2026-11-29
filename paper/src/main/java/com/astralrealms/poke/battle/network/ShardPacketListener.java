package com.astralrealms.poke.battle.network;

import com.astralrealms.core.packet.listeners.PacketListener;
import com.astralrealms.core.packet.Packet;
import com.astralrealms.poke.battle.PokeBattle;
import com.astralrealms.poke.battle.network.packet.RaidEndedPacket;
import com.astralrealms.poke.battle.network.packet.RaidTurnPacket;
import com.astralrealms.poke.battle.raid.RaidServiceImpl;
import com.astralrealms.poke.battle.service.BattleServiceImpl;

/**
 * Worker packets for the battles this server shows ({@code pokebattle.shard.<serverId>}). Never throws: a throwing
 * handler gets the delivery again, and the battle would see a packet twice.
 */
public class ShardPacketListener implements PacketListener {

    private final PokeBattle plugin;
    private final BattleServiceImpl battles;
    private final RaidServiceImpl raids;

    public ShardPacketListener(PokeBattle plugin, BattleServiceImpl battles, RaidServiceImpl raids) {
        this.plugin = plugin;
        this.battles = battles;
        this.raids = raids;
    }

    @Override
    public void handle(Packet packet) {
        try {
            // A raid's own packets go to its host's raid service, every player's battle packets to the battles
            if (packet instanceof RaidTurnPacket || packet instanceof RaidEndedPacket)
                this.raids.receive(packet);
            else
                this.battles.receive(packet);
        } catch (RuntimeException e) {
            this.plugin.getSLF4JLogger().error("Handling {} failed", packet.getClass().getSimpleName(), e);
        }
    }
}
