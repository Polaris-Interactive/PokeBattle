package com.astralrealms.poke.battle.api.event;

import java.util.List;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import lombok.Getter;

/**
 * A raid started: a worker took it, every player's battle runs. Fired on its host, usually off the main thread.
 */
@Getter
public class RaidStartEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final UUID raidId;
    private final List<UUID> players;
    private final @Nullable String tag;

    public RaidStartEvent(UUID raidId, List<UUID> players, @Nullable String tag) {
        super(!Bukkit.isPrimaryThread());
        this.raidId = raidId;
        this.players = List.copyOf(players);
        this.tag = tag;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
