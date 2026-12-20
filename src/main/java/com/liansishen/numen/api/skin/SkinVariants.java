package com.liansishen.numen.api.skin;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;

import javax.imageio.ImageIO;

public final class SkinVariants {

    static final int[][] UNUSED = { { 50, 16, 2, 4 }, { 54, 20, 2, 12 }, { 42, 48, 2, 4 }, { 46, 52, 2, 12 } };

    private static final int BLACK = 0xFF000000;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int OPAQUE = 0xFF000000;

    private SkinVariants() {}

    public interface Pixels {

        int width();

        int height();

        int argb(int x, int y);
    }

    public static String infer(Pixels image) {
        if (image.width() != image.height()) {
            return SkinProfile.VARIANT_CLASSIC;
        }
        boolean allBlack = true;
        boolean allWhite = true;
        for (int[] area : UNUSED) {
            int fromX = area[0] * image.width() / 64;
            int fromY = area[1] * image.height() / 64;
            int toX = (area[0] + area[2]) * image.width() / 64;
            int toY = (area[1] + area[3]) * image.height() / 64;
            for (int y = fromY; y < toY; y++) {
                for (int x = fromX; x < toX; x++) {
                    int argb = image.argb(x, y);
                    if ((argb & OPAQUE) != OPAQUE) {
                        return SkinProfile.VARIANT_SLIM;
                    }
                    allBlack &= argb == BLACK;
                    allWhite &= argb == WHITE;
                }
            }
        }
        return allBlack || allWhite ? SkinProfile.VARIANT_SLIM : SkinProfile.VARIANT_CLASSIC;
    }

    public static String infer(byte[] png) {
        BufferedImage image;
        try {
            image = ImageIO.read(new ByteArrayInputStream(png));
        } catch (IOException | RuntimeException unreadable) {
            throw SkinError.of(unreadable, SkinError.BAD_IMAGE, "it cannot be decoded");
        }
        if (image == null) {
            throw SkinError.of(SkinError.BAD_IMAGE, "it cannot be decoded");
        }
        return infer(new Pixels() {

            @Override
            public int width() {
                return image.getWidth();
            }

            @Override
            public int height() {
                return image.getHeight();
            }

            @Override
            public int argb(int x, int y) {
                return image.getRGB(x, y);
            }
        });
    }
}
