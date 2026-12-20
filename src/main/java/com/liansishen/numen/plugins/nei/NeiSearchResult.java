package com.liansishen.numen.plugins.nei;

import java.util.List;
import java.util.Optional;

import com.liansishen.numen.api.sdk.Doc;

/** NEI 子物品检索结果。 */
@Doc("Items matching a search query in your owner's NEI ItemList, best match first.")
public record NeiSearchResult(
    @Doc("Matching items, best match first.") List<Entry> items,
    @Doc("How many more matched beyond the limit; absent when all are listed.") Optional<Integer> omitted) {

    @Doc("One item or fluid entry from NEI.")
    public record Entry(
        @Doc("Identifier accepted by nei.recipes, nei.uses and nei.info (with :meta when non-zero, or fluid:<name>).") String item,
        @Doc("Metadata / damage value (0 for plain items and fluids).") int meta,
        @Doc("Display name in your owner's language, color codes stripped.") String name,
        @Doc("Owning mod id (or \"fluid\" for fluid entries).") String mod) {}
}
