package com.astralrealms.poke.battle.api.model;

import org.jetbrains.annotations.Nullable;

/**
 * What a battle allows the player besides moves and switches, how much experience a win is worth, and what leaving it
 * does. The format must allow the same choices (the worker refuses what its format does not allow).
 *
 * @param bag                  items from the bag
 * @param capture              throwing balls (only ever at a wild creature)
 * @param flee                 running away
 * @param experienceMultiplier on top of the server's own multiplier, 1.0 for none
 * @param mega                 Mega Evolution, once per battle as the games allow it: the player needs the Mega Ring
 *                             ({@code mega.yml} {@code ring-item}) and a creature holding its Mega Stone; an AI opponent may too
 *                             (a creature content gave a Mega Stone). The format must allow it (worker
 *                             {@code formats.json}, {@code polaris.mega})
 * @param disconnect           what the player's disconnection does; null reads as {@link DisconnectPolicy#HOLD}
 */
public record BattleRules(boolean bag, boolean capture, boolean flee, double experienceMultiplier, boolean mega,
                          DisconnectPolicy disconnect) {

    public static final BattleRules WILD = new BattleRules(true, true, true, 1.0);
    public static final BattleRules TRAINER = new BattleRules(true, false, false, 1.5);
    public static final BattleRules GYM = new BattleRules(true, false, false, 1.5);

    public BattleRules {
        if (!(experienceMultiplier >= 0) || Double.isInfinite(experienceMultiplier))
            throw new IllegalArgumentException("Invalid experience multiplier " + experienceMultiplier);
        if (disconnect == null)
            disconnect = DisconnectPolicy.HOLD;
    }

    /**
     * Without Mega Evolution, a disconnection holding the battle (the rules as they were before them).
     */
    public BattleRules(boolean bag, boolean capture, boolean flee, double experienceMultiplier) {
        this(bag, capture, flee, experienceMultiplier, false, DisconnectPolicy.HOLD);
    }

    /**
     * The same rules, with or without Mega Evolution.
     */
    public BattleRules withMega(boolean mega) {
        return new BattleRules(this.bag, this.capture, this.flee, this.experienceMultiplier, mega, this.disconnect);
    }

    /**
     * The same rules with another disconnection policy; null for {@link DisconnectPolicy#HOLD}.
     */
    public BattleRules withDisconnect(@Nullable DisconnectPolicy disconnect) {
        return new BattleRules(this.bag, this.capture, this.flee, this.experienceMultiplier, this.mega, disconnect);
    }
}
