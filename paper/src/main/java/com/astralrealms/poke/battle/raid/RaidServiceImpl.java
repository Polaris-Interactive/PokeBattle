package com.astralrealms.poke.battle.raid;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.concurrent.atomic.AtomicBoolean;

import org.bukkit.Bukkit;
import org.jetbrains.annotations.Nullable;

import com.astralrealms.core.packet.Packet;
import com.astralrealms.core.paper.AstralPaperAPI;
import com.astralrealms.poke.battle.PokeBattle;
import com.astralrealms.poke.battle.PokeBattleAnalytics;
import com.astralrealms.poke.battle.api.event.RaidEndedEvent;
import com.astralrealms.poke.battle.api.event.RaidStartEvent;
import com.astralrealms.poke.battle.api.event.RaidStartPreEvent;
import com.astralrealms.poke.battle.api.event.RaidTurnEvent;
import com.astralrealms.poke.battle.api.model.BattleStartResult;
import com.astralrealms.poke.battle.api.raid.RaidBoss;
import com.astralrealms.poke.battle.api.raid.RaidHandle;
import com.astralrealms.poke.battle.api.raid.RaidOutcome;
import com.astralrealms.poke.battle.api.raid.RaidPlayer;
import com.astralrealms.poke.battle.api.raid.RaidPlayerResult;
import com.astralrealms.poke.battle.api.raid.RaidRequest;
import com.astralrealms.poke.battle.api.raid.RaidResult;
import com.astralrealms.poke.battle.api.raid.RaidRules;
import com.astralrealms.poke.battle.api.raid.RaidService;
import com.astralrealms.poke.battle.api.raid.RaidShield;
import com.astralrealms.poke.battle.api.raid.RaidStartException;
import com.astralrealms.poke.battle.api.raid.RaidStatus;
import com.astralrealms.poke.battle.network.BattleTransport;
import com.astralrealms.poke.battle.network.packet.RaidEndedPacket;
import com.astralrealms.poke.battle.network.packet.RaidShieldSpec;
import com.astralrealms.poke.battle.network.packet.RaidTurnPacket;
import com.astralrealms.poke.battle.service.BattleRecords;
import com.astralrealms.poke.battle.service.BattleServiceImpl;
import com.astralrealms.poke.core.PokeCoreAPI;
import com.astralrealms.poke.core.mechanics.StatCalculator;
import com.astralrealms.poke.core.model.stat.Stat;
import com.astralrealms.poke.core.model.stat.StatSpread;
import com.astralrealms.poke.core.species.SpeciesVariant;
import com.astralrealms.poke.core.team.TrainerMember;
import com.astralrealms.poke.core.utils.UuidV7;

/**
 * The raids this server hosts. Each player's own battle (a mirror of the boss) is an ordinary battle of
 * {@link BattleServiceImpl} (shown, recovered and re-attached like any); this service holds what is the raid's: its
 * start, its turns and its end from the worker ({@link RaidTurnPacket}, {@link RaidEndedPacket} on this server's
 * exchange), the host lease that keeps the worker running it, and the result.
 * <p>
 * <b>Recovery:</b> a dead worker's raid is replayed on another one when a player's server recovers their battle
 * (resumes where it was); if none does within {@code raid.dead-worker-grace}, the host aborts it. A host that stops
 * aborts its raids ({@link #shutdown}); one that crashes loses its lease and the worker aborts them.
 * <p>
 * <b>Results</b> ({@link #result}, {@link #status}, on any server): every end is stored once in the raid's durable
 * record ({@code pokebattle:raid:<id>:result}, {@code raid.result-ttl}, 7 days), the first one stored winning: the
 * worker's, or the abort this host stores when it stops or gives up on its worker, or the abort any server stores when
 * it finds the raid dead ({@link RaidRecords#verdict}). The host always ends a raid with the end that is stored, so its
 * {@code RaidEndedEvent} and every later {@link #result} agree.
 */
public class RaidServiceImpl implements RaidService {

    private final PokeBattle plugin;
    private final BattleServiceImpl battles;
    private final BattleTransport transport;
    private final BattleRecords records;
    private final String shardId;
    private final Map<UUID, Hosted> hosted = new ConcurrentHashMap<>();
    /** Whether a server is up: only those get an abort on their shard exchange (a missing exchange closes a channel). */
    private final Predicate<String> shardOnline;

