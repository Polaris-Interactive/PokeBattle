package com.astralrealms.poke.battle.api.event;

import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import lombok.Getter;

/**
 * A creature Mega Evolved in a battle shown by this server, the player's or the opponent's (the worker's {@code -mega}
 * line). It lasts until the battle ends: nothing is written to the creature. Usually called off the main thread (async
 * then); fired once per Mega Evolution as the battle shows it, not again when a recovered battle is replayed.
 */
@Getter
public class MegaEvolvedEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final UUID battleId;
    private final UUID playerId;
    private final String format;
    /** Whether it is the player's creature; false for the opponent's. */
    private final boolean ally;
    /** The player's stored creature (or stand-in); null for the opponent's. */
    private final @Nullable UUID pokemonId;
    /** Its species id, before Mega Evolution. */
    private final String species;
    /**
     * The Mega forme as the battle engine names it, as an id ({@code <species>mega}, {@code <species>megax}...); empty
     * when the battle did not say.
     */
    private final String megaForme;
    /** The Mega Stone's battle engine id (PokeCore's Showdown item id). */
    private final String stone;
    private final int turn;
    /** The request's tag, null when it had none. */
    private final @Nullable String tag;

    public MegaEvolvedEvent(UUID battleId, UUID playerId, String format, boolean ally, @Nullable UUID pokemonId,
                            String species, String megaForme, String stone, int turn, @Nullable String tag) {
        super(!Bukkit.isPrimaryThread());
        this.battleId = battleId;
        this.playerId = playerId;
        this.format = format;
        this.ally = ally;
        this.pokemonId = pokemonId;
        this.species = species;
        this.megaForme = megaForme;
        this.stone = stone;
        this.turn = turn;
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
