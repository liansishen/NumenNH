package com.liansishen.numen.api.client.skin;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.liansishen.numen.api.client.agent.ClientLibraries;
import com.liansishen.numen.api.skin.SkinError;
import com.liansishen.numen.api.skin.SkinFolder;
import com.liansishen.numen.api.skin.SkinRef;
import com.liansishen.numen.api.skin.SkinVariants;

/**
 * 选皮肤时列出来的图。
 */
public final class SkinChoices {

    public enum Where {
        MINE,
        SERVER
    }

    public record Choice(Where where, String name, byte[] png, String hash, String variant, SkinError problem) {

        public boolean usable() {
            return problem == null;
        }

        public SkinRef ref(String armVariant) {
            return new SkinRef(hash, armVariant);
        }
    }

    public record Pick(Choice choice, String variant) {

        public SkinRef ref() {
            return choice.ref(variant);
        }
    }

    private static final Map<String, String> VARIANTS = new ConcurrentHashMap<>();

    private SkinChoices() {}

    public static List<Choice> mine() {
        SkinFolder folder = SkinFolder.here();
        List<Choice> out = new ArrayList<>();
        for (SkinFolder.Entry file : folder.list()) {
            try {
                out.add(choice(Where.MINE, file.name(), folder.read(file.name())));
            } catch (SkinError unusable) {
                out.add(new Choice(Where.MINE, file.name(), new byte[0], "", null, unusable));
            }
        }
        return out;
    }

    public static List<Choice> server() {
        List<Choice> out = new ArrayList<>();
        for (ClientLibraries.ServerSkin file : ClientLibraries.serverSkins()) {
            out.add(
                file.problem() != null ? new Choice(Where.SERVER, file.name(), new byte[0], "", null, file.problem())
                    : choice(Where.SERVER, file.name(), file.png()));
        }
        return out;
    }

    private static Choice choice(Where where, String name, byte[] png) {
        String hash = SkinRef.hashOf(png);
        try {
            return new Choice(
                where,
                name,
                png,
                hash,
                VARIANTS.computeIfAbsent(hash, h -> SkinVariants.infer(png)),
                null);
        } catch (SkinError undecodable) {
            return new Choice(Where.SERVER == where ? Where.SERVER : Where.MINE, name, new byte[0], "", null,
                undecodable);
        }
    }
}
