package com.astralrealms.poke.battle.raid;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import com.astralrealms.poke.battle.api.raid.RaidStatus;
import com.astralrealms.poke.battle.network.PokeBattleExchanges;
import com.astralrealms.poke.battle.network.ShardControlListener;
import com.astralrealms.poke.battle.network.packet.BattleEndPacket;
import com.astralrealms.poke.battle.network.packet.RaidEndPacket;
import com.astralrealms.poke.battle.network.packet.RaidEndedPacket;
import com.astralrealms.poke.battle.network.packet.RaidPlayerResult;
import com.astralrealms.poke.battle.network.packet.RaidPlayerTurn;
import com.astralrealms.poke.battle.network.packet.RaidTurnPacket;
import com.astralrealms.poke.battle.service.BattleRecords;
import com.astralrealms.poke.battle.service.BattleServiceImpl;
import com.astralrealms.poke.battle.service.BattleRecords.RaidLookup;
import com.astralrealms.poke.battle.service.BattleRecords.State;
import com.astralrealms.poke.battle.service.BattleRecords.Status;

/**
 * The raid result contract (RaidService.result on any server, a dead raid always ends up ABORTED) and the cross-shard
 * abort routing, on fakes: the Redis scripts themselves need a Redis and are not run here.
 */
class RaidRecordsTest {

    /** Encodes and decodes packets only (no Redis behind it). */
    private final BattleRecords codec = new BattleRecords(null);

    private final UUID raidId = UUID.randomUUID();
    private final UUID first = UUID.randomUUID();
    private final UUID second = UUID.randomUUID();
    private final UUID firstBattle = UUID.randomUUID();
    private final UUID secondBattle = UUID.randomUUID();

    private Map<UUID, UUID> players() {
        Map<UUID, UUID> players = new LinkedHashMap<>();
        players.put(this.first, this.firstBattle);
        players.put(this.second, this.secondBattle);
        return players;
    }

    private RaidLookup lookup(boolean recorded, String ended, String workerEnded, boolean leased, Status worker,
                              String turn) {
        return new RaidLookup(recorded, ended, workerEnded, leased, worker, RaidRecords.players(this.players()), 3,
                turn);
    }

    private RaidEndedPacket victory() {
        return new RaidEndedPacket(this.raidId, RaidEndedPacket.VICTORY, "victory", 9, 0, 1000,
                List.of(new RaidPlayerResult(this.first, this.firstBattle, 700, 1, 2, true),
                        new RaidPlayerResult(this.second, this.secondBattle, 300, 0, 3, true)));
    }

    private RaidTurnPacket turn() {
        return new RaidTurnPacket(this.raidId, 6, 30, 400, 1000, 0, false,
                List.of(new RaidPlayerTurn(this.first, 2, 450, "act"), new RaidPlayerTurn(this.second, 3, 150, "left")));
    }

    @Test
    void aRaidStandsByItsStoredEndItsWorkerAndItsHostsLease() {
        String end = this.codec.encode(this.victory());
        assertThat(RaidRecords.verdict(this.lookup(true, end, "", true, Status.ALIVE, ""))).isEqualTo(RaidRecords.Verdict.ENDED);
        // The worker's own record still has an end the durable one missed
        assertThat(RaidRecords.verdict(this.lookup(true, "", end, false, Status.ENDED, ""))).isEqualTo(RaidRecords.Verdict.ENDED);
        // Its worker beats: running, even with the host gone (the worker aborts it itself)
        assertThat(RaidRecords.verdict(this.lookup(true, "", "", false, Status.ALIVE, ""))).isEqualTo(RaidRecords.Verdict.RUNNING);
        // Its worker died: still running while the host holds its lease (a recovery, or the host settles it)
        assertThat(RaidRecords.verdict(this.lookup(true, "", "", true, Status.DEAD, ""))).isEqualTo(RaidRecords.Verdict.RUNNING);
        // Worker dead and host lease gone, or the worker's record gone: dead
        assertThat(RaidRecords.verdict(this.lookup(true, "", "", false, Status.DEAD, ""))).isEqualTo(RaidRecords.Verdict.DEAD);
        assertThat(RaidRecords.verdict(this.lookup(false, "", "", false, Status.DEAD, ""))).isEqualTo(RaidRecords.Verdict.DEAD);
        assertThat(RaidRecords.verdict(this.lookup(true, "", "", true, Status.MISSING, ""))).isEqualTo(RaidRecords.Verdict.DEAD);
        // Nothing at all: never started, or forgotten
        assertThat(RaidRecords.verdict(this.lookup(false, "", "", false, Status.MISSING, ""))).isEqualTo(RaidRecords.Verdict.UNKNOWN);
    }

    /** A store that keeps the first end, like the STORE_RAID_END script. */
    private static final class FirstWins {
        final AtomicReference<RaidEndedPacket> stored = new AtomicReference<>();
        final List<RaidEndedPacket> asked = new ArrayList<>();

