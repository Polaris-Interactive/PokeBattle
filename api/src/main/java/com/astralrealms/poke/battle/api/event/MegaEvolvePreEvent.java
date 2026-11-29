package com.astralrealms.poke.battle.api.event;

import java.util.UUID;

import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.HandlerList;
import org.bukkit.event.player.PlayerEvent;
import org.jetbrains.annotations.NotNull;

import lombok.Getter;

/**
 * A player chose to Mega Evolve their creature on the field with this turn's move, before the choice leaves for the
 * battle worker. Cancelling it refuses the choice (the player is told and chooses again); the battle still allows
 * Mega Evolution later. Called on the player's thread.
 *
 * @see MegaEvolvedEvent once it happened
 */
@Getter
public class MegaEvolvePreEvent extends PlayerEvent implements Cancellable {

    private static final HandlerList HANDLERS = new HandlerList();

    private final UUID battleId;
    /** The stored creature (or stand-in) that would Mega Evolve. */
    private final UUID pokemonId;
    /** Its species id, before Mega Evolution. */
    private final String species;
    /** The choice that would be sent, {@code move N mega}. */
    private final String choice;
    @Getter(lombok.AccessLevel.NONE)
    private boolean cancelled;

    public MegaEvolvePreEvent(Player player, UUID battleId, UUID pokemonId, String species, String choice) {
        super(player);
        this.battleId = battleId;
        this.pokemonId = pokemonId;
        this.species = species;
        this.choice = choice;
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
