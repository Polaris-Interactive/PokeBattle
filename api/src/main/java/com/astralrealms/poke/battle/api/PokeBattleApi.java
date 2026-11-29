package com.astralrealms.poke.battle.api;

import com.astralrealms.poke.battle.api.raid.RaidService;
import com.astralrealms.poke.battle.api.service.BattleService;

/**
 * Everything PokeBattle offers to other plugins.
 */
public interface PokeBattleApi {

    BattleService battles();

    /** Raids: 1 to 4 players against one boss. */
    RaidService raids();
}