    public RaidServiceImpl(PokeBattle plugin, BattleServiceImpl battles, BattleTransport transport,
                           BattleRecords records, String shardId) {
        this(plugin, battles, transport, records, shardId, RaidServiceImpl::serverUp);
    }

    RaidServiceImpl(PokeBattle plugin, BattleServiceImpl battles, BattleTransport transport, BattleRecords records,
                    String shardId, Predicate<String> shardOnline) {
        this.plugin = plugin;
        this.battles = battles;
        this.transport = transport;
        this.records = records;
        this.shardId = shardId;
        this.shardOnline = shardOnline;
    }

    /** A server AstralCore's registry knows as up. */
    private static boolean serverUp(String shardId) {
        try {
            return AstralPaperAPI.servers().findCachedByName(shardId).isPresent();
        } catch (RuntimeException e) {
            return false;
        }
    }

    // ---- Start ----

    @Override
    public CompletableFuture<RaidHandle> start(RaidRequest request) {
        RaidStartPreEvent pre = new RaidStartPreEvent(request);
        Bukkit.getPluginManager().callEvent(pre);
        if (pre.isCancelled())
            return CompletableFuture.failedFuture(new RaidStartException(BattleStartResult.REFUSED, null));

        UUID raidId = UuidV7.generate();
        RaidBoss boss = request.boss();
        RaidRules rules = request.rules();
        TrainerMember member = new TrainerMember(boss.species(), boss.form(), boss.level(), boss.moves(),
                boss.ability(), null, boss.nature(), StatSpread.of(boss.ivs()), null, null, false, boss.nickname());
        List<RaidShieldSpec> shields = rules.shields().stream().map(RaidServiceImpl::shield).toList();
        List<BattleServiceImpl.RaidEntrant> entrants = request.players()
                .stream()
                .map(player -> new BattleServiceImpl.RaidEntrant(player.player(), player.lead()))
                .toList();

        // Known before the start goes out: its turns and end may come before the reply
        Hosted raid = new Hosted(raidId, request);
        this.hosted.put(raidId, raid);
        return this.battles.startRaid(raidId, entrants, member, boss.maxHp(), rules.lives(), rules.turnLimit(), shields,
                        rules.bag(), rules.mega(), rules.ai(), rules.turnTimerSeconds(), request.tag())
                .thenApply(started -> {
                    raid.battles.putAll(started.battles());
                    if (!started.result().started()) {
                        this.hosted.remove(raidId, raid);
                        throw new RaidStartException(started.result(), started.failedPlayer());
                    }
                    raid.workerId = started.workerId();
                    this.lease(raid);
                    // The durable record any server reads the result from, with what a stored abort needs
                    this.records.openRaid(raidId, this.shardId, RaidRecords.players(raid.playerBattles()), rules.lives(),
                                    this.resultTtl())
                            .exceptionally(throwable -> {
                                this.plugin.getSLF4JLogger().warn("Raid {}: its record could not be opened ({})",
                                        raidId, throwable.getMessage());
                                return null;
                            });
                    this.plugin.getSLF4JLogger().info("Raid {} started on worker {} with {} player(s)", raidId,
                            started.workerId(), entrants.size());
                    Bukkit.getPluginManager().callEvent(new RaidStartEvent(raidId, raid.players(), request.tag()));
                    return raid;
                });
    }

    static RaidShieldSpec shield(RaidShield shield) {
        return new RaidShieldSpec(permille(shield.atHpFraction()), shield.turns(),
                permille(shield.damageTakenMultiplier()), shield.areaMove() == null ? "" : shield.areaMove());
    }

    static int permille(double fraction) {
        return (int) Math.round(Math.max(0, Math.min(1, fraction)) * 1000);
    }

    // ---- Queries ----

    @Override
    public Optional<RaidHandle> find(UUID raidId) {
        return Optional.ofNullable(this.hosted.get(raidId));
    }

    @Override
    public Optional<RaidHandle> raidOf(UUID playerId) {
        return this.hosted.values()
                .stream()
                .filter(raid -> raid.players().contains(playerId))
                .<RaidHandle>map(raid -> raid)
                .findFirst();
    }

    @Override
    public CompletableFuture<Optional<RaidResult>> result(UUID raidId) {
        return this.resolve(raidId).thenApply(resolved -> Optional.ofNullable(resolved.end())
                .map(packet -> result(packet, null)));
    }

