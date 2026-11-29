package com.astralrealms.poke.battle.api.model;

/**
 * What a player's disconnection does to a battle they are in ({@link BattleRules#disconnect()}). Either way, a battle
 * whose server restarts is replayed and resumes when the player comes back (recovery never forfeits), and a player who
 * moves to another server takes the battle along.
 */
public enum DisconnectPolicy {

    /**
     * The battle waits for the player ({@code battle.disconnect-grace}), then stops with no winner and no rewards (the
     * creatures keep the condition it left them in). The default.
     */
    HOLD,

    /**
     * Leaving the battle loses it: once {@code battle.forfeit-grace} has passed without the player back on this server
     * (or the battle taken over by another), the opponent wins and the loss is settled as any other (Battle Tower GDD:
     * "Déconnexion en combat : le combat compte comme perdu, sauf redémarrage du serveur").
     */
    FORFEIT
}
