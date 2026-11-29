package com.astralrealms.poke.battle.network;

import java.util.UUID;

import lombok.experimental.UtilityClass;

/**
 * Redis keys shared by the shards and the workers.
 * <ul>
 *     <li>{@link #battle}: hash {@code workerId, instance, shardId, format, seed, turn, createdAt, start}. Claimed by a
 *     worker with {@code HSETNX workerId} before it accepts a start, so a redelivered start is never run twice; taken
 *     over by another worker when {@code instance} no longer beats. TTL refreshed on every turn. Once ended:
 *     {@code result, endedAt, ended} (the ended packet, base64), then {@code settledBy, settleUntil}, the shard that
 *     claimed its settlement and until when, and {@code settled} once that shard wrote it (a claim never confirmed is
 *     taken again past {@code settleUntil}).</li>
 *     <li>{@link #battleContext}: what a shard needs to show and settle the battle besides the worker's packets
 *     (written by the shard that started it, JSON), so another shard can take it over.</li>
 *     <li>{@link #battleLog}: list of the simulator inputs in order, enough to replay the battle on another worker
 *     (the simulator is deterministic from its seed).</li>
 *     <li>{@link #worker}: hash {@code instance, battles, capacity, startedAt}, a heartbeat with a TTL of a few
 *     seconds. A missing key, or another {@code instance} than the battle's, means its battles are lost with it.</li>
 *     <li>{@link #playerBattle}: the battle a player is in, the per-player lock.</li>
 *     <li>{@link #raidHost}: a raid's host lease. A raid's own record is a {@link #battle} hash under the raid id (its
 *     start and its log); each player's mirror battle is a {@link #battle} hash with a {@code raid} field.</li>
 *     <li>{@link #raidResult}: a raid's durable record and result, kept a week after its end.</li>
 * </ul>
 */
@UtilityClass
public class PokeBattleKeys {

    private static final String PREFIX = "pokebattle:";

    public static String battle(UUID battleId) {
        return PREFIX + "battle:" + battleId;
    }

    public static String battleLog(UUID battleId) {
        return PREFIX + "battle:" + battleId + ":log";
    }

    public static String battleContext(UUID battleId) {
        return PREFIX + "battle:" + battleId + ":context";
    }

    public static String worker(String workerId) {
        return PREFIX + "worker:" + workerId;
    }

    /**
     * Set by a raid's host shard with a short TTL, refreshed while the raid runs: the worker aborts a raid whose host is
     * gone (crashed without stopping it).
     */
    public static String raidHost(UUID raidId) {
        return PREFIX + "raid:" + raidId + ":host";
    }

    /**
     * A raid's durable record (hash), kept {@code raid.result-ttl} (7 days by default): {@code host, startedAt,
     * players} ({@code playerId:battleId,...} in order), {@code lives} and {@code turn} (its last
     * {@code RaidTurnPacket}, base64) written by the host; {@code ended} (the {@code RaidEndedPacket}, base64) set once
     * ({@code HSETNX}) by whoever ends the raid first: its worker, its host giving up on it, or a server that found it
     * dead. That first end is the raid's result for good, readable from any server ({@code RaidService.result}).
     */
    public static String raidResult(UUID raidId) {
        return PREFIX + "raid:" + raidId + ":result";
    }

    public static String playerBattle(UUID playerId) {
        return PREFIX + "player:" + playerId + ":battle";
    }
}
