package com.liansishen.numen.api.client.consent;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.AxisAlignedBB;

import org.lwjgl.opengl.GL11;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.client.ClientMc;
import com.liansishen.numen.api.network.payload.ConsentRequestPayload;

/**
 * 1.7.10 世界空间征询轮廓渲染（由 {@code RenderWorldLastEvent} 调用）。
 */
public final class ConsentOutlines {

    private static final float R = 1.0f;
    private static final float G = 0.72f;
    private static final float B = 0.1f;

    private ConsentOutlines() {}

    public static void render(float partialTicks) {
        Minecraft mc = ClientMc.mc();
        if (mc == null || mc.theWorld == null || ConsentCards.all().isEmpty()) {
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
        GL11.glColor4f(R, G, B, 1.0f);

        for (ConsentCards.Card card : ConsentCards.all()) {
            ConsentRequestPayload request = card.request();
            for (long packed : request.blocks()) {
                BlockPos pos = BlockPos.of(packed);
                AxisAlignedBB box = AxisAlignedBB.getBoundingBox(
                    pos.x() - 0.01, pos.y() - 0.01, pos.z() - 0.01,
                    pos.x() + 1.01, pos.y() + 1.01, pos.z() + 1.01).offset(-camX, -camY, -camZ);
                RenderGlobal.drawOutlinedBoundingBox(box, -1);
            }
            for (int id : request.entities()) {
                Entity entity = mc.theWorld.getEntityByID(id);
                if (entity != null && entity.boundingBox != null) {
                    AxisAlignedBB box = entity.boundingBox.expand(0.05, 0.05, 0.05).offset(-camX, -camY, -camZ);
                    RenderGlobal.drawOutlinedBoundingBox(box, -1);
                }
            }
        }

        GL11.glPopMatrix();
        GL11.glPopAttrib();
    }
}
