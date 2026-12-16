package com.req32.entityhealthbar.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.req32.entityhealthbar.HealthBarsMod;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Draws a floating health bar above every living entity.
 *
 * <p>Hooked on {@link RenderLivingEvent.Post}: the event fires right after
 * {@code LivingEntityRenderer#render} has popped its own pose, which is exactly the window where a
 * per-entity overlay can be drawn in the entity's frame. That frame also carries the entity's own
 * body rotation, so the inherited matrix is wiped and rebuilt from scratch as
 * {@code R(camera) * T(entityOffset - camera)}: rotate into view space first, then translate using
 * the world-space offset, then scale down to GUI pixel size. The result does not depend on where the
 * entity happens to be facing.</p>
 */
@EventBusSubscriber(modid = HealthBarsMod.MODID, value = Dist.CLIENT)
public final class HealthBarRenderer {

    private static final Logger LOGGER = LoggerFactory.getLogger("EHB");

    private static final double MAX_DISTANCE = 48.0D;
    private static final double MAX_DISTANCE_SQR = MAX_DISTANCE * MAX_DISTANCE;

    private static final float SCALE = 0.025F;

    private static final int BAR_WIDTH = 54;
    private static final int BAR_HEIGHT = 7;
    private static final int HALF_WIDTH = BAR_WIDTH / 2;
    private static final int TEXT_GAP = 10;

    private static final int COLOR_FRAME = 0xF0111418;
    private static final int COLOR_TRACK = 0xC01C2026;
    private static final int COLOR_HIGHLIGHT = 0x40FFFFFF;
    private static final int COLOR_TEXT = 0xE0F2F6FA;

    private static final int COLOR_HEALTHY = 0xFF3FCB5A;
    private static final int COLOR_WARN = 0xFFE0B33C;
    private static final int COLOR_CRITICAL = 0xFFE04A4A;

    /** Diagnostic output, printed for the first few bars only so the log stays readable. */
    private static int probeBudget = 3;

    private HealthBarRenderer() {
    }

    @SubscribeEvent
    public static void onRenderLivingPost(RenderLivingEvent.Post<?, ?> event) {
        Minecraft minecraft = Minecraft.getInstance();
        LivingEntity entity = event.getEntity();

        if (minecraft.player == null || entity == minecraft.player) {
            return;
        }
        if (!entity.isAlive() || entity.isInvisible()) {
            return;
        }
        if (entity instanceof Player player && player.isSpectator()) {
            return;
        }

        Camera camera = minecraft.gameRenderer.getMainCamera();
        Vec3 cameraPos = camera.getPosition();
        Vec3 entityPos = entity.getPosition(event.getPartialTick());
        double dx = entityPos.x - cameraPos.x;
        double dy = entityPos.y - cameraPos.y;
        double dz = entityPos.z - cameraPos.z;
        if (dx * dx + dy * dy + dz * dz > MAX_DISTANCE_SQR) {
            return;
        }

        float maxHealth = entity.getMaxHealth();
        if (maxHealth <= 0.0F) {
            return;
        }
        float health = Math.max(0.0F, entity.getHealth());
        float ratio = Math.min(1.0F, health / maxHealth);

        PoseStack pose = event.getPoseStack();
        if (probeBudget > 0) {
            Matrix4f inherited = new Matrix4f(pose.last().pose());
            LOGGER.info(String.format(
                    "stage-probe entity=%s h=%.2f pos=(%.1f, %.1f, %.1f) cam=(%.1f, %.1f, %.1f) off=(%.2f, %.2f, %.2f) inheritedDiag=[%.2f %.2f %.2f] inheritedTrans=[%.2f %.2f %.2f]",
                    entity.getType().toShortString(), entity.getBbHeight(),
                    entityPos.x, entityPos.y, entityPos.z,
                    cameraPos.x, cameraPos.y, cameraPos.z,
                    dx, dy, dz,
                    inherited.m00(), inherited.m11(), inherited.m22(),
                    inherited.m30(), inherited.m31(), inherited.m32()));
            probeBudget--;
        }

        Quaternionf cameraRotation = camera.rotation();

        pose.pushPose();
        // Wipe whatever transform the entity frame carried; rebuild it ourselves.
        pose.last().pose().identity();
        pose.mulPose(cameraRotation);
        pose.translate(dx, dy + entity.getBbHeight() + 0.55D, dz);
        pose.scale(SCALE, -SCALE, SCALE);

        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        GuiGraphics graphics = new GuiGraphics(minecraft, buffers);
        drawBar(graphics, minecraft, ratio, health, maxHealth);
        buffers.endBatch(RenderType.gui());

        pose.popPose();
    }

    private static void drawBar(GuiGraphics graphics, Minecraft minecraft, float ratio, float health, float maxHealth) {
        int left = -HALF_WIDTH;
        int right = left + BAR_WIDTH;
        int bottom = 0;
        int top = bottom - BAR_HEIGHT;

        graphics.fill(left, top, right, bottom, COLOR_FRAME);
        graphics.fill(left + 1, top + 1, right - 1, bottom - 1, COLOR_TRACK);

        int innerWidth = BAR_WIDTH - 2;
        int filled = (int) Math.round(innerWidth * ratio);
        int color = ratio > 0.6F ? COLOR_HEALTHY : ratio > 0.3F ? COLOR_WARN : COLOR_CRITICAL;

        if (filled > 0) {
            graphics.fill(left + 1, top + 1, left + 1 + filled, bottom - 1, color);
            graphics.fill(left + 1, top + 1, left + 1 + filled, top + 2, COLOR_HIGHLIGHT);
        }

        graphics.fill(-1, top + 1, 0, bottom - 1, COLOR_HIGHLIGHT);

        String text = Integer.toString((int) Math.ceil(health)) + "/" + Integer.toString((int) Math.ceil(maxHealth));
        int textWidth = minecraft.font.width(text);
        graphics.drawString(minecraft.font, text, -textWidth / 2, top - TEXT_GAP, COLOR_TEXT, false);
    }
}
