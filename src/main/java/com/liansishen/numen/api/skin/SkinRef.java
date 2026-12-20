package com.liansishen.numen.api.skin;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

public record SkinRef(String hash, String variant) {

    public SkinRef {
        variant = SkinProfile.VARIANT_SLIM.equals(variant) ? SkinProfile.VARIANT_SLIM : SkinProfile.VARIANT_CLASSIC;
    }

    public static SkinRef of(byte[] image, String variant) {
        return new SkinRef(hashOf(image), variant);
    }

    public static String hashOf(byte[] image) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(image));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public static SkinRef parse(String text) {
        if (text == null) {
            return null;
        }
        int dash = text.lastIndexOf('-');
        if (dash != 64 || !text.substring(0, dash).chars().allMatch(c -> Character.digit(c, 16) >= 0)) {
            return null;
        }
        String variant = text.substring(dash + 1);
        return SkinProfile.VARIANT_SLIM.equals(variant) || SkinProfile.VARIANT_CLASSIC.equals(variant)
            ? new SkinRef(text.substring(0, dash), variant)
            : null;
    }

    @Override
    public String toString() {
        return hash + "-" + variant;
    }
}
