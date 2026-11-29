package com.astralrealms.poke.battle.service;

import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import org.jetbrains.annotations.Nullable;

import com.astralrealms.core.cache.CacheService;
import com.astralrealms.core.packet.Packet;
import com.astralrealms.core.packet.io.PacketDeserializer;
import com.astralrealms.core.packet.io.PacketSerializer;
import com.astralrealms.poke.battle.model.BattleContext;
import com.astralrealms.poke.battle.network.PokeBattleKeys;
import com.astralrealms.poke.battle.network.PokeBattlePacketRegistry;
import com.astralrealms.poke.battle.network.packet.BattleEndedPacket;
import com.astralrealms.poke.battle.network.packet.RaidEndedPacket;
import com.astralrealms.poke.battle.network.packet.RaidTurnPacket;

import io.lettuce.core.ScriptOutputType;
import io.lettuce.core.SetArgs;

/**
 * A battle's records in Redis, as the shards see them: whether its worker still runs it, the end it left, who settled
 * it, and the context a shard needs to take it over (see {@link PokeBattleKeys}).
 */
public class BattleRecords {

    /**
     * Where a battle stands, network-wide.
     */
    public enum Status {
        /** Its worker beats. */
        ALIVE,
        /** Its worker is gone (no heartbeat, or a restarted process): it must be recovered on another one. */
        DEAD,
        /** It ended; its ended packet waits to be settled. */
        ENDED,
        /** No record (expired, or never started). */
        MISSING,
    }

    /**
     * @param workerId the worker that runs it, null when missing
     * @param shardId  the shard it reports to, null when missing
     */
    public record State(Status status, @Nullable String workerId, @Nullable String shardId) {
    }

    // Returns {status, workerId, shardId}
    private static final String STATE = """
            local owner = redis.call('HGET', KEYS[1], 'workerId')
            if not owner then
              return {'MISSING', '', ''}
            end
            local shard = redis.call('HGET', KEYS[1], 'shardId') or ''
            if redis.call('HEXISTS', KEYS[1], 'ended') == 1 then
              return {'ENDED', owner, shard}
            end
            local instance = redis.call('HGET', KEYS[1], 'instance')
            local beating = redis.call('HGET', ARGV[1] .. owner, 'instance')
            if beating and beating == instance then
              return {'ALIVE', owner, shard}
            end
            return {'DEAD', owner, shard}""";
    // STATE for every key, flattened: {status, workerId, shardId} per battle, in order. A worker's heartbeat is read
    // once however many of its battles are checked
    private static final String STATES = """
            local result = {}
            local beats = {}
            for _, key in ipairs(KEYS) do
              local owner = redis.call('HGET', key, 'workerId')
              if not owner then
                table.insert(result, 'MISSING'); table.insert(result, ''); table.insert(result, '')
              else
                local shard = redis.call('HGET', key, 'shardId') or ''
                local status
                if redis.call('HEXISTS', key, 'ended') == 1 then
                  status = 'ENDED'
                else
                  local beating = beats[owner]
                  if beating == nil then
                    beating = redis.call('HGET', ARGV[1] .. owner, 'instance') or false
                    beats[owner] = beating
                  end
                  local instance = redis.call('HGET', key, 'instance')
                  if beating and beating == instance then
                    status = 'ALIVE'
                  else
                    status = 'DEAD'
                  end
                end
                table.insert(result, status); table.insert(result, owner); table.insert(result, shard)
              end
            end
            return result""";

    /**
     * Who settles a battle's end. A claim is a lease ({@code settledBy}, {@code settleUntil}) until the settlement is
     * written and confirmed ({@code settled}): a shard that stops between its claim and the database leaves a claim
     * that another one (or itself, restarted) takes again once the lease is over. The database side is idempotent
     * (redeemed roll, versioned creatures), so settling twice writes once.
     */
    public enum Claim {
        /** This shard settles it. */
        CLAIMED,
        /** This shard settles it, after an earlier claim that was never confirmed: it may have been written. */
        RETAKEN,
        /** Another shard settled it. */
        SETTLED,
        /** Another shard is settling it (its lease runs): asked again once the lease is over. */
        BUSY,
    }

