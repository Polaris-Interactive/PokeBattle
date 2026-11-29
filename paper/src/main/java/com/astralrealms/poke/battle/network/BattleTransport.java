package com.astralrealms.poke.battle.network;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeoutException;

import org.jetbrains.annotations.Nullable;

import com.astralrealms.core.messaging.MessagingService;
import com.astralrealms.core.packet.Packet;
import com.astralrealms.poke.battle.network.packet.BattleAttachPacket;
import com.astralrealms.poke.battle.network.packet.BattleChoicePacket;
import com.astralrealms.poke.battle.network.packet.BattleEndPacket;
import com.astralrealms.poke.battle.network.packet.BattleRecoverPacket;
import com.astralrealms.poke.battle.network.packet.BattleStartPacket;
import com.astralrealms.poke.battle.network.packet.BattleStartReplyPacket;
import com.astralrealms.poke.battle.network.packet.RaidEndPacket;
import com.astralrealms.poke.battle.network.packet.RaidStartPacket;

/**
 * This server's side of the battle protocol: starts go to the shared start queue (the first worker with room takes
 * it), everything after to the worker that took the battle.
 */
public class BattleTransport {

    private final MessagingService messaging;

    public BattleTransport(MessagingService messaging) {
        this.messaging = messaging;
    }

    /**
     * Publishes a start, again with the same battle id while no worker answers (a worker that already took it drops
     * the copy).
     *
     * @return the worker's reply, or null when none answered in time
     */
    public CompletableFuture<@Nullable BattleStartReplyPacket> start(BattleStartPacket packet, Duration timeout,
                                                                     int attempts) {
        return this.ask(packet, timeout, attempts);
    }

    /**
     * Asks the start queue for a worker to take over a battle whose worker died; answered like a start (refused with
     * reason {@code ended}, {@code missing} or {@code alive} when there is nothing to recover).
     *
     * @return the worker's reply, or null when none answered in time
     */
    public CompletableFuture<@Nullable BattleStartReplyPacket> recover(UUID battleId, String shardId, Duration timeout,
                                                                       int attempts) {
        return this.ask(new BattleRecoverPacket(battleId, shardId), timeout, attempts);
    }

    /**
     * Publishes a raid start, again with the same raid id while no worker answers.
     *
     * @return the worker's reply (its battle id is the raid id), or null when none answered in time
     */
    public CompletableFuture<@Nullable BattleStartReplyPacket> startRaid(RaidStartPacket packet, Duration timeout,
                                                                         int attempts) {
        return this.ask(packet, timeout, attempts);
    }

    /**
     * Stops a raid with no winner; its end comes back as a {@code RaidEndedPacket}.
     */
    public CompletableFuture<Void> endRaid(String workerId, UUID raidId, String reason) {
        return this.messaging.send(PokeBattleExchanges.worker(workerId), new RaidEndPacket(raidId, reason));
    }

    /**
     * Asks the other servers to stop a battle with no winner, wherever it is shown: a raid's host stopping a player's
     * battle on another shard when the raid's worker does not answer. Goes to the shared
     * {@link PokeBattleExchanges#SHARD_CONTROL} exchange (never a per-server one: a server that is down has none, and a
     * publish to a missing exchange closes this server's channel), as the same {@link BattleEndPacket} a worker gets;
     * a server acts only on {@code aborted}, and only for a battle it shows.
     */
    public CompletableFuture<Void> abortElsewhere(UUID battleId, String reason) {
        return this.messaging.send(PokeBattleExchanges.SHARD_CONTROL, new BattleEndPacket(battleId, "aborted", reason));
    }

    private CompletableFuture<@Nullable BattleStartReplyPacket> ask(Packet packet, Duration timeout, int attempts) {
        return this.messaging.sendWithReply(PokeBattleExchanges.START, packet, timeout)
                .<BattleStartReplyPacket>thenApply(reply -> {
                    if (reply instanceof BattleStartReplyPacket startReply)
                        return startReply;
                    throw new IllegalStateException("Unexpected start reply " + reply.getClass().getSimpleName());
                })
                .exceptionallyCompose(throwable -> {
                    Throwable cause = throwable instanceof CompletionException ? throwable.getCause() : throwable;
                    if (!(cause instanceof TimeoutException))
                        return CompletableFuture.failedFuture(cause);
                    if (attempts <= 1)
                        return CompletableFuture.completedFuture(null);
                    return this.ask(packet, timeout, attempts - 1);
                });
    }

    public CompletableFuture<Void> choose(String workerId, UUID battleId, String side, int rqid, String choice) {
        return this.messaging.send(PokeBattleExchanges.worker(workerId),
                new BattleChoicePacket(battleId, side, rqid, choice));
    }

    /**
     * Tells the worker this server now shows the battle: it resends it from sequence 0.
     */
    public CompletableFuture<Void> attach(String workerId, UUID battleId, String shardId) {
        return this.messaging.send(PokeBattleExchanges.worker(workerId), new BattleAttachPacket(battleId, shardId));
    }

    /**
     * @param result {@code p1}, {@code p2}... for that side's win, {@code tie}, or {@code aborted}
     */
    public CompletableFuture<Void> end(String workerId, UUID battleId, String result, String reason) {
        return this.messaging.send(PokeBattleExchanges.worker(workerId), new BattleEndPacket(battleId, result, reason));
    }
}