    @Override
    public CompletableFuture<RaidStatus> status(UUID raidId) {
        return this.resolve(raidId).thenApply(Resolved::status);
    }

    /**
     * @param end the raid's stored end, null unless {@link RaidStatus#ENDED}
     */
    record Resolved(RaidStatus status, @Nullable RaidEndedPacket end) {
    }

    /**
     * Where a raid stands from its records ({@link RaidRecords#verdict}). A raid found dead is stored as aborted (its
     * players and last turn from its record) unless an end was stored meanwhile: either way, the stored end comes
     * back. An end only the worker's own record still has is copied into the durable one.
     */
    CompletableFuture<Resolved> resolve(UUID raidId) {
        Duration ttl = this.resultTtl();
        return this.records.raidLookup(raidId).thenCompose(lookup -> {
            if (RaidRecords.verdict(lookup) == RaidRecords.Verdict.DEAD)
                this.plugin.getSLF4JLogger().warn("Raid {} is dead (worker {}, host lease {}): stored as aborted",
                        raidId, lookup.worker(), lookup.leased() ? "held" : "gone");
            return resolve(raidId, lookup, this.records, end -> this.records.storeRaidEnd(end, ttl));
        });
    }

    /**
     * {@link #resolve(UUID)} from a lookup already read.
     *
     * @param codec reads the stored packets
     * @param store stores an end unless one is already stored, and gives back the stored one
     */
    static CompletableFuture<Resolved> resolve(UUID raidId, BattleRecords.RaidLookup lookup, BattleRecords codec,
                                               Function<RaidEndedPacket, CompletableFuture<RaidEndedPacket>> store) {
        return switch (RaidRecords.verdict(lookup)) {
            case ENDED -> {
                String encoded = RaidRecords.storedEnd(lookup);
                RaidEndedPacket end = encoded == null ? null : codec.decodeRaidEnd(encoded);
                if (end == null)
                    yield CompletableFuture.completedFuture(new Resolved(RaidStatus.UNKNOWN, null));
                if (!lookup.ended().isEmpty())
                    yield CompletableFuture.completedFuture(new Resolved(RaidStatus.ENDED, end));
                yield store.apply(end).thenApply(stored -> new Resolved(RaidStatus.ENDED, stored));
            }
            case DEAD -> {
                RaidTurnPacket last = lookup.turn().isEmpty() ? null : codec.decodeRaidTurn(lookup.turn());
                yield store.apply(RaidRecords.aborted(raidId, RaidRecords.DEAD_REASON,
                                RaidRecords.players(lookup.players()), lookup.lives(), last))
                        .thenApply(stored -> new Resolved(RaidStatus.ENDED, stored));
            }
            case RUNNING -> CompletableFuture.completedFuture(new Resolved(RaidStatus.RUNNING, null));
            case UNKNOWN -> CompletableFuture.completedFuture(new Resolved(RaidStatus.UNKNOWN, null));
        };
    }

    private Duration resultTtl() {
        return this.plugin.configuration().raidOrDefault().resultTtl();
    }

    @Override
    public int ownMaxHp(String species, @Nullable String form, int level) {
        return PokeCoreAPI.get()
                .species()
                .findSpecies(species)
                .map(found -> {
                    SpeciesVariant variant = found.variant(form);
                    return StatCalculator.calculate(Stat.HP, variant.baseStats().hp(), RaidBoss.MAX_IV, 0, level, null);
                })
                .orElse(0);
    }

    // ---- Worker packets ----

    /**
     * A raid packet from this server's exchange. Never throws.
     */
    public void receive(Packet packet) {
        switch (packet) {
            case RaidTurnPacket turn -> {
                Hosted raid = this.hosted.get(turn.raidId());
                if (raid != null)
                    raid.turn(turn);
            }
            case RaidEndedPacket ended -> {
                Hosted raid = this.hosted.get(ended.raidId());
                if (raid != null)
                    this.endAsStored(raid, ended);
            }
            default -> {
            }
        }
    }

    static RaidResult result(RaidEndedPacket packet, @Nullable String tag) {
        List<RaidPlayerResult> players = new ArrayList<>();
        for (com.astralrealms.poke.battle.network.packet.RaidPlayerResult player : packet.players())
            players.add(new RaidPlayerResult(player.playerId(), player.battleId(), player.damage(),
                    packet.bossMaxHp() <= 0 ? 0 : (double) player.damage() / packet.bossMaxHp(), player.livesLost(),
                    player.livesLeft(), player.present()));
        return new RaidResult(packet.raidId(), outcome(packet.outcome()), packet.reason(), packet.turns(),
                packet.bossHp(), packet.bossMaxHp(), players, tag);
    }

