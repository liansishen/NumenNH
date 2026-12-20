package com.liansishen.numen.plugins.minecraft.debug.client;

import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.AxisAlignedBB;

import org.lwjgl.opengl.GL11;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.client.ClientMc;
import com.liansishen.numen.plugins.minecraft.debug.PathDebugPayload;

/**
 * 1.7.10 客户端寻路调试覆盖层（仅在 {@code ClientProxy} 中调用）。
 */
public final class PathDebugRenderer {

    private static final float[] RED = { 1.0f, 0.15f, 0.15f };
    private static final float[] MAGENTA = { 1.0f, 0.25f, 1.0f };
    private static final float[] BLUE = { 0.25f, 0.45f, 1.0f };
    private static final float[] GREEN = { 0.15f, 1.0f, 0.15f };

    private PathDebugRenderer() {}

    public static void render(float partialTicks) {
        List<PathDebugPayload> snapshots = PathDebugState.live();
        if (snapshots.isEmpty()) {
            return;
        }
        Minecraft mc = ClientMc.mc();
        if (mc == null || mc.theWorld == null) {
            return;
        }
        EntityLivingBase view = mc.renderViewEntity;
        if (view == null) {
            return;
        }
        double camX = view.lastTickPosX + (view.posX - view.lastTickPosX) * partialTicks;
        double camY = view.lastTickPosY + (view.posY - view.lastTickPosY) * partialTicks;
        double camZ = view.lastTickPosZ + (view.posZ - view.lastTickPosZ) * partialTicks;

        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_LINE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);
        GL11.glPushMatrix();
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glEnable(GL11.GL_BLEND);
        OpenGlHelper.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, 1, 0);
        GL11.glDepthMask(false);
        GL11.glLineWidth(2.0f);

        for (PathDebugPayload p : snapshots) {
            drawPolyline(p.currentPath(), RED, camX, camY, camZ);
            drawPolyline(p.nextPath(), MAGENTA, camX, camY, camZ);
            drawPolyline(p.bestPath(), BLUE, camX, camY, camZ);
            for (long packed : p.toBreak()) {
                drawBox(packed, RED, camX, camY, camZ);
            }
            for (long packed : p.toPlace()) {
                drawBox(packed, GREEN, camX, camY, camZ);
            }
            for (long packed : p.toWalkInto()) {
                drawBox(packed, MAGENTA, camX, camY, camZ);
            }
            for (long packed : p.goalBoxes()) {
                drawBox(packed, GREEN, camX, camY, camZ);
            }
            for (long packed : p.goalColumns()) {
                BlockPos pos = BlockPos.of(packed);
                drawSegment(
                    pos.x() + 0.5 - camX, 0 - camY, pos.z() + 0.5 - camZ,
                    pos.x() + 0.5 - camX, 256 - camY, pos.z() + 0.5 - camZ,
                    GREEN);
            }
        }

        GL11.glPopMatrix();
        GL11.glPopAttrib();
    }

    private static void drawPolyline(List<Long> packedPositions, float[] color, double camX, double camY, double camZ) {
        if (packedPositions.size() < 2) {
            return;
        }
        GL11.glColor4f(color[0], color[1], color[2], 0.9f);
        Tessellator t = Tessellator.instance;
        t.startDrawing(GL11.GL_LINES);
        for (int i = 0; i + 1 < packedPositions.size(); i++) {
            BlockPos a = BlockPos.of(packedPositions.get(i));
            BlockPos b = BlockPos.of(packedPositions.get(i + 1));
            t.addVertex(a.x() + 0.5 - camX, a.y() + 0.5 - camY, a.z() + 0.5 - camZ);
            t.addVertex(b.x() + 0.5 - camX, b.y() + 0.5 - camY, b.z() + 0.5 - camZ);
        }
        t.draw();
    }

    private static void drawSegment(double x1, double y1, double z1, double x2, double y2, double z2, float[] color) {
        GL11.glColor4f(color[0], color[1], color[2], 0.9f);
        Tessellator t = Tessellator.instance;
        t.startDrawing(GL11.GL_LINES);
        t.addVertex(x1, y1, z1);
        t.addVertex(x2, y2, z2);
        t.draw();
    }

    private static void drawBox(long packed, float[] color, double camX, double camY, double camZ) {
        BlockPos pos = BlockPos.of(packed);
        GL11.glColor4f(color[0], color[1], color[2], 0.9f);
        AxisAlignedBB box = AxisAlignedBB.getBoundingBox(
            pos.x() + 0.02 - camX, pos.y() + 0.02 - camY, pos.z() + 0.02 - camZ,
            pos.x() + 0.98 - camX, pos.y() + 0.98 - camY, pos.z() + 0.98 - camZ);
        RenderGlobal.drawOutlinedBoundingBox(box, -1);
    }
}
