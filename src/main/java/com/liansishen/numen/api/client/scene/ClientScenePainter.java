package com.liansishen.numen.api.client.scene;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

import javax.imageio.ImageIO;

import net.minecraft.block.Block;
import net.minecraft.block.material.MapColor;

import com.liansishen.numen.api.agent.llm.PictureGate;
import com.liansishen.numen.api.agent.provider.Picture;
import com.liansishen.numen.api.compat.Vec3d;
import com.liansishen.numen.api.scene.Scene;
import com.liansishen.numen.api.scene.SceneCamera;
import com.liansishen.numen.api.scene.ScenePainter;
import com.liansishen.numen.api.scene.SceneRequest;
import com.liansishen.numen.api.scene.Shot;

/**
 * 1.7.10 纯 CPU 3D 体素光线步进（Amanatides-Woo DDA）场景渲染器：
 * 无 OpenGL 上下文依赖，在无头单测与客户端（无论光影/渲染器模组）均可稳定输出 PNG。
 */
public final class ClientScenePainter implements ScenePainter {

    private static final int MAX_RENDER_EDGE = 640;
    private static final int SKY_OVERWORLD = 0xFF99B8E0;
    private static final int SKY_NETHER = 0xFF3A2424;
    private static final int SKY_DARK = 0xFF1F1F24;
    private static final float MAX_DIST = 192f;

    private record Projected(Shot.Seen seen, double sx, double sy, double depth, boolean isHer) {}

    @Override
    public CompletableFuture<Shot> paint(String encodedScene, SceneRequest request) {
        return CompletableFuture.supplyAsync(() -> render(encodedScene, request));
    }

    private static Shot render(String encodedScene, SceneRequest request) {
        Scene scene = Scene.decode(encodedScene);
        Optional<Vec3d> other = otherCentre(scene);
        SceneCamera camera = SceneCamera.of(request.view(), request.range(), scene.her(), other);

        float scale = Math.min(1f, MAX_RENDER_EDGE / (float) Math.max(camera.width(), camera.height()));
        int w = Math.max(64, Math.round(camera.width() * scale));
        int h = Math.max(64, Math.round(camera.height() * scale));
        int bg = scene.dimensionId() == 0 ? SKY_OVERWORLD : scene.dimensionId() == -1 ? SKY_NETHER : SKY_DARK;

        Vec3d pos = camera.position();
        double pitchRad = Math.toRadians(camera.pitch());
        double yawRad = Math.toRadians(-camera.yaw());
        double cosY = Math.cos(yawRad), sinY = Math.sin(yawRad);
        double cosP = Math.cos(pitchRad), sinP = Math.sin(pitchRad);

        // forward / right / up 基向量（MC yaw=0 朝 +Z, pitch>0 朝下）
        double fx = sinY * cosP, fy = -sinP, fz = cosY * cosP;
        double rx, ry, rz;
        if (camera.projection() instanceof SceneCamera.Projection.Orthographic) {
            // 正交俯视（ABOVE）：北(-Z)朝上，东(+X)朝右
            rx = 1.0;
            ry = 0.0;
            rz = 0.0;
        } else {
            // right = normalize(forward x (0,1,0)) = (-fz, 0, fx)
            double rl = Math.hypot(fx, fz);
            if (rl < 1e-6) {
                rx = 1.0;
                ry = 0.0;
                rz = 0.0;
            } else {
                rx = -fz / rl;
                ry = 0.0;
                rz = fx / rl;
            }
        }
        // up = right x forward
        double ux = ry * fz - rz * fy;
        double uy = rz * fx - rx * fz;
        double uz = rx * fy - ry * fx;

        int minX = scene.min().x();
        int minY = scene.min().y();
        int minZ = scene.min().z();
        int sx = scene.sizeX();
        int sy = scene.sizeY();
        int sz = scene.sizeZ();

        List<Scene.BlockState17> palette = scene.blocks();
        int[] paletteColors = new int[palette.size()];
        boolean[] paletteSolid = new boolean[palette.size()];
        boolean[] paletteTranslucent = new boolean[palette.size()];
        for (int i = 0; i < palette.size(); i++) {
            String id = palette.get(i).blockId();
            if (isAir(id)) {
                paletteSolid[i] = false;
                continue;
            }
            int argb = colorForBlock(id, palette.get(i).meta());
            paletteColors[i] = argb;
            paletteSolid[i] = true;
            paletteTranslucent[i] = ((argb >>> 24) & 0xFF) < 250;
        }
        int[] cells = scene.cells();

        float[] depthBuf = new float[w * h];
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);

