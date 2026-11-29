package com.astralrealms.poke.battle.render;

import java.util.Set;

import org.jetbrains.annotations.Nullable;

import com.astralrealms.core.placeholder.container.PlaceholderContainer;
import com.astralrealms.poke.battle.configuration.PokeBattleMessages;
import com.astralrealms.poke.battle.model.Battle;
import com.astralrealms.poke.battle.model.Names;
import com.astralrealms.poke.battle.protocol.Condition;
import com.astralrealms.poke.battle.protocol.PokemonRef;
import com.astralrealms.poke.battle.protocol.ProtocolLine;

import net.kyori.adventure.text.Component;

/**
 * Turns the player's protocol lines into the French battle log ({@code log-*} messages). Lines it does not know are
 * left out: the log shows what matters, the HUD (later) shows the rest.
 */
public class BattleLogRenderer {

    private static final Set<String> STATUSES = Set.of("brn", "par", "slp", "frz", "psn", "tox");
    /** The {@code [from]} of the worker's {@code -heal} for a revive from the bag. */
    private static final String REVIVE = "polaris-revive";

    private final Battle battle;

    public BattleLogRenderer(Battle battle) {
        this.battle = battle;
    }

    public @Nullable Component render(ProtocolLine line) {
        if (line.has("silent"))
            return null;
        return switch (line.type()) {
            case "switch", "drag" -> this.switchIn(line);
            case "start" -> this.battle.options().trainer() == null
                    ? null
                    : PokeBattleMessages.LOG_TRAINER_CHALLENGE.component(this.placeholders());
            case "turn" -> PokeBattleMessages.LOG_TURN.component(this.placeholders().registerDirect("turn", line.arg(0)));
            case "move" -> PokeBattleMessages.LOG_MOVE.component(this.creature(line.arg(0))
                    .registerDirect("move", Names.text("move", ProtocolLine.toId(line.arg(1)))));
            case "-damage" -> this.damage(line);
            case "-heal" -> {
                if (REVIVE.equals(line.tag("from")))
                    yield PokeBattleMessages.LOG_REVIVE.component(this.creature(line.arg(0)));
                yield line.has("from")
                        ? PokeBattleMessages.LOG_HEAL.component(this.creature(line.arg(0)))
                        : this.hp(line.arg(0), line.arg(1));
            }
            case "faint" -> PokeBattleMessages.LOG_FAINT.component(this.creature(line.arg(0)));
            case "swap" -> PokeBattleMessages.LOG_SWAP.component(this.creature(line.arg(0)));
            case "-supereffective" -> PokeBattleMessages.LOG_SUPER_EFFECTIVE.component();
            case "-resisted" -> PokeBattleMessages.LOG_RESISTED.component();
            case "-immune" -> PokeBattleMessages.LOG_IMMUNE.component(this.creature(line.arg(0)));
            case "-crit" -> PokeBattleMessages.LOG_CRIT.component();
            case "-miss" -> PokeBattleMessages.LOG_MISS.component(this.creature(line.arg(1).isEmpty()
                    ? line.arg(0)
                    : line.arg(1)));
            case "-fail" -> PokeBattleMessages.LOG_FAIL.component();
            case "-status" -> PokeBattleMessages.LOG_STATUS.component(this.creature(line.arg(0))
                    .registerDirect("status", Names.text("status", line.arg(1))));
            case "-curestatus" -> PokeBattleMessages.LOG_CURE_STATUS.component(this.creature(line.arg(0))
                    .registerDirect("status", Names.text("status", line.arg(1))));
            case "-boost", "-unboost" -> (line.type().equals("-boost")
                    ? PokeBattleMessages.LOG_BOOST
                    : PokeBattleMessages.LOG_UNBOOST)
                    .component(this.creature(line.arg(0))
                            .registerDirect("stat", Names.text("stat", line.arg(1)))
                            .registerDirect("amount", line.arg(2)));
            case "cant" -> PokeBattleMessages.LOG_CANT.component(this.creature(line.arg(0))
                    .registerDirect("reason", this.effect(line.arg(1))));
            case "polaris-ball" -> (line.arg(3).equals("caught")
                    ? PokeBattleMessages.LOG_BALL_CAUGHT
                    : PokeBattleMessages.LOG_BALL_FREE)
                    .component(this.creature(line.arg(0))
                            .registerDirect("ball", this.item(line.arg(1)))
                            .registerDirect("shakes", line.arg(2)));
            case "polaris-run" -> this.ownSide(line.arg(0))
                    ? (line.arg(1).equals("escaped")
                    ? PokeBattleMessages.LOG_RUN_ESCAPED
                    : PokeBattleMessages.LOG_RUN_FAILED).component()
                    : null;
            case "polaris-item" -> (this.ownSide(line.arg(0)) ? PokeBattleMessages.LOG_ITEM : PokeBattleMessages.LOG_ITEM_FOE)
                    .component(this.creature(line.arg(0)).registerDirect("item", this.item(line.arg(1))));
            // |-mega|p1a: 1|<species>|<stone>: the stone by its display name, its id is the engine's
            case "-mega" -> PokeBattleMessages.LOG_MEGA.component(this.creature(line.arg(0))
                    .registerDirect("item", this.item(ProtocolLine.toId(line.arg(2)))));
            // |polaris-boss|<creature>|<bars left>|<bars>|broken: the start line (a side, before the creatures come
            // in) is only for the HUD
            case "polaris-boss" -> line.arg(3).equals("broken")
                    ? PokeBattleMessages.LOG_BOSS_BAR_BROKEN.component(this.creature(line.arg(0))
                    .registerDirect("left", line.arg(1))
                    .registerDirect("bars", line.arg(2)))
                    : null;
            // |polaris-raid|shield|<boss>|<n>, |polaris-raid|life|p1|<lives>|<max>, |polaris-raid|return|<creature>,
            // |polaris-raid|status|...|<state>: raid moments (the status itself is for the HUD)
            case "polaris-raid" -> this.raid(line);
            case "polaris-timer" -> line.arg(0).equals(Battle.PLAYER_SIDE)
                    ? PokeBattleMessages.LOG_TIMER.component()
                    : null;
            default -> null;
        };
    }

