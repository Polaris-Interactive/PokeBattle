package com.astralrealms.poke.battle.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import com.astralrealms.core.placeholder.container.PlaceholderContainer;
import com.astralrealms.poke.battle.configuration.PokeBattleMessages;
import com.astralrealms.poke.battle.model.Battle;
import com.astralrealms.poke.battle.model.BattleTracker;
import com.astralrealms.poke.battle.model.Names;

import net.kyori.adventure.text.Component;

/**
 * The field as the player sees it: their creatures (exact HP) and the opponent's (HP as a percentage), by slot: one
 * each in singles, two in doubles. Taken from a battle under its monitor, read on the player's thread.
 *
 * @param turn   0 before the first turn
 * @param allies the player's creatures by slot ({@code p1a} first), never empty
 * @param foes   the opponent's by slot, never empty
 */
public record FieldView(UUID battleId, int turn, List<ChoiceView.Creature> allies, List<ChoiceView.Creature> foes) {

    private static final ChoiceView.Creature NOBODY = new ChoiceView.Creature("", 0, 0, 0, "", "", "");

    public FieldView {
        allies = allies.isEmpty() ? List.of(NOBODY) : List.copyOf(allies);
        foes = foes.isEmpty() ? List.of(NOBODY) : List.copyOf(foes);
    }

    /**
     * A singles field.
     */
    public FieldView(UUID battleId, int turn, ChoiceView.Creature ally, ChoiceView.Creature foe) {
        this(battleId, turn, List.of(ally), List.of(foe));
    }

    /**
     * Must run under the battle's monitor.
     */
    public static FieldView of(Battle battle) {
        int slots = Math.max(1, battle.tracker().slots());
        List<ChoiceView.Creature> allies = new ArrayList<>();
        List<ChoiceView.Creature> foes = new ArrayList<>();
        for (int slot = 0; slot < slots; slot++) {
            ChoiceView.Creature ally = NOBODY;
            String allyLabel = battle.tracker().active(Battle.PLAYER_SIDE, slot);
            Battle.Ally member = allyLabel == null ? null : battle.ally(allyLabel).orElse(null);
            if (member != null)
                ally = ChoiceView.creature(Names.ally(member), member.pokemon().species(),
                        member.pokemon().level(), battle.tracker().condition(Battle.PLAYER_SIDE, allyLabel), true);
            allies.add(ally);

            ChoiceView.Creature foe = NOBODY;
            String foeLabel = battle.tracker().active(Battle.FOE_SIDE, slot);
            Battle.Foe opponent = foeLabel == null ? null : battle.foe(foeLabel).orElse(null);
            if (opponent != null)
                foe = ChoiceView.creature(Names.foe(opponent), opponent.species(),
                        opponent.level(), battle.tracker().condition(Battle.FOE_SIDE, foeLabel), false,
                        slot == 0 ? battle.tracker().boss(Battle.FOE_SIDE) : null,
                        slot == 0 ? battle.tracker().raid() : null);
            foes.add(foe);
        }
        return new FieldView(battle.id(), battle.tracker().turn(), allies, foes);
    }

    public static FieldView of(ChoiceView view) {
        ChoiceView.Doubles doubles = view.doubles();
        if (doubles != null)
            return new FieldView(view.battleId(), view.turn(), doubles.allies(), doubles.foes());
        return new FieldView(view.battleId(), view.turn(), view.ally(), view.foe());
    }

    /**
     * The player's creature on the field (the first slot's in doubles).
     */
    public ChoiceView.Creature ally() {
        return this.allies.getFirst();
    }

    /**
     * The opponent's creature on the field (the first slot's in doubles).
     */
    public ChoiceView.Creature foe() {
        return this.foes.getFirst();
    }

    /**
     * The player's creature at a slot, nobody past the last one.
     */
    public ChoiceView.Creature ally(int slot) {
        return slot >= 0 && slot < this.allies.size() ? this.allies.get(slot) : NOBODY;
    }

    /**
     * The opponent's creature at a slot, nobody past the last one.
     */
    public ChoiceView.Creature foe(int slot) {
        return slot >= 0 && slot < this.foes.size() ? this.foes.get(slot) : NOBODY;
    }

    /**
     * Whether each side has more than one creature on the field.
     */
    public boolean doubles() {
        return Math.max(this.allies.size(), this.foes.size()) > 1;
    }

    /**
     * A boss's HP bars as the UI shows them after its name ({@code boss-bars}: "bar x/N"), empty for an ordinary
     * creature.
     */
    public static Component bossBars(ChoiceView.Creature creature) {
        Component raid = raidStatus(creature);
        BattleTracker.BossBars bars = creature.boss();
        if (bars == null)
            return raid;
        return PokeBattleMessages.BOSS_BARS.component(new PlaceholderContainer()
                        .registerDirect("left", bars.left())
                        .registerDirect("bars", bars.total())
                        .registerDirect("bar", bars.current()))
                .append(raid);
    }

    /**
     * A raid boss's line after its name ({@code raid-status}: shield marker, turn x/limit, the player's lives), empty
     * outside raids. Its HP bar is the creature's own: the raid's HP, as a percentage.
     */
    public static Component raidStatus(ChoiceView.Creature creature) {
        BattleTracker.RaidStatus raid = creature.raid();
        if (raid == null)
            return Component.empty();
        return PokeBattleMessages.RAID_STATUS.component(new PlaceholderContainer()
                .registerDirect("turn", raid.turn())
                .registerDirect("limit", raid.turnLimit())
                .registerDirect("lives", raid.lives())
                .registerDirect("max-lives", raid.maxLives())
                .registerDirect("shield", raid.shield() ? PokeBattleMessages.RAID_SHIELD.component() : Component.empty()));
    }

    /**
     * Whether a creature is on the field yet.
     */
    public static boolean present(ChoiceView.Creature creature) {
        return !creature.name().isEmpty();
    }
}
