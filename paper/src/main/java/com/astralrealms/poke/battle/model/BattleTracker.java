package com.astralrealms.poke.battle.model;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.jetbrains.annotations.Nullable;

import com.astralrealms.poke.battle.protocol.Condition;
import com.astralrealms.poke.battle.protocol.PokemonRef;
import com.astralrealms.poke.battle.protocol.ProtocolLine;

/**
 * What one side has seen of a battle, from its protocol lines: who is on the field at each position ({@code p1a},
 * {@code p1b} in doubles), their last known condition, the turn, and which of the side's creatures fought each opponent
 * that fainted (experience goes to them).
 * <p>
 * Not thread-safe: the battle feeds it its lines in order, one packet at a time.
 */
public class BattleTracker {

    private final String side;
    /** By position ({@code p1a}, {@code p2b}...), the label of the creature standing there. */
    private final Map<String, String> active = new HashMap<>();
    private final Map<String, Condition> conditions = new HashMap<>();
    /** By opponent on the field, the side's creatures that were out against it. */
    private final Map<String, Set<String>> participants = new HashMap<>();
    private final List<Defeat> defeats = new ArrayList<>();
    /**
     * By creature ({@code side:label}), the forme it changed into for the rest of the battle ({@code |detailschange|}:
     * Mega Evolution), as an id.
     */
    private final Map<String, String> formes = new HashMap<>();
    /** Creatures ({@code side:label}) that Mega Evolved. */
    private final Set<String> megas = new LinkedHashSet<>();
    /** By side ({@code p2}...), its boss's bars as the last {@code |polaris-boss|} line told them. */
    private final Map<String, BossBars> bosses = new HashMap<>();
    /** In a raid, the player's raid as the last {@code |polaris-raid|status|} line told it; null otherwise. */
    private @Nullable RaidStatus raid;
    private @Nullable Capture capture;
    private int turn;
    /** Creatures each side has on the field at once: 1 in singles, 2 in doubles. */
    private int slots = 1;

    /**
     * An opponent that fainted, and the side's creatures that were on the field against it.
     */
    public record Defeat(String label, Set<String> participants) {

        public Defeat {
            participants = Set.copyOf(participants);
        }
    }

    /**
     * An opponent caught with {@code ball}, and the side's creatures that were on the field against it.
     *
     * @param turn the battle turn of the catching throw, at least 1
     */
    public record Capture(String label, String ball, Set<String> participants, int turn) {

        public Capture {
            participants = Set.copyOf(participants);
        }
    }

    /**
     * A boss's HP bars: {@code left} of {@code total}, the active one included.
     */
    public record BossBars(int left, int total) {

        /**
         * The bar being fought, 1 for the first.
         */
        public int current() {
            return Math.max(1, this.total - this.left + 1);
        }
    }

    /**
     * The player's raid at a turn's start ({@code |polaris-raid|status|<turn>|<limit>|<lives>|<max lives>|<shield 0|1>|<state>}).
     *
     * @param shield the boss's shield is up
     * @param state  {@code act}, {@code skip} (their creature was knocked out: it misses this turn) or {@code out} (no
     *               lives left)
     */
    public record RaidStatus(int turn, int turnLimit, int lives, int maxLives, boolean shield, String state) {
    }

    /**
     * @param side the viewing side, {@code p1}...
     */
    public BattleTracker(String side) {
        this.side = side;
    }

