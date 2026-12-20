package com.liansishen.numen.api.platform.services;

import java.util.function.Consumer;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.Packet;

public interface IEntityPairing {

    void send(Entity entity, EntityPlayerMP to, Consumer<Packet> out);
}
