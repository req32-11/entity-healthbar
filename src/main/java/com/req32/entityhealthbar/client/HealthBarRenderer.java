package com.req32.entityhealthbar.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.req32.entityhealthbar.HealthBarsMod;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * Draws a floating health bar above every living entity.
 *
 * <p>The pose stack handed to {@link RenderLevelStageEvent.Stage#AFTER_ENTITIES} is already in
 * camera space: it carries the camera rotation and is translated so the camera sits at the origin,
 * which is exactly why entities rendered in it land on screen correctly. So we only translate by
 * {@code entityPos - cameraPos} and must <em>not</em> apply the camera rotation again - doing both
 * stacks two rotations and the quad ends up leaning towards the ground.</p>
 *
 * <p>In camera space +X is right and +Y is up, while {@link GuiGraphics} draws text with +Y
 * downwards, so the scale flips Y only (X stays positive so glyphs are not mirrored).</p>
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
    private static final int TEXT_GAP = 10;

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
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null) {
            return;
        }

        Camera camera = event.getCamera();
        Vec3 cameraPos = camera.getPosition();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        float partialTick = event.getPartialTick().getGameTimeDeltaTicks();

        for (Entity candidate : minecraft.level.entitiesForRendering()) {
            if (!(candidate instanceof LivingEntity entity)) {
                continue;
            }
            if (entity == minecraft.player || !entity.isAlive() || entity.isInvisible()) {
                continue;
            }
            if (entity instanceof Player player && player.isSpectator()) {
                continue;
            }

            Vec3 entityPos = entity.getPosition(partialTick);
            double dx = entityPos.x - cameraPos.x;
            double dy = entityPos.y - cameraPos.y;
            double dz = entityPos.z - cameraPos.z;
            if (dx * dx + dy * dy + dz * dz > MAX_DISTANCE_SQR) {
                continue;
            }

            float maxHealth = entity.getMaxHealth();
            if (maxHealth <= 0.0F) {
                continue;
            }
            float health = Math.max(0.0F, entity.getHealth());
            float ratio = Math.min(1.0F, health / maxHealth);

            pose.pushPose();
            // Anchor at the top of the hitbox; everything is drawn upwards from here.
            pose.translate(dx, dy + entity.getBbHeight() + 0.55D, dz);
            pose.scale(SCALE, -SCALE, SCALE);

            GuiGraphics graphics = new GuiGraphics(minecraft, buffers);
            drawBar(graphics, minecraft, ratio, health, maxHealth);
            buffers.endBatch(RenderType.gui());

            pose.popPose();
        }
    }

    private static void drawBar(GuiGraphics graphics, Minecraft minecraft, float ratio, float health, float maxHealth) {
        int left = -HALF_WIDTH;
        int right = left + BAR_WIDTH;
        int bottom = 0;
        int top = bottom - BAR_HEIGHT;

        // Frame, then the recessed track.
        graphics.fill(left, top, right, bottom, COLOR_FRAME);
        graphics.fill(left + 1, top + 1, right - 1, bottom - 1, COLOR_TRACK);

        int innerWidth = BAR_WIDTH - 2;
        int filled = (int) Math.round(innerWidth * ratio);
        int color = ratio > 0.6F ? COLOR_HEALTHY : ratio > 0.3F ? COLOR_WARN : COLOR_CRITICAL;

        if (filled > 0) {
            graphics.fill(left + 1, top + 1, left + 1 + filled, bottom - 1, color);
            // One-pixel highlight along the top of the fill for a bit of depth.
            graphics.fill(left + 1, top + 1, left + 1 + filled, top + 2, COLOR_HIGHLIGHT);
        }

        // Faint tick mark at the exact centre so you can eyeball "half health".
        graphics.fill(-1, top + 1, 0, bottom - 1, COLOR_HIGHLIGHT);

        String text = Integer.toString((int) Math.ceil(health)) + "/" + Integer.toString((int) Math.ceil(maxHealth));
        int textWidth = minecraft.font.width(text);
        // Negative Y is up after the flip, so the numbers sit just above the bar.
        graphics.drawString(minecraft.font, text, -textWidth / 2, top - TEXT_GAP, COLOR_TEXT, false);
    }
}