    public void accept(ProtocolLine line) {
        switch (line.type()) {
            case "switch", "drag", "replace" -> this.onSwitch(line);
            case "swap" -> this.onSwap(PokemonRef.parse(line.arg(0)), line.arg(1));
            case "-damage", "-heal", "-sethp" -> this.onCondition(PokemonRef.parse(line.arg(0)), line.arg(1));
            case "-status" -> this.onStatus(PokemonRef.parse(line.arg(0)), line.arg(1));
            case "-curestatus" -> this.onStatus(PokemonRef.parse(line.arg(0)), "");
            case "faint" -> this.onFaint(PokemonRef.parse(line.arg(0)));
            case "turn" -> this.turn = parseInt(line.arg(0));
            case "gametype" -> this.slots = Math.max(this.slots, slots(line.arg(0)));
            case "polaris-ball" -> this.onBall(line);
            case "polaris-boss" -> this.onBoss(line);
            case "polaris-raid" -> this.onRaid(line);
            case "detailschange" -> this.onDetailsChange(PokemonRef.parse(line.arg(0)), line.arg(1));
            case "-mega" -> {
                PokemonRef ref = PokemonRef.parse(line.arg(0));
                if (ref != null)
                    this.megas.add(key(ref.side(), ref.label()));
            }
            default -> {
            }
        }
    }

    private void onSwitch(ProtocolLine line) {
        PokemonRef ref = PokemonRef.parse(line.arg(0));
        if (ref == null || ref.slot() < 0)
            return;
        this.slots = Math.max(this.slots, ref.slot() + 1);
        String replaced = this.active.put(ref.key(), ref.label());
        this.onCondition(ref, line.arg(2));

        if (ref.side().equals(this.side)) {
            // It fights every opponent out now
            this.participants.values().forEach(fought -> fought.add(ref.label()));
            return;
        }
        // A new opponent: it fights whoever is out now
        if (replaced != null && !replaced.equals(ref.label()))
            this.participants.remove(replaced);
        Set<String> fought = new LinkedHashSet<>();
        for (int slot = 0; slot < this.slots; slot++) {
            String ally = this.active.get(this.side + PokemonRef.position(slot));
            if (ally != null)
                fought.add(ally);
        }
        this.participants.put(ref.label(), fought);
    }

    /**
     * {@code |swap|<creature at its old position>|<new 0-based position>} (Ally Switch): the two positions of a side
     * trade creatures.
     */
    private void onSwap(@Nullable PokemonRef ref, String position) {
        int to;
        try {
            to = Integer.parseInt(position.trim());
        } catch (NumberFormatException e) {
            return;
        }
        if (ref == null || ref.slot() < 0 || to < 0 || to == ref.slot())
            return;
        this.slots = Math.max(this.slots, to + 1);
        String other = this.active.put(ref.side() + PokemonRef.position(to), ref.label());
        if (other == null)
            this.active.remove(ref.key());
        else
            this.active.put(ref.key(), other);
    }

    private void onCondition(@Nullable PokemonRef ref, String value) {
        Condition condition = Condition.parse(value);
        if (ref != null && condition != null)
            this.conditions.put(key(ref.side(), ref.label()), condition);
    }

    private void onStatus(@Nullable PokemonRef ref, String status) {
        if (ref == null)
            return;
        Condition condition = this.conditions.get(key(ref.side(), ref.label()));
        if (condition != null)
            this.conditions.put(key(ref.side(), ref.label()), new Condition(condition.hp(), condition.maxHp(), status));
    }

    private void onFaint(@Nullable PokemonRef ref) {
        if (ref == null)
            return;
        Condition condition = this.conditions.get(key(ref.side(), ref.label()));
        this.conditions.put(key(ref.side(), ref.label()),
                new Condition(0, condition == null ? 0 : condition.maxHp(), "fnt"));
        if (ref.side().equals(this.side))
            this.participants.values().forEach(fought -> fought.remove(ref.label()));
        else
            this.defeats.add(new Defeat(ref.label(), this.participants.getOrDefault(ref.label(), Set.of())));
    }

    /**
     * {@code |detailschange|<creature>|<Species-Forme>, L50, M}: a lasting forme change (Mega Evolution).
     */
    private void onDetailsChange(@Nullable PokemonRef ref, String details) {
        if (ref == null)
            return;
        int comma = details.indexOf(',');
        String species = ProtocolLine.toId(comma < 0 ? details : details.substring(0, comma));
        if (!species.isEmpty())
            this.formes.put(key(ref.side(), ref.label()), species);
    }