    static RaidOutcome outcome(String outcome) {
        return switch (outcome) {
            case RaidEndedPacket.VICTORY -> RaidOutcome.VICTORY;
            case RaidEndedPacket.DEFEAT_LIVES -> RaidOutcome.DEFEAT_LIVES;
            case RaidEndedPacket.DEFEAT_TURNS -> RaidOutcome.DEFEAT_TURNS;
            default -> RaidOutcome.ABORTED;
        };
    }

    /**
     * Ends the raid here with the end stored for it: {@code end} unless another was stored first (its worker stores
     * its own too). Redis unreachable: with {@code end}.
     */
    private CompletableFuture<Void> endAsStored(Hosted raid, RaidEndedPacket end) {
        return this.records.storeRaidEnd(end, this.resultTtl())
                .exceptionally(throwable -> {
                    this.plugin.getSLF4JLogger().warn("Raid {}: its end could not be stored ({})", raid.raidId,
                            throwable.getMessage());
                    return end;
                })
                .thenAccept(stored -> this.end(raid, result(stored, raid.tag())));
    }

    private void end(Hosted raid, RaidResult result) {
        if (!raid.ended.compareAndSet(false, true))
            return;
        this.hosted.remove(raid.raidId, raid);
        this.records.releaseRaidHost(raid.raidId).exceptionally(_ -> null);
        this.plugin.getSLF4JLogger().info("Raid {} ended: {} ({}) after {} turn(s)", raid.raidId, result.outcome(),
                result.reason(), result.turns());
        try {
            Bukkit.getPluginManager().callEvent(new RaidEndedEvent(result));
        } catch (RuntimeException e) {
            this.plugin.getSLF4JLogger().error("Raid {}: a RaidEndedEvent listener failed", raid.raidId, e);
        }
        PokeCoreAPI.get().analytics().track(PokeBattleAnalytics.RAID_BATTLE_ENDED, (UUID) null, Map.of(
                "raid_id", raid.raidId,
                "outcome", result.outcome().name().toLowerCase(Locale.ROOT),
                "turns", result.turns(),
                "players_count", result.players().size()));
        raid.result.complete(result);
    }

    // ---- Abort, lease, shutdown ----

    /**
     * Asks the worker running the raid to stop it (the one in Redis: it may have moved). An end that never comes is
     * taken as aborted after twice {@code battle.end-timeout}, and that is <b>final</b>: the worker is asked again,
     * every player's own battle is stopped on whichever server shows it ({@link #stopBattles}; each released as
     * aborted if the worker never answers for it), the abort is stored as the raid's result (unless an end was stored
     * first: the raid then ends here with that one) and a later end from the worker is dropped. The lease goes with it,
     * so a worker that missed both stops aborts the raid on its own.
     */
    void abort(Hosted raid, String reason) {
        if (raid.ended.get() || !raid.aborting.compareAndSet(false, true))
            return;
        this.askStop(raid, reason);
        long wait = this.plugin.configuration().battle().endTimeout().toMillis() * 2;
        Bukkit.getAsyncScheduler().runDelayed(this.plugin, _ -> {
            if (raid.ended.get())
                return;
            this.plugin.getSLF4JLogger().warn("Raid {}: its worker did not confirm the stop, taken as aborted",
                    raid.raidId);
            this.askStop(raid, reason);
            // No player keeps fighting a raid settled as aborted, on any server
            this.stopBattles(raid, reason);
            this.endAsStored(raid, raid.aborted(reason));
        }, wait, TimeUnit.MILLISECONDS);
    }