        boolean ortho = camera.projection() instanceof SceneCamera.Projection.Orthographic;
        double halfW = 0.0;
        double halfH = 0.0;
        double tanHalfFov = 0.0;
        double aspect = w / (double) h;
        if (camera.projection() instanceof SceneCamera.Projection.Orthographic o) {
            halfW = o.halfWidth();
            halfH = halfW / aspect;
        } else if (camera.projection() instanceof SceneCamera.Projection.Perspective p) {
            tanHalfFov = Math.tan(Math.toRadians(p.fovDegrees() * 0.5));
        }

        double maxX = minX + sx;
        double maxY = minY + sy;
        double maxZ = minZ + sz;

        for (int py = 0; py < h; py++) {
            double ny = 1.0 - 2.0 * (py + 0.5) / h; // +1 顶, -1 底
            for (int px = 0; px < w; px++) {
                double nx = 2.0 * (px + 0.5) / w - 1.0; // -1 左, +1 右
                double ox, oy, oz, dx, dy, dz;
                if (ortho) {
                    ox = pos.x() + rx * (nx * halfW) + ux * (ny * halfH);
                    oy = pos.y() + ry * (nx * halfW) + uy * (ny * halfH);
                    oz = pos.z() + rz * (nx * halfW) + uz * (ny * halfH);
                    dx = fx;
                    dy = fy;
                    dz = fz;
                } else {
                    ox = pos.x();
                    oy = pos.y();
                    oz = pos.z();
                    double tx = fx + rx * (nx * tanHalfFov * aspect) + ux * (ny * tanHalfFov);
                    double ty = fy + ry * (nx * tanHalfFov * aspect) + uy * (ny * tanHalfFov);
                    double tz = fz + rz * (nx * tanHalfFov * aspect) + uz * (ny * tanHalfFov);
                    double inv = 1.0 / Math.sqrt(tx * tx + ty * ty + tz * tz);
                    dx = tx * inv;
                    dy = ty * inv;
                    dz = tz * inv;
                }
                int idx = py * w + px;
                depthBuf[idx] = MAX_DIST;
                img.setRGB(
                    px,
                    py,
                    traceRay(
                        ox,
                        oy,
                        oz,
                        dx,
                        dy,
                        dz,
                        minX,
                        minY,
                        minZ,
                        maxX,
                        maxY,
                        maxZ,
                        sx,
                        sy,
                        sz,
                        cells,
                        paletteColors,
                        paletteSolid,
                        paletteTranslucent,
                        bg,
                        depthBuf,
                        idx));
            }
        }

        // 投影并标注实体
        List<Projected> candidates = new ArrayList<>();
        for (Scene.EntityEntry e : scene.entities()) {
            boolean isHer = e.name().equals("you") || false;
            double ex = e.x();
            double ey = e.y() + 0.9;
            double ez = e.z();
            double[] proj = project(
                ex,
                ey,
                ez,
                pos,
                fx,
                fy,
                fz,
                rx,
                ry,
                rz,
                ux,
                uy,
                uz,
                ortho,
                halfW,
                halfH,
                tanHalfFov,
                aspect,
                w,
                h);
            if (proj != null) {
                candidates.add(new Projected(new Shot.Seen(e.id(), e.name(), isHer), proj[0], proj[1], proj[2], isHer));
            }
        }
        if (camera.showsHer()) {
            double[] proj = project(
                scene.her().x(),
                scene.her().y() - 0.6,
                scene.her().z(),
                pos,
                fx,
                fy,
                fz,
                rx,
                ry,
                rz,
                ux,
                uy,
                uz,
                ortho,
                halfW,
                halfH,
                tanHalfFov,
                aspect,
                w,
                h);
            if (proj != null) {
                boolean already = candidates.stream().anyMatch(
                    c -> Math.hypot(c.sx - proj[0], c.sy - proj[1]) < 6.0 && Math.abs(c.depth - proj[2]) < 1.5);
                if (!already) {
                    candidates.add(
                        new Projected(new Shot.Seen("self@" + scene.her().entityId(), "you", true), proj[0], proj[1],
                            proj[2], true));
                }
            }
        }