    // Only one shard settles a battle; a battle whose record expired has nobody else to race with.
    // ARGV: shard, now (ms), lease (ms). Returns 1 claimed, 2 retaken, 0 settled, -1 busy
    private static final String CLAIM_SETTLEMENT = """
            if redis.call('EXISTS', KEYS[1]) == 0 then
              return 1
            end
            if redis.call('HEXISTS', KEYS[1], 'settled') == 1 then
              return 0
            end
            local now = tonumber(ARGV[2])
            local by = redis.call('HGET', KEYS[1], 'settledBy')
            if by and by ~= ARGV[1] then
              local lease = tonumber(redis.call('HGET', KEYS[1], 'settleUntil') or '0')
              if lease > now then
                return -1
              end
            end
            redis.call('HSET', KEYS[1], 'settledBy', ARGV[1], 'settleUntil', tostring(now + tonumber(ARGV[3])))
            if by then
              return 2
            end
            return 1""";
    private static final String CONFIRM_SETTLEMENT = """
            if redis.call('EXISTS', KEYS[1]) == 1 then
              redis.call('HSET', KEYS[1], 'settled', ARGV[1])
            end
            return 1""";

    /**
     * A raid's records as one read ({@link #raidLookup}): its durable record ({@link PokeBattleKeys#raidResult}), the
     * worker's record under the raid id ({@link PokeBattleKeys#battle}) and its host's lease.
     *
     * @param recorded    the durable record exists
     * @param ended       its stored end (base64 {@code RaidEndedPacket}), empty when none
     * @param workerEnded the end the worker left in its own record, empty when none (or expired)
     * @param leased      its host's lease is held
     * @param worker      the worker's record, as for a battle ({@link #state})
     * @param players     {@code playerId:battleId,...}, empty when unknown
     * @param lives       lives per player, 0 when unknown
     * @param turn        its last {@code RaidTurnPacket} (base64), empty when none
     */
    public record RaidLookup(boolean recorded, String ended, String workerEnded, boolean leased, Status worker,
                             String players, int lives, String turn) {
    }

    // Returns {recorded, ended, workerEnded, leased, worker status, players, lives, turn}, every one a string
    private static final String RAID_LOOKUP = """
            local recorded = redis.call('EXISTS', KEYS[1])
            local ended = redis.call('HGET', KEYS[1], 'ended') or ''
            local workerEnded = redis.call('HGET', KEYS[2], 'ended') or ''
            local leased = redis.call('EXISTS', KEYS[3])
            local status = 'MISSING'
            local owner = redis.call('HGET', KEYS[2], 'workerId')
            if owner then
              if workerEnded ~= '' then
                status = 'ENDED'
              else
                local instance = redis.call('HGET', KEYS[2], 'instance')
                local beating = redis.call('HGET', ARGV[1] .. owner, 'instance')
                if beating and beating == instance then
                  status = 'ALIVE'
                else
                  status = 'DEAD'
                end
              end
            end
            return {tostring(recorded), ended, workerEnded, tostring(leased), status,
              redis.call('HGET', KEYS[1], 'players') or '', redis.call('HGET', KEYS[1], 'lives') or '0',
              redis.call('HGET', KEYS[1], 'turn') or ''}""";
    // The first end stored stays; returns the stored one. ARGV: the end (base64), the record's TTL (ms)
    private static final String STORE_RAID_END = """
            redis.call('HSETNX', KEYS[1], 'ended', ARGV[1])
            redis.call('PEXPIRE', KEYS[1], ARGV[2])
            return redis.call('HGET', KEYS[1], 'ended')""";

    // A raid's last turn, and the record's TTL in the same step. ARGV: the turn (base64), the record's TTL (ms)
    static final String RECORD_RAID_TURN = """
            redis.call('HSET', KEYS[1], 'turn', ARGV[1])
            redis.call('PEXPIRE', KEYS[1], ARGV[2])
            return 1""";

    private final CacheService cache;
    private final PacketDeserializer deserializer = new PacketDeserializer(new PokeBattlePacketRegistry());
    private final PacketSerializer serializer = new PacketSerializer(new PokeBattlePacketRegistry());

    public BattleRecords(CacheService cache) {
        this.cache = cache;
    }

    public CompletableFuture<State> state(UUID battleId) {
        return this.cache.runAsync(commands -> commands
                .<List<String>>eval(STATE, ScriptOutputType.MULTI,
                        new String[]{PokeBattleKeys.battle(battleId)}, PokeBattleKeys.worker(""))
                .toCompletableFuture()
                .thenApply(result -> new State(Status.valueOf(result.get(0)),
                        result.get(1).isEmpty() ? null : result.get(1),
                        result.get(2).isEmpty() ? null : result.get(2))));
    }

    /**
     * {@link #state} of several battles in one round trip.
     */
    public CompletableFuture<Map<UUID, State>> states(List<UUID> battleIds) {
        if (battleIds.isEmpty())
            return CompletableFuture.completedFuture(Map.of());
        String[] keys = battleIds.stream().map(PokeBattleKeys::battle).toArray(String[]::new);
        return this.cache.runAsync(commands -> commands
                .<List<String>>eval(STATES, ScriptOutputType.MULTI, keys, PokeBattleKeys.worker(""))
                .toCompletableFuture()
                .thenApply(result -> states(battleIds, result)));
    }

