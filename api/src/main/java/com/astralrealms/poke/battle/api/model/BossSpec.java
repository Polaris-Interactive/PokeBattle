package com.astralrealms.poke.battle.api.model;

/**
 * Makes the wild creature of a {@link BattleRequest} a boss ({@link BattleRequest#withBoss}): several HP bars, each worth
 * its maximum HP. When the active bar falls to 0 and bars remain, its HP is refilled and one bar is taken off: it does
 * not faint, nobody switches, no experience is given for it. The last bar faints as usual (the win's experience is the
 * creature's, once).
 * <p>
 * A boss fought by several players one after the other keeps its damage: start each battle from the state the previous
 * one ended in ({@link #resume(BossState)}). Running only one battle per boss at a time is the caller's job.
 * <p>
 * Build it with {@link #of(int)} and the {@code with...} methods: components may be added later (raid shields, turn
 * limits) with the same defaults, and a caller that never uses the canonical constructor keeps compiling.
 *
 * @param bars             total HP bars, at least 1
 * @param barsLeft         bars left at the start, including the active one (1 to {@code bars})
 * @param hpLeft           HP of the active bar at the start, {@link #FULL} for a full bar; capped at the creature's
 *                         maximum HP
 * @param ivs              the creature's Attack, Defense, Sp. Atk, Sp. Def and Speed IVs for the battle (0 to 31,
 *                         Barons: 31), {@link #KEEP_IVS} for its own. Its HP IV is always its own: each bar is the
 *                         creature's own maximum HP at its level (Barons doc: "ses autres statistiques")
 * @param captureForbidden no ball can be thrown at it (whatever the battle rules say)
 */
public record BossSpec(int bars, int barsLeft, int hpLeft, int ivs, boolean captureForbidden) {

    /** {@link #hpLeft()}: the active bar is full. */
    public static final int FULL = 0;
    /** {@link #ivs()}: the creature keeps its own IVs. */
    public static final int KEEP_IVS = -1;
    public static final int MAX_IV = 31;

    public BossSpec {
        if (bars < 1)
            throw new IllegalArgumentException("A boss needs at least one bar, got " + bars);
        if (barsLeft < 1 || barsLeft > bars)
            throw new IllegalArgumentException("A boss has 1 to " + bars + " bars left, got " + barsLeft);
        if (hpLeft < 0)
            throw new IllegalArgumentException("Invalid boss HP " + hpLeft);
        if (ivs < KEEP_IVS || ivs > MAX_IV)
            throw new IllegalArgumentException("Invalid boss IVs " + ivs);
    }

    /**
     * A fresh boss: every bar full, its own IVs, never caught.
     */
    public static BossSpec of(int bars) {
        return new BossSpec(bars, bars, FULL, KEEP_IVS, true);
    }

    /**
     * The same boss starting with {@code barsLeft} bars, the active one at {@code hpLeft} HP ({@link #FULL} for full).
     */
    public BossSpec withState(int barsLeft, int hpLeft) {
        return new BossSpec(this.bars, barsLeft, hpLeft, this.ivs, this.captureForbidden);
    }

    /**
     * The same boss starting where an earlier battle left it; a fresh one if that battle knocked it out (a new boss).
     */
    public BossSpec resume(BossState state) {
        if (state.knockedOut() || state.barsLeft() < 1)
            return this.withState(this.bars, FULL);
        return this.withState(Math.min(this.bars, state.barsLeft()), state.hpLeft());
    }

    /**
     * The same boss with every IV but HP at {@code ivs} (0 to 31), or {@link #KEEP_IVS}.
     */
    public BossSpec withIvs(int ivs) {
        return new BossSpec(this.bars, this.barsLeft, this.hpLeft, ivs, this.captureForbidden);
    }

    /**
     * The same boss, catchable or not.
     */
    public BossSpec withCaptureForbidden(boolean captureForbidden) {
        return new BossSpec(this.bars, this.barsLeft, this.hpLeft, this.ivs, captureForbidden);
    }
}