    /**
     * Stops every player's own battle of the raid with no winner, where it runs: on this server directly, on another
     * one through its shard exchange ({@link BattleTransport#abortOnShard}), routed by each battle's record
     * ({@link RaidRecords#route}). A battle whose server is down is left: nothing shows it. Redis unreachable: the
     * battles here only.
     */
    CompletableFuture<Void> stopBattles(Hosted raid, String reason) {
        List<UUID> battleIds = List.copyOf(raid.battles.values());
        return this.records.states(battleIds)
                .exceptionally(throwable -> {
                    this.plugin.getSLF4JLogger().warn("Raid {}: its battles' servers are unknown ({}), stopping the "
                            + "ones here", raid.raidId, throwable.getMessage());
                    return Map.of();
                })
                .thenAccept(states -> {
                    RaidRecords.Routes routes = RaidRecords.route(battleIds, states, this.shardId, this.shardOnline);
                    for (UUID battleId : routes.local())
                        this.battles.abort(battleId, reason);
                    routes.remote().forEach((shard, ids) -> {
                        for (UUID battleId : ids)
                            this.transport.abortOnShard(shard, battleId, reason).exceptionally(throwable -> {
                                this.plugin.getSLF4JLogger().warn("Raid {}: could not stop battle {} on {}",
                                        raid.raidId, battleId, shard, throwable);
                                return null;
                            });
                    });
                    if (!routes.gone().isEmpty())
                        this.plugin.getSLF4JLogger().info("Raid {}: {} battle(s) on servers that are down left as they "
                                + "are", raid.raidId, routes.gone().size());
                });
    }

    private void askStop(Hosted raid, String reason) {
        this.records.state(raid.raidId)
                .thenApply(state -> state.workerId() != null ? state.workerId() : raid.workerId)
                .exceptionally(_ -> raid.workerId)
                .thenAccept(workerId -> {
                    if (workerId != null)
                        this.transport.endRaid(workerId, raid.raidId, reason).exceptionally(_ -> null);
                });
    }

    /**
     * Sets every hosted raid's lease again (every {@code recovery.check-interval}), and checks their workers: a raid
     * whose worker died and that no player's server recovered within {@code raid.dead-worker-grace} is aborted; one
     * whose worker ended it while this host missed the end is ended here from its record.
     */
    public void refreshLeases() {
        List<Hosted> running = new ArrayList<>();
        for (Hosted raid : this.hosted.values()) {
            if (raid.workerId == null)
                continue;
            this.lease(raid);
            running.add(raid);
        }
        if (running.isEmpty())
            return;
        this.records.states(running.stream().map(raid -> raid.raidId).toList())
                .thenAccept(states -> {
                    long now = System.currentTimeMillis();
                    for (Hosted raid : running) {
                        BattleRecords.State state = states.get(raid.raidId);
                        if (state != null)
                            this.check(raid, state.status(), now);
                    }
                })
                .exceptionally(throwable -> {
                    this.plugin.debug("Raid record check failed ({})", throwable.getMessage());
                    return null;
                });
    }

    private void check(Hosted raid, BattleRecords.Status status, long now) {
        if (raid.ended.get())
            return;
        switch (status) {
            case ALIVE -> raid.deadSince = 0;
            case ENDED -> this.records.raidLookup(raid.raidId)
                    .thenAccept(lookup -> {
                        String encoded = RaidRecords.storedEnd(lookup);
                        RaidEndedPacket end = encoded == null ? null : this.records.decodeRaidEnd(encoded);
                        if (end != null)
                            this.endAsStored(raid, end);
                    })
                    .exceptionally(_ -> null);
            case DEAD, MISSING -> {
                if (raid.deadSince == 0) {
                    raid.deadSince = now;
                    return;
                }
                if (deadTooLong(raid.deadSince, now, this.plugin.configuration().raidOrDefault().deadWorkerGrace())) {
                    this.plugin.getSLF4JLogger().warn("Raid {}: its worker is gone ({}) and nobody recovered it, "
                            + "aborting", raid.raidId, status);
                    this.abort(raid, "worker lost");
                }
            }
        }
    }

    /** Whether a raid whose worker is gone since {@code since} waited its grace. */
    static boolean deadTooLong(long since, long now, Duration grace) {
        return since > 0 && now - since >= grace.toMillis();
    }

    private void lease(Hosted raid) {
        Duration lease = this.plugin.configuration().raidOrDefault().hostLease();
        this.records.leaseRaidHost(raid.raidId, this.shardId, lease).exceptionally(throwable -> {
            this.plugin.debug("Raid {}: lease refresh failed ({})", raid.raidId, throwable.getMessage());
            return null;
        });
    }

