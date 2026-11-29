package com.astralrealms.poke.battle.api.raid;

import java.util.UUID;

import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

/**
 * One player of a {@link RaidRequest}: they bring their party, {@code lead} on the field first; the others stay on the
 * bench (they can switch). A raid neither reads nor writes their creatures' condition: everyone enters at full health
 * and leaves as they were.
 *
 * @param lead the party creature they fight with first, null for the party's first
 */
public record RaidPlayer(Player player, @Nullable UUID lead) {

    public RaidPlayer {
        if (player == null)
            throw new IllegalArgumentException("A raid player needs a player");
    }

    public static RaidPlayer of(Player player) {
        return new RaidPlayer(player, null);
    }
}
