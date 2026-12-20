package com.liansishen.numen.api.entity;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import net.minecraft.server.MinecraftServer;

import com.liansishen.numen.api.agent.scope.Handle;

/**
 * 同伴设置的登记表与读写口。
 */
public final class CompanionOptions {

    private static final List<CompanionOption> DECLARED = new CopyOnWriteArrayList<>();

    private CompanionOptions() {}

    public static Handle declare(CompanionOption option) {
        synchronized (DECLARED) {
            if (find(option.id()) != null) {
                throw new IllegalArgumentException("companion option is already declared: " + option.id());
            }
            DECLARED.add(option);
        }
        return Handle.once(() -> DECLARED.removeIf(o -> o == option));
    }

    public static List<CompanionOption> declared() {
        return List.copyOf(DECLARED);
    }

    public static CompanionOption find(String optionId) {
        for (CompanionOption option : DECLARED) {
            if (option.id().equals(optionId)) {
                return option;
            }
        }
        return null;
    }

    public static String choice(MinecraftServer server, UUID companion, String optionId) {
        CompanionOption option = require(optionId);
        String picked = CompanionRegistry.get(server).optionOf(companion, optionId);
        return picked != null && option.offers(picked) ? picked : option.fallback();
    }

    public static String choice(NumenPlayer body, String optionId) {
        return choice(body.mcServer, body.getUniqueID(), optionId);
    }

    public static boolean set(MinecraftServer server, UUID companion, String optionId, String choiceId) {
        CompanionOption option = find(optionId);
        if (option == null || !option.offers(choiceId)) {
            return false;
        }
        CompanionRegistry.get(server).setOption(companion, optionId, choiceId);
        return true;
    }

    private static CompanionOption require(String optionId) {
        CompanionOption option = find(optionId);
        if (option == null) {
            throw new IllegalArgumentException("companion option is not declared: " + optionId);
        }
        return option;
    }
}
