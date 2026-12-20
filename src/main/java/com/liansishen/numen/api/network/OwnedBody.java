package com.liansishen.numen.api.network;

import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;

import com.liansishen.numen.api.entity.CompanionRegistry;
import com.liansishen.numen.api.entity.NumenPlayer;

/**
 * 上行的包点名要用的那具身体:哪个包都按同一套校验认它,认不出就说为什么。
 */
public final class OwnedBody {

    private static volatile BiConsumer<MinecraftServer, UUID> reconcileHook = (server, entityUuid) -> {};

    private OwnedBody() {}

    /** 延迟接入 1.3B {@code Companions.reconcileCompanion}。 */
    public static void setReconcileHook(BiConsumer<MinecraftServer, UUID> hook) {
        reconcileHook = hook != null ? hook : (server, entityUuid) -> {};
    }

    public static NumenPlayer of(EntityPlayerMP sender, UUID entityUuid, Consumer<String> refuse) {
        return of(sender.mcServer, sender.getUniqueID(), entityUuid, refuse);
    }

    public static NumenPlayer of(MinecraftServer server, UUID ownerUuid, UUID entityUuid, Consumer<String> refuse) {
        NumenPlayer companion = NumenPlayer.findByUuid(server, entityUuid);
        if (companion == null) {
            reconcileHook.accept(server, entityUuid);
            companion = NumenPlayer.findByUuid(server, entityUuid);
            CompanionRegistry.Entry reg = CompanionRegistry.get(server).find(entityUuid);
            if (companion == null && reg != null) {
                if (reg.outside().server()) {
                    refuse.accept(
                        "she was removed from the server (" + reg.removedFor()
                            + "); she only comes back when her owner summons her again");
                    return null;
                }
                if (reg.outside().isOutside()) {
                    refuse.accept(
                        "she is offline (her owner sent her offline); she only comes back when her owner summons her again");
                    return null;
                }
            }
        }
        if (companion == null) {
            refuse.accept("companion not found (never summoned, or its data is gone)");
            return null;
        }
        if (!companion.isOwnedByPlayer(ownerUuid)) {
            refuse.accept("not her owner");
            return null;
        }
        return companion;
    }
}
