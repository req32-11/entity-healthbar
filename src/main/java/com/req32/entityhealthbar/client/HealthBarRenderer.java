package com.req32.entityhealthbar.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.req32.entityhealthbar.HealthBarsMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import org.joml.Quaternionf;

/**
 * Draws a floating health bar above every living entity.
 *
 * <p>Style: a thin dark frame with a soft track inside, filled green / amber / red
 * depending on how much health is left, a faint highlight strip along the top of
 * the fill, and the exact {@code current/max} numbers underneath in small text.</p>
 */
@EventBusSubscriber(modid = HealthBarsMod.MODID, value = Dist.CLIENT)
public final class HealthBarRenderer {

    private static final double MAX_DISTANCE = 48.0D;
    private static final double MAX_DISTANCE_SQR = MAX_DISTANCE * MAX_DISTANCE;

    /** Same magnitude as the vanilla name tag scale, so bars read at a similar size. */
    private static final float SCALE = 0.025F;

    private static final int BAR_WIDTH = 54;
    private static final int BAR_HEIGHT = 7;
    private static final int HALF_WIDTH = BAR_WIDTH / 2;

    private static final int COLOR_FRAME = 0xF0111418;
    private static final int COLOR_TRACK = 0xC01C2026;
    private static final int COLOR_HIGHLIGHT = 0x40FFFFFF;
    private static final int COLOR_TEXT = 0xE0F2F6FA;

    private static final int COLOR_HEALTHY = 0xFF3FCB5A;
    private static final int COLOR_WARN = 0xFFE0B33C;
    private static final int COLOR_CRITICAL = 0xFFE04A4A;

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
        if (minecraft.player.distanceToSqr(entity) > MAX_DISTANCE_SQR) {
            return;
        }

        float maxHealth = entity.getMaxHealth();
        if (maxHealth <= 0.0F) {
            return;
        }
        float health = Math.max(0.0F, entity.getHealth());
        float ratio = Math.min(1.0F, health / maxHealth);

        PoseStack pose = event.getPoseStack();
        pose.pushPose();

        // Sit just above the entity's hitbox, then face the camera.
        pose.translate(0.0D, entity.getBbHeight() + 0.45D, 0.0D);
        Quaternionf cameraRotation = minecraft.gameRenderer.getMainCamera().rotation();
        pose.mulPose(cameraRotation);
        pose.scale(-SCALE, -SCALE, SCALE);

        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        GuiGraphics graphics = new GuiGraphics(minecraft, buffers);
        drawBar(graphics, minecraft, ratio, health, maxHealth);
        buffers.endBatch(RenderType.gui());

        pose.popPose();
    }

    private static void drawBar(GuiGraphics graphics, Minecraft minecraft, float ratio, float health, float maxHealth) {
        int left = -HALF_WIDTH;
        int right = left + BAR_WIDTH;

        // Frame, then the recessed track.
        graphics.fill(left, 0, right, BAR_HEIGHT, COLOR_FRAME);
        graphics.fill(left + 1, 1, right - 1, BAR_HEIGHT - 1, COLOR_TRACK);

        int innerWidth = BAR_WIDTH - 2;
        int filled = (int) Math.round(innerWidth * ratio);
        int color = ratio > 0.6F ? COLOR_HEALTHY : ratio > 0.3F ? COLOR_WARN : COLOR_CRITICAL;

        if (filled > 0) {
            graphics.fill(left + 1, 1, left + 1 + filled, BAR_HEIGHT - 1, color);
            // One-pixel highlight along the top of the fill for a bit of depth.
            graphics.fill(left + 1, 1, left + 1 + filled, 2, COLOR_HIGHLIGHT);
        }

        // Faint tick mark at the exact centre so you can eyeball "half health".
        graphics.fill(-1, 1, 0, BAR_HEIGHT - 1, COLOR_HIGHLIGHT);

        String text = Integer.toString((int) Math.ceil(health)) + "/" + Integer.toString((int) Math.ceil(maxHealth));
        int textWidth = minecraft.font.width(text);
        graphics.drawString(minecraft.font, text, -textWidth / 2, BAR_HEIGHT + 2, COLOR_TEXT, false);
    }
}
