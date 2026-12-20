package com.liansishen.numen.plugins.nei;

import java.util.Optional;

import com.liansishen.numen.api.sdk.Doc;
import com.liansishen.numen.api.sdk.Omitted;

/** NEI 配方/用途查询参数，支持 1.7.10 metadata 与流体。 */
public record NeiQuery(
    @Doc("Item id, optionally with :meta (e.g. \"minecraft:iron_pickaxe\", \"gregtech:gt.metaitem.01:17032\"), or \"fluid:<name>\" for a fluid (e.g. \"fluid:water\").") String item,
    @Doc("Metadata / damage value when not written after the item id.") @Omitted("0, or the meta written in item") Optional<Integer> meta,
    @Doc("Case-insensitive substring filter on recipe category id or display name (e.g. \"smelting\", \"bending\").") @Omitted("all matching recipe categories") Optional<String> category) {}