    /**
     * Server stopping: its raids are aborted (the players' battles end with them; a player away gets that end when
     * they come back). The lease goes too, so a stop the worker misses still aborts the raid.
     */
    public void shutdown() {
        for (Hosted raid : List.copyOf(this.hosted.values())) {
            if (raid.workerId != null)
                this.transport.endRaid(raid.workerId, raid.raidId, "host stopping").exceptionally(_ -> null);
            // Stored as the raid's result (unless an end was stored first), a short wait at most: the server stops
            try {
                this.endAsStored(raid, raid.aborted("host stopping")).get(SHUTDOWN_STORE_WAIT_MS, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (Exception e) {
                this.plugin.getSLF4JLogger().warn("Raid {}: its abort was not stored in time", raid.raidId);
            }
            // Not stored in time: ended here anyway (the worker stores its own abort, a dead raid is found dead later)
            this.end(raid, result(raid.aborted("host stopping"), raid.tag()));
        }
    }

    private static final long SHUTDOWN_STORE_WAIT_MS = 2_000;

    // ---- A hosted raid ----

    private final class Hosted implements RaidHandle {

        private final UUID raidId;
        private final RaidRequest request;
        /** Each player's own battle, by player. */
        private final Map<UUID, UUID> battles = new ConcurrentHashMap<>();
        private final CompletableFuture<RaidResult> result = new CompletableFuture<>();
        private final AtomicBoolean ended = new AtomicBoolean();
        /** An abort is under way (its fallback is scheduled once). */
        private final AtomicBoolean aborting = new AtomicBoolean();
        /** When its worker was first seen gone, 0 while it beats. */
        private volatile long deadSince;
        /** Shields already reported to analytics (a turn may come twice after a recovery). */
        private final Set<Integer> shields = ConcurrentHashMap.newKeySet();
        private volatile @Nullable String workerId;
        private volatile @Nullable RaidTurnPacket lastTurn;

        private Hosted(UUID raidId, RaidRequest request) {
            this.raidId = raidId;
            this.request = request;
        }

        @Override
        public UUID raidId() {
            return this.raidId;
        }

        @Override
        public List<UUID> players() {
            return this.request.players().stream().map(RaidPlayer::player).map(player -> player.getUniqueId()).toList();
        }

        @Override
        public Optional<UUID> battleOf(UUID playerId) {
            return Optional.ofNullable(this.battles.get(playerId));
        }

        @Override
        public @Nullable String tag() {
            return this.request.tag();
        }

        @Override
        public CompletableFuture<RaidResult> result() {
            return this.result;
        }

        @Override
        public void abort(String reason) {
            RaidServiceImpl.this.abort(this, reason);
        }

        /** A turn begins: fired in order, a turn older than the last one dropped. */
        private synchronized void turn(RaidTurnPacket turn) {
            RaidTurnPacket last = this.lastTurn;
            if (this.ended.get() || (last != null && turn.turn() <= last.turn()))
                return;
            this.lastTurn = turn;
            // Kept in the durable record: what a raid found dead later reports
            RaidServiceImpl.this.records.recordRaidTurn(this.raidId, turn).exceptionally(_ -> null);
            List<RaidTurnEvent.Player> players = turn.players()
                    .stream()
                    .map(player -> new RaidTurnEvent.Player(player.playerId(), player.livesLeft(), player.damage(),
                            player.state()))
                    .toList();
            Bukkit.getPluginManager().callEvent(new RaidTurnEvent(this.raidId, turn.turn(), turn.turnLimit(),
                    turn.bossHp(), turn.bossMaxHp(), turn.shield(), turn.shieldTriggered(), players, this.tag()));
            if (turn.shieldTriggered() && this.shields.add(turn.shield()))
                PokeCoreAPI.get().analytics().track(PokeBattleAnalytics.RAID_SHIELD_TRIGGERED, (UUID) null, Map.of(
                        "raid_id", this.raidId,
                        "shield_index", turn.shield(),
                        "turn", turn.turn()));
        }

        /** Each player's own battle, in the request's order. */
        private Map<UUID, UUID> playerBattles() {
            Map<UUID, UUID> ordered = new LinkedHashMap<>();
            for (UUID playerId : this.players())
                ordered.put(playerId, this.battles.getOrDefault(playerId, playerId));
            return ordered;
        }

        /** The raid as it stood at its last turn, ended with no winner. */
        private RaidEndedPacket aborted(String reason) {
            return RaidRecords.aborted(this.raidId, reason, this.playerBattles(), this.request.rules().lives(),
                    this.lastTurn);
        }
    }
}