    static Map<UUID, State> states(List<UUID> battleIds, List<String> flat) {
        Map<UUID, State> states = new LinkedHashMap<>();
        for (int i = 0; i < battleIds.size() && 3 * i + 2 < flat.size(); i++)
            states.put(battleIds.get(i), new State(Status.valueOf(flat.get(3 * i)),
                    flat.get(3 * i + 1).isEmpty() ? null : flat.get(3 * i + 1),
                    flat.get(3 * i + 2).isEmpty() ? null : flat.get(3 * i + 2)));
        return states;
    }

    /**
     * Claims the settlement of a battle's end for {@code lease}: past it, a claim never confirmed
     * ({@link #confirmSettlement}) is taken again.
     */
    public CompletableFuture<Claim> claimSettlement(UUID battleId, String shardId, Duration lease) {
        return this.cache.runAsync(commands -> commands
                .<Long>eval(CLAIM_SETTLEMENT, ScriptOutputType.INTEGER, new String[]{PokeBattleKeys.battle(battleId)},
                        shardId, Long.toString(System.currentTimeMillis()), Long.toString(lease.toMillis()))
                .toCompletableFuture()
                .thenApply(BattleRecords::claim));
    }

    static Claim claim(@Nullable Long result) {
        if (result == null)
            return Claim.BUSY;
        return switch (result.intValue()) {
            case 1 -> Claim.CLAIMED;
            case 2 -> Claim.RETAKEN;
            case 0 -> Claim.SETTLED;
            default -> Claim.BUSY;
        };
    }

    /**
     * The settlement this shard claimed is written: nobody takes it again.
     */
    public CompletableFuture<Void> confirmSettlement(UUID battleId, String shardId) {
        return this.cache.runAsync(commands -> commands
                .<Long>eval(CONFIRM_SETTLEMENT, ScriptOutputType.INTEGER, new String[]{PokeBattleKeys.battle(battleId)},
                        shardId)
                .toCompletableFuture()
                .thenApply(_ -> null));
    }

    /**
     * The end the worker left for a shard that missed it.
     */
    public CompletableFuture<Optional<BattleEndedPacket>> ended(UUID battleId) {
        return this.cache.runAsync(commands -> commands
                .hget(PokeBattleKeys.battle(battleId), "ended")
                .toCompletableFuture()
                .thenApply(encoded -> {
                    if (encoded == null)
                        return Optional.empty();
                    Packet packet = this.deserializer.deserialize(Base64.getDecoder().decode(encoded));
                    return packet instanceof BattleEndedPacket ended ? Optional.of(ended) : Optional.empty();
                }));
    }

    /**
     * Records that this shard now shows the battle (the worker does too once it gets the attach): until then a check
     * would see the previous shard and let the battle go.
     */
    public CompletableFuture<Void> moveTo(UUID battleId, String shardId) {
        return this.cache.runAsync(commands -> commands
                .hset(PokeBattleKeys.battle(battleId), "shardId", shardId)
                .toCompletableFuture()
                .thenApply(_ -> null));
    }

    /**
     * The raid host's lease ({@link PokeBattleKeys#raidHost}): set again while the raid runs, the worker aborts it once
     * it is gone.
     */
    public CompletableFuture<Void> leaseRaidHost(UUID raidId, String shardId, Duration ttl) {
        return this.cache.runAsync(commands -> commands
                .set(PokeBattleKeys.raidHost(raidId), shardId, SetArgs.Builder.px(ttl.toMillis()))
                .toCompletableFuture()
                .thenApply(_ -> null));
    }

    public CompletableFuture<Void> releaseRaidHost(UUID raidId) {
        return this.cache.runAsync(commands -> commands
                .del(PokeBattleKeys.raidHost(raidId))
                .toCompletableFuture()
                .thenApply(_ -> null));
    }

    /**
     * Opens a raid's durable record once a worker took it: its host, players and lives, kept {@code ttl}.
     *
     * @param players {@code playerId:battleId,...}, in the raid's order
     */
    public CompletableFuture<Void> openRaid(UUID raidId, String hostId, String players, int lives, Duration ttl) {
        String key = PokeBattleKeys.raidResult(raidId);
        return this.cache.runAsync(commands -> commands
                .hset(key, Map.of("host", hostId, "startedAt", Long.toString(System.currentTimeMillis()),
                        "players", players, "lives", Integer.toString(lives)))
                .thenCompose(_ -> commands.pexpire(key, ttl.toMillis()))
                .toCompletableFuture()
                .thenApply(_ -> null));
    }

