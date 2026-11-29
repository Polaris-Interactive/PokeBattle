package com.astralrealms.poke.battle;

import com.astralrealms.poke.core.api.analytics.AnalyticsEventDef;

import lombok.experimental.UtilityClass;

/**
 * The analytics events PokeBattle sends, through PokeCore's {@code PokeAnalytics} (README, "Analytics").
 */
@UtilityClass
public class PokeBattleAnalytics {

    private static final String OWNER = "PokeBattle";

    /**
     * A creature Mega Evolved in a battle: battle_id, format, mega_side (player, opponent), species, mega_forme (the
     * engine's forme id), stone (its engine id), turn.
     */
    public static final AnalyticsEventDef BATTLE_MEGA_USED = AnalyticsEventDef.of(OWNER, "battle_mega_used", 1,
            "A creature Mega Evolved in a battle: battle_id, format, mega_side, species, mega_forme, stone, turn");

    /**
     * A boss lost an HP bar that was not its last (its HP was refilled): battle_id, format, bar_index (the bar that fell,
     * 1 for the first), bars_total, bars_left (the refilled one included), turn.
     */
    public static final AnalyticsEventDef BATTLE_BOSS_BAR_BROKEN = AnalyticsEventDef.of(OWNER, "battle_boss_bar_broken",
            1, "A boss lost an HP bar that was not its last: battle_id, format, bar_index, bars_total, bars_left, turn");

    public static AnalyticsEventDef[] all() {
        return new AnalyticsEventDef[]{BATTLE_MEGA_USED, BATTLE_BOSS_BAR_BROKEN};
    }
}
