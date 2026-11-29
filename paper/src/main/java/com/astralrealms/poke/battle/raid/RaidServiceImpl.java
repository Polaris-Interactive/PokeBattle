package com.astralrealms.poke.battle.raid;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.bukkit.Bukkit;
import org.jetbrains.annotations.Nullable;

import com.astralrealms.core.packet.Packet;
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
import com.astralrealms.poke.battle.network.BattleTransport;
import com.astralrealms.poke.battle.network.packet.RaidEndedPacket;
import com.astralrealms.poke.battle.network.packet.RaidPlayerTurn;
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
 * (resumes where it was). A host that stops aborts its raids ({@link #shutdown}); one that crashes loses its lease and
 * the worker aborts them; a host that missed an end reads it back with {@link #result}.
 */
public class RaidServiceImpl implements RaidService {

    private final PokeBattle plugin;
    private final BattleServiceImpl battles;
    private final BattleTransport transport;
    private final BattleRecords records;
    private final String shardId;
    private final Map<UUID, Hosted> hosted = new ConcurrentHashMap<>();

    public RaidServiceImpl(PokeBattle plugin, BattleServiceImpl battles, BattleTransport transport,
                           BattleRecords records, String shardId) {
        this.plugin = plugin;
        this.battles = battles;
        this.transport = transport;
        this.records = records;
        this.shardId = shardId;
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
        return this.records.raidEnded(raidId).thenApply(ended -> ended.map(packet -> result(packet, null)));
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
                    this.end(raid, result(ended, raid.tag()));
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
     * every player's own battle on this server is stopped (each released as aborted if the worker never answers for
     * it), the raid ends here as {@link RaidOutcome#ABORTED} and a later end from the worker is dropped. The lease goes
     * with it, so a worker that missed both stops aborts the raid on its own.
     */
    void abort(Hosted raid, String reason) {
        if (raid.ended.get())
            return;
        this.askStop(raid, reason);
        long wait = this.plugin.configuration().battle().endTimeout().toMillis() * 2;
        Bukkit.getAsyncScheduler().runDelayed(this.plugin, _ -> {
            if (raid.ended.get())
                return;
            this.plugin.getSLF4JLogger().warn("Raid {}: its worker did not confirm the stop, taken as aborted",
                    raid.raidId);
            this.askStop(raid, reason);
            // No player keeps fighting a raid settled as aborted
            for (UUID battleId : raid.battles.values())
                this.battles.abort(battleId, reason);
            this.end(raid, raid.aborted(reason));
        }, wait, TimeUnit.MILLISECONDS);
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
     * Sets every hosted raid's lease again (every {@code recovery.check-interval}).
     */
    public void refreshLeases() {
        for (Hosted raid : this.hosted.values())
            if (raid.workerId != null)
                this.lease(raid);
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
            this.end(raid, raid.aborted("host stopping"));
        }
    }

    // ---- A hosted raid ----

    private final class Hosted implements RaidHandle {

        private final UUID raidId;
        private final RaidRequest request;
        /** Each player's own battle, by player. */
        private final Map<UUID, UUID> battles = new ConcurrentHashMap<>();
        private final CompletableFuture<RaidResult> result = new CompletableFuture<>();
        private final AtomicBoolean ended = new AtomicBoolean();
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

        /** The raid as it stood at its last turn, ended with no winner. */
        private RaidResult aborted(String reason) {
            RaidTurnPacket last = this.lastTurn;
            int maxHp = last == null ? 0 : last.bossMaxHp();
            List<RaidPlayerResult> players = new ArrayList<>();
            for (UUID playerId : this.players()) {
                RaidPlayerTurn turn = last == null ? null : last.players()
                        .stream()
                        .filter(player -> player.playerId().equals(playerId))
                        .findFirst()
                        .orElse(null);
                int lives = this.request.rules().lives();
                int left = turn == null ? lives : turn.livesLeft();
                int damage = turn == null ? 0 : turn.damage();
                players.add(new RaidPlayerResult(playerId, this.battles.getOrDefault(playerId, playerId), damage,
                        maxHp <= 0 ? 0 : (double) damage / maxHp, lives - left, left,
                        turn == null || !turn.state().equals("left")));
            }
            return new RaidResult(this.raidId, RaidOutcome.ABORTED, reason, last == null ? 0 : last.turn(),
                    last == null ? 0 : last.bossHp(), maxHp, players, this.tag());
        }
    }
}