    /**
     * Keeps a raid's last turn in its durable record, and keeps the record {@code ttl} from now in the same step: a turn
     * may come before the record is opened ({@link #openRaid}, which may fail), and never leaves a key without a TTL.
     */
    public CompletableFuture<Void> recordRaidTurn(UUID raidId, RaidTurnPacket turn, Duration ttl) {
        return this.cache.runAsync(commands -> commands
                .<Long>eval(RECORD_RAID_TURN, ScriptOutputType.INTEGER, new String[]{PokeBattleKeys.raidResult(raidId)},
                        this.encode(turn), Long.toString(ttl.toMillis()))
                .toCompletableFuture()
                .thenApply(_ -> null));
    }

    /**
     * Stores a raid's end unless one is stored already, and keeps the record {@code ttl} from now.
     *
     * @return the raid's stored end: this one, or the one stored first
     */
    public CompletableFuture<RaidEndedPacket> storeRaidEnd(RaidEndedPacket ended, Duration ttl) {
        return this.cache.runAsync(commands -> commands
                .<String>eval(STORE_RAID_END, ScriptOutputType.VALUE,
                        new String[]{PokeBattleKeys.raidResult(ended.raidId())}, this.encode(ended),
                        Long.toString(ttl.toMillis()))
                .toCompletableFuture()
                .thenApply(stored -> {
                    RaidEndedPacket packet = stored == null ? null : this.decodeRaidEnd(stored);
                    return packet != null ? packet : ended;
                }));
    }

    /**
     * Everything that tells where a raid stands, in one round trip.
     */
    public CompletableFuture<RaidLookup> raidLookup(UUID raidId) {
        return this.cache.runAsync(commands -> commands
                .<List<String>>eval(RAID_LOOKUP, ScriptOutputType.MULTI,
                        new String[]{PokeBattleKeys.raidResult(raidId), PokeBattleKeys.battle(raidId),
                                PokeBattleKeys.raidHost(raidId)}, PokeBattleKeys.worker(""))
                .toCompletableFuture()
                .thenApply(BattleRecords::raidLookup));
    }

    static RaidLookup raidLookup(List<String> flat) {
        int lives;
        try {
            lives = Integer.parseInt(flat.get(6));
        } catch (NumberFormatException e) {
            lives = 0;
        }
        return new RaidLookup("1".equals(flat.get(0)), flat.get(1), flat.get(2), "1".equals(flat.get(3)),
                Status.valueOf(flat.get(4)), flat.get(5), lives, flat.get(7));
    }

    /**
     * A {@code RaidEndedPacket} as stored (base64); null when it is not one.
     */
    public @Nullable RaidEndedPacket decodeRaidEnd(String encoded) {
        Packet packet = this.deserializer.deserialize(Base64.getDecoder().decode(encoded));
        return packet instanceof RaidEndedPacket ended ? ended : null;
    }

    /**
     * A {@code RaidTurnPacket} as stored (base64); null when it is not one.
     */
    public @Nullable RaidTurnPacket decodeRaidTurn(String encoded) {
        Packet packet = this.deserializer.deserialize(Base64.getDecoder().decode(encoded));
        return packet instanceof RaidTurnPacket turn ? turn : null;
    }

    public String encode(Packet packet) {
        return Base64.getEncoder().encodeToString(this.serializer.serialize(packet));
    }

    public CompletableFuture<Void> saveContext(BattleContext context, Duration ttl) {
        return this.cache.runAsync(commands -> commands
                .set(PokeBattleKeys.battleContext(context.battleId()), context.toJson(), SetArgs.Builder.px(ttl.toMillis()))
                .toCompletableFuture()
                .thenApply(_ -> null));
    }

    public CompletableFuture<Optional<BattleContext>> context(UUID battleId) {
        return this.cache.runAsync(commands -> commands
                .get(PokeBattleKeys.battleContext(battleId))
                .toCompletableFuture()
                .thenApply(json -> Optional.ofNullable(json).map(BattleContext::fromJson)));
    }

    public CompletableFuture<Void> refreshContext(UUID battleId, Duration ttl) {
        return this.cache.runAsync(commands -> commands
                .pexpire(PokeBattleKeys.battleContext(battleId), ttl.toMillis())
                .toCompletableFuture()
                .thenApply(_ -> null));
    }

    public CompletableFuture<Void> deleteContext(UUID battleId) {
        return this.cache.runAsync(commands -> commands
                .del(PokeBattleKeys.battleContext(battleId))
                .toCompletableFuture()
                .thenApply(_ -> null));
    }
}
