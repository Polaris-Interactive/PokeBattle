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

    /**
     * A raid ended, on its host: raid_id, outcome (victory, defeat_lives, defeat_turns, aborted), turns, players_count.
     */
    public static final AnalyticsEventDef RAID_BATTLE_ENDED = AnalyticsEventDef.of(OWNER, "raid_battle_ended", 1,
            "A raid ended: raid_id, outcome, turns, players_count");

    /**
     * A raid boss raised a shield, on the raid's host: raid_id, shield_index (1 for the first), turn.
     */
    public static final AnalyticsEventDef RAID_SHIELD_TRIGGERED = AnalyticsEventDef.of(OWNER, "raid_shield_triggered",
            1, "A raid boss raised a shield: raid_id, shield_index, turn");

    public static AnalyticsEventDef[] all() {
        return new AnalyticsEventDef[]{BATTLE_MEGA_USED, BATTLE_BOSS_BAR_BROKEN, RAID_BATTLE_ENDED,
                RAID_SHIELD_TRIGGERED};
    }
}