        CompletableFuture<RaidEndedPacket> store(RaidEndedPacket end) {
            this.asked.add(end);
            this.stored.compareAndSet(null, end);
            return CompletableFuture.completedFuture(this.stored.get());
        }
    }

    @Test
    void aDeadRaidIsStoredAsAbortedFromItsRecordAndThenReadsAsEnded() {
        FirstWins store = new FirstWins();
        RaidLookup dead = this.lookup(true, "", "", false, Status.DEAD, this.codec.encode(this.turn()));

        RaidServiceImpl.Resolved resolved = RaidServiceImpl.resolve(this.raidId, dead, this.codec, store::store).join();

        assertThat(resolved.status()).isEqualTo(RaidStatus.ENDED);
        RaidEndedPacket end = resolved.end();
        assertThat(end.outcome()).isEqualTo(RaidEndedPacket.ABORTED);
        assertThat(end.reason()).isEqualTo(RaidRecords.DEAD_REASON);
        assertThat(end.turns()).isEqualTo(6);
        assertThat(end.bossHp()).isEqualTo(400);
        assertThat(end.players()).containsExactly(
                new RaidPlayerResult(this.first, this.firstBattle, 450, 1, 2, true),
                new RaidPlayerResult(this.second, this.secondBattle, 150, 0, 3, false));

        // Asked again (any server): the stored end comes back, nothing new is stored
        RaidLookup ended = this.lookup(true, this.codec.encode(end), "", false, Status.DEAD, "");
        RaidServiceImpl.Resolved again = RaidServiceImpl.resolve(this.raidId, ended, this.codec, store::store).join();
        assertThat(again.status()).isEqualTo(RaidStatus.ENDED);
        assertThat(again.end().outcome()).isEqualTo(RaidEndedPacket.ABORTED);
        assertThat(store.asked).hasSize(1);
    }

    @Test
    void theFirstEndStoredWinsOverALaterDeadVerdict() {
        FirstWins store = new FirstWins();
        store.store(this.victory());

        RaidServiceImpl.Resolved resolved = RaidServiceImpl.resolve(this.raidId,
                this.lookup(true, "", "", false, Status.DEAD, ""), this.codec, store::store).join();

        assertThat(resolved.end().outcome()).isEqualTo(RaidEndedPacket.VICTORY);
    }

    @Test
    void anEndOnlyTheWorkersRecordHasIsCopiedIntoTheDurableOne() {
        FirstWins store = new FirstWins();
        RaidServiceImpl.Resolved resolved = RaidServiceImpl.resolve(this.raidId,
                this.lookup(true, "", this.codec.encode(this.victory()), false, Status.ENDED, ""), this.codec,
                store::store).join();

        assertThat(resolved.status()).isEqualTo(RaidStatus.ENDED);
        assertThat(store.stored.get().outcome()).isEqualTo(RaidEndedPacket.VICTORY);
    }

    @Test
    void runningAndUnknownRaidsHaveNoResultAndStoreNothing() {
        FirstWins store = new FirstWins();
        assertThat(RaidServiceImpl.resolve(this.raidId, this.lookup(true, "", "", true, Status.ALIVE, ""), this.codec,
                store::store).join()).isEqualTo(new RaidServiceImpl.Resolved(RaidStatus.RUNNING, null));
        assertThat(RaidServiceImpl.resolve(this.raidId, this.lookup(false, "", "", false, Status.MISSING, ""),
                this.codec, store::store).join()).isEqualTo(new RaidServiceImpl.Resolved(RaidStatus.UNKNOWN, null));
        assertThat(store.asked).isEmpty();
    }

    @Test
    void anAbortBeforeTheFirstTurnCostsNoLife() {
        RaidEndedPacket end = RaidRecords.aborted(this.raidId, "host stopping", this.players(), 3, null);
        assertThat(end.turns()).isZero();
        assertThat(end.players()).containsExactly(
                new RaidPlayerResult(this.first, this.firstBattle, 0, 0, 3, true),
                new RaidPlayerResult(this.second, this.secondBattle, 0, 0, 3, true));
    }

    @Test
    void playersRoundTripInOrderAndSkipBadEntries() {
        Map<UUID, UUID> players = this.players();
        assertThat(RaidRecords.players(RaidRecords.players(players))).containsExactlyEntriesOf(players);
        assertThat(RaidRecords.players("")).isEmpty();
        assertThat(RaidRecords.players("nope," + this.first + ":" + this.firstBattle))
                .containsExactlyEntriesOf(Map.of(this.first, this.firstBattle));
    }

    @Test
    void storedPacketsReadBack() {
        assertThat(this.codec.decodeRaidEnd(this.codec.encode(this.victory())).players()).hasSize(2);
        assertThat(this.codec.decodeRaidTurn(this.codec.encode(this.turn())).turn()).isEqualTo(6);
        // Not the packet asked for
        assertThat(this.codec.decodeRaidEnd(this.codec.encode(this.turn()))).isNull();
    }

