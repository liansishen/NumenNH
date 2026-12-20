package com.liansishen.numen.api.client.ui.mc;

import net.minecraft.util.ResourceLocation;

import com.liansishen.numen.api.client.ui.HeadSkin;

/**
 * 立方体头皮肤句柄（1.7.10）。
 */
public record McHeadSkin(ResourceLocation texture) implements HeadSkin {}
