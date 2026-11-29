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

    public static AnalyticsEventDef[] all() {
        return new AnalyticsEventDef[]{BATTLE_MEGA_USED};
    }
}
