package com.astralrealms.poke.battle.api.raid;

import java.util.UUID;

/**
 * One player's raid ({@link RaidResult#players()}).
 *
 * @param battleId       their own battle in the raid (each player fights a mirror of the boss)
 * @param damage         damage they dealt to the boss
 * @param damageFraction {@code damage} as a fraction of the boss's maximum HP (Raids GDD: +1 ball from 0.25)
 * @param present        still in the raid at its end; false when their server withdrew them (an admin abort...). A
 *                       disconnected player is still present: they only lost their turns
 */
public record RaidPlayerResult(UUID playerId, UUID battleId, int damage, double damageFraction, int livesLost,
                               int livesLeft, boolean present) {
}
