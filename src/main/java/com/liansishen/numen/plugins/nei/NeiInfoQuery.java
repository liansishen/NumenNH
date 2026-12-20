package com.liansishen.numen.plugins.nei;

import java.util.Optional;

import com.liansishen.numen.api.sdk.Doc;
import com.liansishen.numen.api.sdk.Omitted;

/** NEI 物品说明页查询参数。 */
public record NeiInfoQuery(
    @Doc("Item id, optionally with :meta, or \"fluid:<name>\".") String item,
    @Doc("Metadata / damage value when not written after the item id.") @Omitted("0, or the meta written in item") Optional<Integer> meta) {}
