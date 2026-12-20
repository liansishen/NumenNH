package com.liansishen.numen.api.compat.net;

import net.minecraft.util.ResourceLocation;

/**
 * 自定义载荷类型标识，替代 {@code CustomPacketPayload.Type}。
 */
public record PayloadType<T extends Payload>(ResourceLocation id) {}
