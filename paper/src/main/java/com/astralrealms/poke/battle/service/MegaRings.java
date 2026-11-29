package com.astralrealms.poke.battle.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

import com.astralrealms.poke.battle.PokeBattle;
import com.astralrealms.poke.core.PokeCoreAPI;
import com.astralrealms.poke.core.api.fact.Facts;

/**
 * Who owns the Mega Ring ({@code mega.ring-item}): a player carrying it in their inventory may Mega Evolve where a
 * battle allows it. Kept per online player, refreshed on the player's thread (join, pick-up, drop, closed inventory,
 * every {@code mega.refresh-interval}, and at every battle start), so the progression fact {@code mega.ring} answers
 * from memory on any thread, as {@code ProgressionFacts} requires.
 */
public class MegaRings implements Listener {

    private final PokeBattle plugin;
    /** By online player whose inventory was read: whether they carry the ring. */
    private final Map<UUID, Boolean> owners = new ConcurrentHashMap<>();

    public MegaRings(PokeBattle plugin) {
        this.plugin = plugin;
    }

    /**
     * Registers the fact and starts the periodic refresh. Call once in {@code onEnable}, after the configuration.
     */
    public void start() {
        PokeCoreAPI.get().facts().register(Facts.MEGA_RING, this.plugin.getName(), this::fact);
        long interval = this.plugin.configuration().megaOrDefault().refreshInterval().toMillis();
        Bukkit.getAsyncScheduler().runAtFixedRate(this.plugin, _ -> {
            for (Player player : Bukkit.getOnlinePlayers())
                this.refresh(player);
        }, interval, interval, TimeUnit.MILLISECONDS);
        for (Player player : Bukkit.getOnlinePlayers())
            this.refresh(player);
    }

    public void stop() {
        PokeCoreAPI.get().facts().unregister(Facts.MEGA_RING);
        this.owners.clear();
    }

    /**
     * Reads the player's inventory now. Must run on the player's thread.
     */
    public boolean owns(Player player) {
        List<@Nullable String> keys = new ArrayList<>();
        for (ItemStack stack : player.getInventory().getContents())
            if (stack != null && !stack.isEmpty())
                keys.add(PokeCoreAPI.get().items().key(stack).orElse(null));
        boolean owns = carries(keys, this.ringItem());
        this.owners.put(player.getUniqueId(), owns);
        return owns;
    }

    /**
     * What this server last read of the player's inventory; false when it never did.
     */
    public boolean cached(UUID playerId) {
        return Boolean.TRUE.equals(this.owners.get(playerId));
    }

    /**
     * The fact {@code mega.ring}: 1 when the player carries the ring, 0 when not, empty while their inventory was not
     * read yet (a requirement on it then fails closed).
     */
    OptionalDouble fact(UUID playerId) {
        Boolean owns = this.owners.get(playerId);
        return owns == null ? OptionalDouble.empty() : OptionalDouble.of(owns ? 1 : 0);
    }

    /**
     * Whether an inventory holds the ring, from its stacks' global keys (null for a stack no supplier knows); never
     * with no ring configured.
     */
    static boolean carries(List<@Nullable String> keys, String ringItem) {
        return !ringItem.isEmpty() && keys.contains(ringItem);
    }

    private String ringItem() {
        return this.plugin.configuration().megaOrDefault().ringItem();
    }

    /**
     * Reads the player's inventory again on their thread, a tick from now (after the event changed it).
     */
    private void refresh(Player player) {
        player.getScheduler().runDelayed(this.plugin, _ -> {
            if (player.isOnline())
                this.owns(player);
        }, null, 1L);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        this.refresh(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        this.owners.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        if (event.getEntity() instanceof Player player)
            this.refresh(player);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent event) {
        this.refresh(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onClose(InventoryCloseEvent event) {
        if (event.getPlayer() instanceof Player player)
            this.refresh(player);
    }
}
