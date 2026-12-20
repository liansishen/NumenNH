package com.liansishen.numen.api.knowledge;

import java.util.List;
import java.util.Optional;

import com.liansishen.numen.api.sdk.Doc;

@Doc("The recipes that match, and how many more matched beyond what is listed.")
public record RecipePage(@Doc("The recipes.") List<Recipe> recipes,
    @Doc("How many more recipes matched but are not listed; absent when all are listed.") Optional<Integer> omitted) {

    public static RecipePage of(List<Recipe> recipes) {
        return new RecipePage(recipes, Optional.empty());
    }
}
