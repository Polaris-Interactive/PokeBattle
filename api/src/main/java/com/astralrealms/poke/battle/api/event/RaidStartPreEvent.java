package com.astralrealms.poke.battle.api.event;

import org.bukkit.Bukkit;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

import com.astralrealms.poke.battle.api.raid.RaidRequest;

import lombok.Getter;

/**
 * A raid is about to start on this server (its host), before any player is locked. Cancelled, it does not start and
 * {@code RaidService.start} completes with {@code REFUSED}. Called on the caller's thread (async off the main thread).
 */
@Getter
public class RaidStartPreEvent extends Event implements Cancellable {

    private static final HandlerList HANDLERS = new HandlerList();

    private final RaidRequest request;
    @Getter(lombok.AccessLevel.NONE)
    private boolean cancelled;

    public RaidStartPreEvent(RaidRequest request) {
        super(!Bukkit.isPrimaryThread());
        this.request = request;
    }

    @Override
    public boolean isCancelled() {
        return this.cancelled;
    }

    @Override
    public void setCancelled(boolean cancel) {
        this.cancelled = cancel;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