    @Test
    void anAbortReachesEveryServerShowingOneOfTheRaidsBattles() {
        UUID here = UUID.randomUUID();
        UUID onB = UUID.randomUUID();
        UUID alsoOnB = UUID.randomUUID();
        UUID onC = UUID.randomUUID();
        UUID onCrashed = UUID.randomUUID();
        UUID ended = UUID.randomUUID();
        UUID unknown = UUID.randomUUID();
        Map<UUID, State> states = Map.of(
                here, new State(Status.DEAD, "w1", "host"),
                onB, new State(Status.DEAD, "w1", "shard-b"),
                alsoOnB, new State(Status.ALIVE, "w2", "shard-b"),
                onC, new State(Status.DEAD, "w1", "shard-c"),
                onCrashed, new State(Status.DEAD, "w1", "shard-crashed"),
                ended, new State(Status.ENDED, "w1", "shard-c"));

        RaidRecords.Routes routes = RaidRecords.route(List.of(here, onB, alsoOnB, onC, onCrashed, ended, unknown),
                states, "host");

        assertThat(routes.local()).containsExactly(here, ended, unknown);
        // Every other server's battle goes to the shared control exchange, a crashed server's too: no per-server
        // exchange is ever published to, so a server the registry still lists after its crash costs nothing
        assertThat(routes.remote()).containsExactly(onB, alsoOnB, onC, onCrashed);
    }

    @Test
    void aControlPacketOnlyEverAbortsABattle() {
        UUID battleId = UUID.randomUUID();
        BattleEndPacket abort = new BattleEndPacket(battleId, "aborted", "raid aborted");
        assertThat(ShardControlListener.abortOf(abort)).isSameAs(abort);
        assertThat(ShardControlListener.abortOf(new BattleEndPacket(battleId, "p2", "x"))).isNull();
        assertThat(ShardControlListener.abortOf(new BattleEndPacket(null, "aborted", "x"))).isNull();
        assertThat(ShardControlListener.abortOf(new RaidEndPacket(battleId, "x"))).isNull();
    }

    @Test
    void theControlExchangeIsSharedNeverAServersOwn() {
        assertThat(PokeBattleExchanges.SHARD_CONTROL).isEqualTo("pokebattle.shard-control");
        assertThat(PokeBattleExchanges.SHARD_CONTROL).doesNotStartWith(PokeBattleExchanges.shard(""));
    }

    @Test
    void aStoppingHostWaitsOnceForAllItsRaidsNotOncePerRaid() {
        // Stores that never complete (Redis down): the wait is one budget for all of them, not one per raid
        List<CompletableFuture<Void>> stuck = List.of(new CompletableFuture<>(), new CompletableFuture<>(),
                new CompletableFuture<>(), new CompletableFuture<>(), new CompletableFuture<>());
        AtomicReference<Boolean> late = new AtomicReference<>(false);
        long started = System.nanoTime();

        boolean stored = RaidServiceImpl.awaitAll(stuck, 200, () -> late.set(true));

        long tookMs = (System.nanoTime() - started) / 1_000_000;
        assertThat(stored).isFalse();
        assertThat(late.get()).isTrue();
        assertThat(tookMs).isLessThan(2 * 200);
    }

    @Test
    void aStoppingHostDoesNotWaitWhenEveryAbortIsStored() {
        AtomicReference<Boolean> late = new AtomicReference<>(false);
        assertThat(RaidServiceImpl.awaitAll(List.of(CompletableFuture.completedFuture(null),
                CompletableFuture.completedFuture(null)), 200, () -> late.set(true))).isTrue();
        assertThat(late.get()).isFalse();
        assertThat(RaidServiceImpl.awaitAll(List.of(CompletableFuture.failedFuture(new IllegalStateException("x"))),
                200, () -> late.set(true))).isFalse();
        assertThat(late.get()).isTrue();
    }

    @Test
    void anotherServerOnlyEverAbortsABattleHere() {
        UUID battleId = UUID.randomUUID();
        assertThat(BattleServiceImpl.abortFromShard(new BattleEndPacket(battleId, "aborted", "x")))
                .isTrue();
        assertThat(BattleServiceImpl.abortFromShard(new BattleEndPacket(battleId, "p2", "x")))
                .isFalse();
        assertThat(BattleServiceImpl.abortFromShard(new BattleEndPacket(battleId, "p1", "x")))
                .isFalse();
    }

    @Test
    void theHostAbortsARaidWhoseWorkerStayedGoneForItsGrace() {
        Duration grace = Duration.ofSeconds(60);
        assertThat(RaidServiceImpl.deadTooLong(0, 1_000_000, grace)).isFalse();
        assertThat(RaidServiceImpl.deadTooLong(1_000, 60_999, grace)).isFalse();
        assertThat(RaidServiceImpl.deadTooLong(1_000, 61_000, grace)).isTrue();
    }
}
