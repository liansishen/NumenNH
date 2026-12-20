package com.liansishen.numen.api.knowledge;

import java.util.List;
import java.util.Optional;

import com.liansishen.numen.api.sdk.Doc;

@Doc("One way to make an item, like a page of JEI.")
public record Recipe(
    @Doc("The recipe's id, which the crafting functions take for a crafting recipe. Absent when no source knows one.") Optional<String> id,
    @Doc("Where it is made: the recipe type's id. minecraft:crafting, minecraft:smelting, or a mod's own machine type.") String category,
    @Doc("The category's name in your owner's language, when a source on their client knows it.") Optional<String> categoryName,
    @Doc("What it makes.") String item, @Doc("How many one craft makes.") int makes,
    @Doc("Also made, besides item: more items, fluids with their amount (250mB water).") List<String> alsoMakes,
    @Doc("One entry per input: an item, planks(any) for any of a kind, 3x iron_ingot for a count, 1000mB water for a fluid.") List<String> ingredients,
    @Doc("The machines or blocks that do this recipe, when a source knows them.") List<String> catalysts,
    @Doc("Crafting only: the smallest grid it fits, 2 (your own) or 3 (a crafting table); 0 needs a modded station.") Optional<Integer> grid,
    @Doc("Crafting only: what you are short of to craft it once; absent when you have it all.") Optional<List<String>> missing,
    @Doc("Cooking only: how long one item takes.") Optional<Integer> ticks) {

    public static Recipe of(String id, String category, String item, int makes, List<String> ingredients) {
        return new Recipe(
            Optional.ofNullable(id),
            category,
            Optional.empty(),
            item,
            makes,
            List.of(),
            ingredients,
            List.of(),
            Optional.empty(),
            Optional.empty(),
            Optional.empty());
    }
}