        candidates.sort(Comparator.comparingDouble(Projected::depth));
        List<Shot.Seen> inFrame = new ArrayList<>();
        List<Shot.Seen> unlabelled = new ArrayList<>();
        List<Shot.Seen> hidden = new ArrayList<>();
        List<Rectangle> usedBoxes = new ArrayList<>();

        Graphics2D g2 = img.createGraphics();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 11));
            FontMetrics fm = g2.getFontMetrics();
            for (Projected p : candidates) {
                int ix = Math.max(0, Math.min(w - 1, (int) Math.round(p.sx)));
                int iy = Math.max(0, Math.min(h - 1, (int) Math.round(p.sy)));
                float terrainDepth = depthBuf[iy * w + ix];
                if (p.depth > terrainDepth + 1.25) {
                    hidden.add(p.seen);
                    continue;
                }
                // 画实体圆点
                g2.setColor(p.isHer ? new Color(0x4FC3F7) : new Color(0xFFCA28));
                g2.fillOval(ix - 4, iy - 4, 8, 8);
                g2.setColor(Color.BLACK);
                g2.drawOval(ix - 4, iy - 4, 8, 8);

                String label = p.seen.you() ? "you" : p.seen.id();
                int lw = fm.stringWidth(label) + 6;
                int lh = fm.getHeight() + 2;
                int bx = Math.max(2, Math.min(w - lw - 2, ix - lw / 2));
                int by = Math.max(2, Math.min(h - lh - 2, iy - lh - 6));
                Rectangle box = new Rectangle(bx, by, lw, lh);
                boolean collides = usedBoxes.stream().anyMatch(box::intersects);
                if (collides) {
                    unlabelled.add(p.seen);
                } else {
                    usedBoxes.add(box);
                    inFrame.add(p.seen);
                    g2.setColor(new Color(0, 0, 0, 175));
                    g2.fillRoundRect(bx, by, lw, lh, 4, 4);
                    g2.setColor(Color.WHITE);
                    g2.drawString(label, bx + 3, by + fm.getAscent() + 1);
                }
            }
        } finally {
            g2.dispose();
        }

        byte[] png = toPng(img);
        Picture raw = new Picture("image/png", png);
        Picture gated = PictureGate.admit(raw) instanceof PictureGate.Admission.Admitted admitted ? admitted.picture() : raw;
        return new Shot(
            gated,
            camera.facing(),
            sx,
            sy,
            sz,
            inFrame,
            unlabelled,
            hidden,
            List.of(),
            List.of(),
            scene.omitted(),
            scene.partlyUnloaded());
    }

    private static double[] project(double ex, double ey, double ez, Vec3d cam, double fx, double fy, double fz,
        double rx, double ry, double rz, double ux, double uy, double uz, boolean ortho, double halfW, double halfH,
        double tanHalfFov, double aspect, int w, int h) {
        double vx = ex - cam.x();
        double vy = ey - cam.y();
        double vz = ez - cam.z();
        double z = vx * fx + vy * fy + vz * fz;
        if (z <= 0.1 || z > MAX_DIST) {
            return null;
        }
        double x = vx * rx + vy * ry + vz * rz;
        double y = vx * ux + vy * uy + vz * uz;
        double nx, ny;
        if (ortho) {
            nx = x / halfW;
            ny = y / halfH;
        } else {
            nx = x / (z * tanHalfFov * aspect);
            ny = y / (z * tanHalfFov);
        }
        if (nx < -1.0 || nx > 1.0 || ny < -1.0 || ny > 1.0) {
            return null;
        }
        return new double[] { (nx + 1.0) * 0.5 * w, (1.0 - ny) * 0.5 * h, z };
    }

    private static int traceRay(double ox, double oy, double oz, double dx, double dy, double dz, int minX, int minY,
        int minZ, double maxX, double maxY, double maxZ, int sx, int sy, int sz, int[] cells, int[] paletteColors,
        boolean[] paletteSolid, boolean[] paletteTranslucent, int bg, float[] depthBuf, int bufIdx) {
        // 先做射线与场景包围盒求交
        double tMin = 0.0;
        double tMax = MAX_DIST;
        double[] tBounds = { tMin, tMax };
        if (!slab(ox, dx, minX, maxX, tBounds)
            || !slab(oy, dy, minY, maxY, tBounds)
            || !slab(oz, dz, minZ, maxZ, tBounds)) {
            return bg;
        }
        double t = Math.max(0.0, tBounds[0] + 1e-4);
        double endT = tBounds[1];
        if (t > endT) {
            return bg;
        }

        double px = ox + dx * t;
        double py = oy + dy * t;
        double pz = oz + dz * t;
        int ix = Math.max(minX, Math.min(minX + sx - 1, (int) Math.floor(px)));
        int iy = Math.max(minY, Math.min(minY + sy - 1, (int) Math.floor(py)));
        int iz = Math.max(minZ, Math.min(minZ + sz - 1, (int) Math.floor(pz)));

        int stepX = dx > 0 ? 1 : dx < 0 ? -1 : 0;
        int stepY = dy > 0 ? 1 : dy < 0 ? -1 : 0;
        int stepZ = dz > 0 ? 1 : dz < 0 ? -1 : 0;

        double tDeltaX = stepX == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / dx);
        double tDeltaY = stepY == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / dy);
        double tDeltaZ = stepZ == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / dz);

        double tMaxX = stepX > 0 ? (ix + 1 - ox) / dx : stepX < 0 ? (ix - ox) / dx : Double.POSITIVE_INFINITY;
        double tMaxY = stepY > 0 ? (iy + 1 - oy) / dy : stepY < 0 ? (iy - oy) / dy : Double.POSITIVE_INFINITY;
        double tMaxZ = stepZ > 0 ? (iz + 1 - oz) / dz : stepZ < 0 ? (iz - oz) / dz : Double.POSITIVE_INFINITY;

        // 入口法线按起点最接近哪个面估算
        float shade = 1.0f;
        float accA = 0f, accR = 0f, accG = 0f, accB = 0f;
        int maxSteps = sx + sy + sz + 8;

        for (int step = 0; step < maxSteps; step++) {
            int lx = ix - minX;
            int ly = iy - minY;
            int lz = iz - minZ;
            if (lx < 0 || ly < 0 || lz < 0 || lx >= sx || ly >= sy || lz >= sz) {
                break;
            }
            int palIdx = cells[(ly * sz + lz) * sx + lx];
            if (paletteSolid[palIdx]) {
                int argb = paletteColors[palIdx];
                float r = ((argb >>> 16) & 0xFF) * shade;
                float g = ((argb >>> 8) & 0xFF) * shade;
                float b = (argb & 0xFF) * shade;
                if (!paletteTranslucent[palIdx]) {
                    if (accA <= 0f) {
                        depthBuf[bufIdx] = (float) t;
                    }
                    float rem = 1f - accA;
                    accR += r * rem;
                    accG += g * rem;
                    accB += b * rem;
                    accA = 1f;
                    break;
                } else {
                    float a = ((argb >>> 24) & 0xFF) / 255f;
                    if (accA <= 0f) {
                        depthBuf[bufIdx] = (float) t;
                    }
                    float contrib = (1f - accA) * a;
                    accR += r * contrib;
                    accG += g * contrib;
                    accB += b * contrib;
                    accA += contrib;
                    if (accA >= 0.96f) {
                        break;
                    }
                }
            }
            if (tMaxX < tMaxY && tMaxX < tMaxZ) {
                ix += stepX;
                t = tMaxX;
                tMaxX += tDeltaX;
                shade = 0.85f;
            } else if (tMaxY < tMaxZ) {
                iy += stepY;
                t = tMaxY;
                tMaxY += tDeltaY;
                shade = stepY < 0 ? 1.0f : 0.60f;
            } else {
                iz += stepZ;
                t = tMaxZ;
                tMaxZ += tDeltaZ;
                shade = 0.72f;
            }
            if (t > endT) {
                break;
            }
        }

        if (accA <= 0f) {
            return bg;
        }
        float rem = 1f - accA;
        int br = (bg >>> 16) & 0xFF;
        int bgg = (bg >>> 8) & 0xFF;
        int bb = bg & 0xFF;
        int fr = Math.max(0, Math.min(255, Math.round(accR + br * rem)));
        int fg = Math.max(0, Math.min(255, Math.round(accG + bgg * rem)));
        int fb = Math.max(0, Math.min(255, Math.round(accB + bb * rem)));
        return 0xFF000000 | (fr << 16) | (fg << 8) | fb;
    }

    private static boolean slab(double o, double d, double min, double max, double[] bounds) {
        if (Math.abs(d) < 1e-8) {
            return o >= min && o <= max;
        }
        double t1 = (min - o) / d;
        double t2 = (max - o) / d;
        if (t1 > t2) {
            double tmp = t1;
            t1 = t2;
            t2 = tmp;
        }
        bounds[0] = Math.max(bounds[0], t1);
        bounds[1] = Math.min(bounds[1], t2);
        return bounds[0] <= bounds[1];
    }

    private static Optional<Vec3d> otherCentre(Scene scene) {
        return switch (scene.focus()) {
            case Scene.Focus.None none -> Optional.empty();
            case Scene.Focus.OnCell cell -> Optional.of(new Vec3d(cell.pos().x() + 0.5, cell.pos().y() + 0.5,
                cell.pos().z() + 0.5));
            case Scene.Focus.OnEntity target -> {
                if (target.entityId() == scene.her().entityId()) {
                    yield Optional.empty();
                }
                for (Scene.EntityEntry e : scene.entities()) {
                    if (e.id().endsWith("@" + target.entityId())) {
                        yield Optional.of(new Vec3d(e.x(), e.y() + 0.9, e.z()));
                    }
                }
                yield Optional.empty();
            }
        };
    }

    private static boolean isAir(String id) {
        return id == null || id.isEmpty() || "minecraft:air".equals(id) || "air".equals(id);
    }

    private static int colorForBlock(String id, int meta) {
        String lower = id.toLowerCase(Locale.ROOT);
        if (lower.contains("water")) {
            return 0x993474D4;
        }
        if (lower.contains("glass")) {
            return 0x80BFE6F2;
        }
        if (lower.contains("lava")) {
            return 0xFFEB6B1A;
        }
        if (lower.contains("grass")) {
            return 0xFF5FA33E;
        }
        if (lower.contains("leaves") || lower.contains("foliage")) {
            return 0xFF3E7A30;
        }
        if (lower.contains("dirt") || lower.contains("soil") || lower.contains("farmland")) {
            return 0xFF866043;
        }
        if (lower.contains("log") || lower.contains("wood") || lower.contains("plank")) {
            return 0xFFA27C4E;
        }
        if (lower.contains("sand")) {
            return 0xFFDCD3A0;
        }
        if (lower.contains("gravel")) {
            return 0xFF8A8684;
        }
        if (lower.contains("diamond")) {
            return 0xFF5CE1D6;
        }
        if (lower.contains("gold")) {
            return 0xFFF2C94C;
        }
        if (lower.contains("iron")) {
            return 0xFFD0C4B8;
        }
        if (lower.contains("ore")) {
            return 0xFF7D7B78;
        }
        if (lower.contains("obsidian")) {
            return 0xFF2B213A;
        }
        if (lower.contains("snow") || lower.contains("quartz")) {
            return 0xFFEDEFF2;
        }
        if (lower.contains("ice")) {
            return 0xBB8FC2F5;
        }
        if (lower.contains("brick")) {
            return 0xFF9C5446;
        }
        if (lower.contains("chest") || lower.contains("barrel")) {
            return 0xFFB07F3B;
        }
        if (lower.contains("furnace")) {
            return 0xFF6B6B6B;
        }
        if (lower.contains("cobble") || lower.contains("stone")) {
            return 0xFF858585;
        }
        try {
            Block b = Block.getBlockFromName(id);
            if (b != null) {
                MapColor mc = b.getMapColor(meta);
                if (mc != null && mc.colorValue != 0) {
                    return 0xFF000000 | mc.colorValue;
                }
            }
        } catch (Throwable ignored) {
            // 无头环境忽略未初始化的 Minecraft 注册表
        }
        int hash = id.hashCode();
        int r = 90 + ((hash >>> 16) & 0x7F);
        int g = 90 + ((hash >>> 8) & 0x7F);
        int b = 90 + (hash & 0x7F);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private static byte[] toPng(BufferedImage img) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ImageIO.write(img, "png", out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
