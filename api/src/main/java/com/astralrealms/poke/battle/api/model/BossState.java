package com.astralrealms.poke.battle.api.model;

/**
 * How a boss ({@link BossSpec}) left a battle: what the next battle against it starts from
 * ({@link BossSpec#resume(BossState)}).
 *
 * @param bars       total HP bars
 * @param barsLeft   bars left including the active one, 0 when knocked out
 * @param hpLeft     HP of the active bar, 0 when knocked out
 * @param maxHp      HP of a full bar (the creature's maximum HP in the battle)
 * @param knockedOut its last bar fell: the player of the battle knocked it out
 */
public record BossState(int bars, int barsLeft, int hpLeft, int maxHp, boolean knockedOut) {

    /**
     * Its HP left over all bars, as a fraction of all of them (0 to 1): for a health bar shown outside battles.
     */
    public double fraction() {
        if (this.knockedOut || this.bars <= 0 || this.maxHp <= 0)
            return 0;
        double total = (double) this.bars * this.maxHp;
        double left = (double) Math.max(0, this.barsLeft - 1) * this.maxHp + Math.min(this.hpLeft, this.maxHp);
        return Math.max(0, Math.min(1, left / total));
    }
}
