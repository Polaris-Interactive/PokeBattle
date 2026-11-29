package com.astralrealms.poke.battle.raid;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

import org.jetbrains.annotations.Nullable;

import com.astralrealms.poke.battle.network.packet.RaidEndedPacket;
import com.astralrealms.poke.battle.network.packet.RaidPlayerResult;
import com.astralrealms.poke.battle.network.packet.RaidPlayerTurn;
import com.astralrealms.poke.battle.network.packet.RaidTurnPacket;
import com.astralrealms.poke.battle.service.BattleRecords;

import lombok.experimental.UtilityClass;

/**
 * The pure rules behind a raid's durable result (contract: {@code RaidService.result} on any server, a week after its
 * end): how a raid stands from its records, the abort stored for a dead raid, and where an abort must go to stop every
 * player's battle. No I/O: {@link RaidServiceImpl} reads and writes Redis.
 */
@UtilityClass
public class RaidRecords {

    /** The reason stored with a raid some server found dead. */
    public static final String DEAD_REASON = "raid lost";

    /**
     * How a raid stands, from {@link BattleRecords#raidLookup}.
     */
    public enum Verdict {
        /** An end is stored ({@link #storedEnd}). */
        ENDED,
        /** Its worker beats, or it died while the host still holds its lease (a recovery or the host settles it). */
        RUNNING,
        /** Nothing will ever end it: its worker is gone and its host's lease lapsed, or its worker's record is gone. */
        DEAD,
        /** No record at all: never started, or forgotten past the TTL. */
        UNKNOWN,
    }

    /**
     * <ul>
     *     <li>an end in the durable record, else one the worker left in its own record: {@link Verdict#ENDED};</li>
     *     <li>its worker beats: {@link Verdict#RUNNING} (it aborts the raid itself once the host's lease lapses);</li>
     *     <li>its worker is dead: {@link Verdict#RUNNING} while the host holds its lease (a player's server recovers it
     *     on another worker, or the host aborts it), {@link Verdict#DEAD} once the lease is gone (a recovered raid would
     *     abort for its lost host anyway);</li>
     *     <li>no worker record: {@link Verdict#DEAD} when the durable record exists (the worker's expired without an
     *     end), {@link Verdict#UNKNOWN} otherwise.</li>
     * </ul>
     */
    public static Verdict verdict(BattleRecords.RaidLookup lookup) {
        if (!lookup.ended().isEmpty() || !lookup.workerEnded().isEmpty())
            return Verdict.ENDED;
        return switch (lookup.worker()) {
            case ALIVE -> Verdict.RUNNING;
            case DEAD -> lookup.leased() ? Verdict.RUNNING : Verdict.DEAD;
            case ENDED -> Verdict.ENDED;
            case MISSING -> lookup.recorded() ? Verdict.DEAD : Verdict.UNKNOWN;
        };
    }

    /**
     * The stored end to read for an {@link Verdict#ENDED} raid (base64): the durable one first.
     */
    public static @Nullable String storedEnd(BattleRecords.RaidLookup lookup) {
        if (!lookup.ended().isEmpty())
            return lookup.ended();
        return lookup.workerEnded().isEmpty() ? null : lookup.workerEnded();
    }

    /**
     * The raid ended with no winner, as it stood at its last turn: each player's damage and lives from that turn (none
     * lost before the first), present unless that turn reported them gone.
     *
     * @param players each player's own battle, by player, in the raid's order
     * @param lives   lives per player
     * @param last    the last turn seen, null before the first
     */
    public static RaidEndedPacket aborted(UUID raidId, String reason, Map<UUID, UUID> players, int lives,
                                          @Nullable RaidTurnPacket last) {
        List<RaidPlayerResult> results = new ArrayList<>();
        for (Map.Entry<UUID, UUID> player : players.entrySet()) {
            RaidPlayerTurn turn = last == null ? null : last.players()
                    .stream()
                    .filter(candidate -> candidate.playerId().equals(player.getKey()))
                    .findFirst()
                    .orElse(null);
            int left = turn == null ? lives : turn.livesLeft();
            results.add(new RaidPlayerResult(player.getKey(), player.getValue(), turn == null ? 0 : turn.damage(),
                    Math.max(0, lives - left), left, turn == null || !"left".equals(turn.state())));
        }
        return new RaidEndedPacket(raidId, RaidEndedPacket.ABORTED, reason, last == null ? 0 : last.turn(),
                last == null ? 0 : last.bossHp(), last == null ? 0 : last.bossMaxHp(), results);
    }

    /** {@code playerId:battleId,...} in order, as the durable record keeps the players. */
    public static String players(Map<UUID, UUID> players) {
        return String.join(",", players.entrySet()
                .stream()
                .map(entry -> entry.getKey() + ":" + entry.getValue())
                .toList());
    }

    /** {@link #players(Map)} read back, in order; an unreadable entry is skipped. */
    public static Map<UUID, UUID> players(String encoded) {
        Map<UUID, UUID> players = new LinkedHashMap<>();
        if (encoded.isEmpty())
            return players;
        for (String entry : encoded.split(",")) {
            String[] parts = entry.split(":");
            if (parts.length != 2)
                continue;
            try {
                players.put(UUID.fromString(parts[0]), UUID.fromString(parts[1]));
            } catch (IllegalArgumentException ignored) {
                // Skipped
            }
        }
        return players;
    }

    /**
     * Where an abort goes to stop each player's battle.
     *
     * @param local  battles to stop on this server: shown here, or no server known (stopping one not here does nothing)
     * @param remote by server: battles another server that is up shows, stopped there through its shard exchange
     * @param gone   battles a server that is down showed: nothing runs them now (their player gets the end where they
     *               come back), and publishing to a missing exchange would cost this server its channel
     */
    public record Routes(List<UUID> local, Map<String, List<UUID>> remote, List<UUID> gone) {
    }

    /**
     * Routes the abort of a raid's player battles from their records: the server each one reports to. An ended battle
     * goes nowhere else (its server settles it from its record).
     *
     * @param states each battle's record, missing for none
     * @param online whether a server is up
     */
    public static Routes route(Collection<UUID> battleIds, Map<UUID, BattleRecords.State> states, String localShard,
                               Predicate<String> online) {
        List<UUID> local = new ArrayList<>();
        Map<String, List<UUID>> remote = new LinkedHashMap<>();
        List<UUID> gone = new ArrayList<>();
        for (UUID battleId : battleIds) {
            BattleRecords.State state = states.get(battleId);
            String shard = state == null ? null : state.shardId();
            if (shard == null || shard.equals(localShard) || state.status() == BattleRecords.Status.ENDED
                || state.status() == BattleRecords.Status.MISSING)
                local.add(battleId);
            else if (online.test(shard))
                remote.computeIfAbsent(shard, _ -> new ArrayList<>()).add(battleId);
            else
                gone.add(battleId);
        }
        return new Routes(local, remote, gone);
    }
}
