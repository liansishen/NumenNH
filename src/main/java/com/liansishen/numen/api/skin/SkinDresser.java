package com.liansishen.numen.api.skin;

import java.io.IOException;
import java.io.InputStream;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.UUID;

import net.minecraft.server.MinecraftServer;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.entity.CompanionRegistry;
import com.liansishen.numen.api.entity.Companions;
import com.liansishen.numen.api.entity.MojangSkins;
import com.mojang.authlib.properties.Property;

/**
 * 1.7.10 authlib 1.5.x 没有 {@code getSecurePropertyValue}，改用 {@link Verifier} 抽象；
 * 默认从 {@code /yggdrasil_session_pubkey.der} 加载 Mojang RSA 公钥并调用 {@link Property#isSignatureValid(PublicKey)}。
 */
public final class SkinDresser {

    @FunctionalInterface
    public interface Verifier {

        boolean verify(Property property);
    }

    public interface Dress {

        boolean wear(UUID companion, SkinRef ref, MojangSkins.Skin skin);

        void takeOff(UUID companion);
    }

    private static final Verifier MOJANG_PUBLIC_KEY = loadDefaultVerifier();

    private final Verifier verifier;
    private final SkinFolder folder;
    private final Dress dress;

    public SkinDresser(Verifier verifier, SkinFolder folder, Dress dress) {
        this.verifier = verifier;
        this.folder = folder;
        this.dress = dress;
    }

    public static SkinDresser of(MinecraftServer server) {
        return of(server, MOJANG_PUBLIC_KEY);
    }

    public static SkinDresser of(MinecraftServer server, Verifier verifier) {
        return new SkinDresser(verifier, SkinFolder.here(), new Dress() {

            @Override
            public boolean wear(UUID companion, SkinRef ref, MojangSkins.Skin skin) {
                if (CompanionRegistry.get(server).find(companion) == null) {
                    return false;
                }
                Companions.applySkin(server, companion, skin, ref.toString());
                return true;
            }

            @Override
            public void takeOff(UUID companion) {
                Companions.applySkin(server, companion, null, null);
            }
        });
    }

    public SkinFolder folder() {
        return folder;
    }

    public void wear(UUID companion, String ref, String value, String signature) {
        SkinRef parsed = SkinRef.parse(ref);
        if (parsed == null) {
            throw SkinError.of(SkinError.BAD_REF, "the skin reference is not <hash>-<arms>");
        }
        if (value == null || value.isBlank() || signature == null || signature.isBlank()) {
            throw SkinError.of(SkinError.NOT_SIGNED, "the skin carries no signature");
        }
        Property property = new Property("textures", value, signature);
        if (verifier == null || !verifier.verify(property)) {
            throw SkinError.of(
                SkinError.SIGNATURE_REJECTED,
                "not valid under Mojang's session public key, or no key to check against");
        }
        if (!dress.wear(companion, parsed, new MojangSkins.Skin(value, signature))) {
            throw SkinError.of(SkinError.GONE, "she is no longer on the roster");
        }
    }

    public void takeOff(UUID companion) {
        dress.takeOff(companion);
    }

    private static Verifier loadDefaultVerifier() {
        try (InputStream in = SkinDresser.class.getResourceAsStream("/yggdrasil_session_pubkey.der")) {
            if (in == null) {
                Constants.LOG.warn("[numen-skin] /yggdrasil_session_pubkey.der not found; custom skin signatures will be rejected");
                return property -> false;
            }
            byte[] encoded = in.readAllBytes();
            PublicKey key = KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(encoded));
            return property -> {
                try {
                    return property.hasSignature() && property.isSignatureValid(key);
                } catch (RuntimeException e) {
                    return false;
                }
            };
        } catch (IOException | java.security.GeneralSecurityException e) {
            Constants.LOG.warn("[numen-skin] failed to load /yggdrasil_session_pubkey.der: {}", e.toString());
            return property -> false;
        }
    }
}