    /**
     * The forme a creature changed into for the rest of the battle ({@code <species><forme>} as an id: a Mega
     * Evolution), null when it did not.
     */
    public @Nullable String forme(String side, String label) {
        return this.formes.get(key(side, label));
    }

    /**
     * Whether a creature Mega Evolved in this battle.
     */
    public boolean megaEvolved(String side, String label) {
        return this.megas.contains(key(side, label));
    }

    /**
     * {@code |polaris-ball|<target>|<ball>|<shakes>|caught|free}
     */
    private void onBall(ProtocolLine line) {
        PokemonRef target = PokemonRef.parse(line.arg(0));
        if (target != null && !target.side().equals(this.side) && line.arg(3).equals("caught"))
            this.capture = new Capture(target.label(), line.arg(1),
                    this.participants.getOrDefault(target.label(), Set.of()), Math.max(1, this.turn));
    }

    /**
     * {@code |polaris-boss|<side or creature>|<bars left>|<bars>|start|broken}: a boss's bars at the start, then each
     * time one falls (its HP was refilled).
     */
    private void onBoss(ProtocolLine line) {
        String who = line.arg(0);
        if (who.length() < 2)
            return;
        int left = parseInt(line.arg(1));
        int total = parseInt(line.arg(2));
        if (total < 1 || left < 1 || left > total)
            return;
        this.bosses.put(who.substring(0, 2), new BossBars(left, total));
    }

    private void onRaid(ProtocolLine line) {
        if (!line.arg(0).equals("status"))
            return;
        try {
            this.raid = new RaidStatus(Integer.parseInt(line.arg(1)), Integer.parseInt(line.arg(2)),
                    Integer.parseInt(line.arg(3)), Integer.parseInt(line.arg(4)), line.arg(5).equals("1"), line.arg(6));
        } catch (NumberFormatException ignored) {
            // A malformed line changes nothing
        }
    }

    /**
     * The player's raid at the current turn's start, null outside raids (or before the first turn).
     */
    public @Nullable RaidStatus raid() {
        return this.raid;
    }

    /**
     * A side's boss bars, null when its creature is no boss.
     */
    public @Nullable BossBars boss(String side) {
        return this.bosses.get(side);
    }

    /**
     * Whether a {@code |polaris-boss|} line tells of a bar that fell (not the start).
     */
    public static boolean barBroken(ProtocolLine line) {
        return line.type().equals("polaris-boss") && line.arg(3).equals("broken");
    }

    /**
     * The opponent this side caught, if it did (the battle ends with it).
     */
    public @Nullable Capture capture() {
        return this.capture;
    }

    /**
     * The label of the creature a side has on the field (its first position in doubles), null before the first
     * switch.
     */
    public @Nullable String active(String side) {
        return this.active(side, 0);
    }

    /**
     * The label of the creature at a side's position ({@code 0} for {@code a}, {@code 1} for {@code b}), null while
     * nobody was sent there. A fainted creature stays there until another takes its place.
     */
    public @Nullable String active(String side, int slot) {
        return this.active.get(side + PokemonRef.position(slot));
    }

    /**
     * Creatures each side has on the field at once: 1 in singles, 2 in doubles ({@code |gametype|}, or the positions
     * seen).
     */
    public int slots() {
        return this.slots;
    }

    public boolean doubles() {
        return this.slots > 1;
    }

    public @Nullable Condition condition(String side, String label) {
        return this.conditions.get(key(side, label));
    }

    public List<Defeat> defeats() {
        return List.copyOf(this.defeats);
    }

    public int turn() {
        return this.turn;
    }

    private static String key(String side, String label) {
        return side + ":" + label;
    }

    private static int slots(String gameType) {
        return switch (gameType) {
            case "doubles" -> 2;
            case "triples" -> 3;
            default -> 1;
        };
    }

    private static int parseInt(String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
