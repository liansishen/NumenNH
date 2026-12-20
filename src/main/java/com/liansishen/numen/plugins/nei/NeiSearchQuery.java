package com.liansishen.numen.plugins.nei;

import java.util.Optional;

import com.liansishen.numen.api.sdk.Doc;
import com.liansishen.numen.api.sdk.Omitted;

/** NEI 全量 ItemList 子物品检索参数。 */
public record NeiSearchQuery(
    @Doc("Part of the item's display name in your owner's language, or part of its item id (e.g. \"iron plate\", \"gt.metaitem.01\").") String query,
    @Doc("Maximum number of matches to return (1-50).") @Omitted("20") Optional<Integer> limit,
    @Doc("Case-insensitive mod id filter (e.g. \"gregtech\", \"IC2\", \"appliedenergistics2\").") @Omitted("all installed mods") Optional<String> mod) {}
