package com.astralrealms.poke.battle.configuration;

import java.time.Duration;

import org.jetbrains.annotations.Nullable;

import org.spongepowered.configurate.objectmapping.ConfigSerializable;

/**
 * {@code mega.yml}: Mega Evolution. Loaded with merged defaults (the bundled {@code mega.yml} fills in what the
 * deployed file leaves out), so content ({@code poke-content/config/PokeBattle/mega.yml}) only names the ring.
 *
 * @param ringItem        the AstralCore global key of the Mega Ring ({@code items:rare/example-ring}): a player who
 *                        carries one in their inventory may Mega Evolve where a battle allows it, and has the progression
 *                        fact {@code mega.ring} at 1. Empty (the bundled default): nobody can
 * @param refreshInterval how often online players' inventories are checked again for the ring, besides joins,
 *                        pick-ups, drops and closed inventories; not positive reads as 30 s
 */
@ConfigSerializable
public record MegaConfiguration(String ringItem, Duration refreshInterval) {

    public static final Duration DEFAULT_REFRESH = Duration.ofSeconds(30);
    /** No ring: nobody can Mega Evolve (before the file was read). */
    public static final MegaConfiguration NONE = new MegaConfiguration("", DEFAULT_REFRESH);

    public MegaConfiguration(@Nullable String ringItem, @Nullable Duration refreshInterval) {
        this.ringItem = ringItem == null ? "" : ringItem.strip();
        this.refreshInterval = refreshInterval == null || refreshInterval.isNegative() || refreshInterval.isZero()
                ? DEFAULT_REFRESH
                : refreshInterval;
    }
}