    private @Nullable Component raid(ProtocolLine line) {
        return switch (line.arg(0)) {
            case "shield" -> PokeBattleMessages.LOG_RAID_SHIELD.component(this.creature(line.arg(1))
                    .registerDirect("shield", line.arg(2)));
            case "life" -> (line.arg(2).equals("0") ? PokeBattleMessages.LOG_RAID_OUT : PokeBattleMessages.LOG_RAID_LIFE_LOST)
                    .component(new PlaceholderContainer()
                            .registerDirect("lives", line.arg(2))
                            .registerDirect("max-lives", line.arg(3)));
            case "return" -> PokeBattleMessages.LOG_RAID_RETURN.component(this.creature(line.arg(1)));
            case "status" -> line.arg(6).equals("skip") ? PokeBattleMessages.LOG_RAID_SKIP.component() : null;
            default -> null;
        };
    }

    private @Nullable Component switchIn(ProtocolLine line) {
        PokemonRef ref = PokemonRef.parse(line.arg(0));
        if (ref == null)
            return null;
        PlaceholderContainer placeholders = this.creature(line.arg(0));
        if (ref.side().equals(Battle.PLAYER_SIDE))
            return PokeBattleMessages.LOG_SEND_OUT.component(placeholders);
        return this.battle.options().trainer() == null
                ? PokeBattleMessages.LOG_WILD_APPEARS.component(placeholders)
                : PokeBattleMessages.LOG_TRAINER_SENDS.component(placeholders);
    }

    private @Nullable Component damage(ProtocolLine line) {
        String from = line.tag("from");
        if (from == null)
            return this.hp(line.arg(0), line.arg(1));
        return PokeBattleMessages.LOG_DAMAGE_FROM.component(this.creature(line.arg(0))
                .registerDirect("effect", this.effect(from)));
    }

    /**
     * HP after a hit: exact for the player's creatures, a percentage for the opponent's.
     */
    private @Nullable Component hp(String creature, String value) {
        PokemonRef ref = PokemonRef.parse(creature);
        Condition condition = Condition.parse(value);
        if (ref == null || condition == null || condition.fainted())
            return null;
        PlaceholderContainer placeholders = this.creature(creature)
                .registerDirect("hp", condition.hp())
                .registerDirect("max", condition.maxHp())
                .registerDirect("percent", condition.percent());
        return ref.side().equals(Battle.PLAYER_SIDE)
                ? PokeBattleMessages.LOG_HP_ALLY.component(placeholders)
                : PokeBattleMessages.LOG_HP_FOE.component(placeholders);
    }

    /**
     * {@code %pokemon%} (as the log names it) and {@code %name%} (plain).
     */
    private PlaceholderContainer creature(String value) {
        PokemonRef ref = PokemonRef.parse(value);
        String name = ref == null ? "" : this.name(ref);
        Object pokemon = name;
        if (ref != null && !ref.side().equals(Battle.PLAYER_SIDE))
            pokemon = (this.battle.options().trainer() == null
                    ? PokeBattleMessages.FOE_NAME_WILD
                    : PokeBattleMessages.FOE_NAME_TRAINER)
                    .component(this.placeholders().registerDirect("name", name));
        return this.placeholders()
                .registerDirect("name", name)
                .registerDirect("pokemon", pokemon);
    }

    private String name(PokemonRef ref) {
        if (ref.side().equals(Battle.PLAYER_SIDE))
            return this.battle.ally(ref.label()).map(ally -> Names.ally(ally)).orElse(ref.label());
        return this.battle.foe(ref.label()).map(foe -> Names.foe(foe)).orElse(ref.label());
    }

    /**
     * A {@code [from]} effect or a {@code cant} reason: a status, an item, an ability, a move, or a condition.
     */
    private String effect(String value) {
        ProtocolLine.Effect effect = ProtocolLine.effect(value);
        if (effect.kind().isEmpty())
            return Names.text(STATUSES.contains(effect.id()) ? "status" : "condition", effect.id());
        return Names.text(effect.kind(), effect.id());
    }

    /**
     * An item by its battle engine id: the name of the stack the player used, else the bundle's.
     */
    private Object item(String itemId) {
        Component name = this.battle.itemNames().get(itemId);
        return name != null ? name : Names.text("item", itemId);
    }

    private boolean ownSide(String creature) {
        PokemonRef ref = PokemonRef.parse(creature);
        return ref != null && ref.side().equals(Battle.PLAYER_SIDE);
    }

    /**
     * {@code %trainer%}: the NPC trainer's name, empty in a wild battle.
     */
    private PlaceholderContainer placeholders() {
        String trainer = this.battle.options().trainer();
        return new PlaceholderContainer().registerDirect("trainer", trainer == null ? "" : trainer);
    }
}
