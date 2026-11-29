package com.astralrealms.poke.battle.api.model;

/**
 * Items an NPC trainer's AI may use from its bag ({@link TrainerOpponent#bag()}), through the same item choice as a
 * player's bag: its effects are read from the item's blueprint when the battle starts, and the worker refuses an item
 * that would do nothing. Which items it uses, and when, is the AI profile's business (the worker's
 * {@code config/ai-profiles.json}).
 *
 * @param item  the item's AstralCore global key ({@code items:rare/example-potion}); an item whose blueprint fixes no
 *              battle effect (heal, revive, cure, PP, boost) is left out of the bag with a warning
 * @param count how many it carries, at least 1
 */
public record AiBagItem(String item, int count) {

    public AiBagItem {
        if (item == null || item.isBlank())
            throw new IllegalArgumentException("A bag item needs an item key");
        if (count < 1)
            throw new IllegalArgumentException("A bag item needs a count of at least 1, got " + count);
    }
}
