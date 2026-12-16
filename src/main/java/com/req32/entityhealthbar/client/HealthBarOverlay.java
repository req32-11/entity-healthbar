package com.req32.entityhealthbar.client;

import com.req32.entityhealthbar.HealthBarsMod;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.DeltaTracker;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Renders floating health bars above every visible living entity.
 *
 * <p>The bars are pure HUD geometry: each entity's head anchor is projected from world space onto
 * the screen with the camera transform + perspective parameters, then drawn with {@link GuiGraphics}.
 * This never touches the 3D pose stack, so it is immune to modded pipelines (Sodium / Iris / shaders).
 */
@EventBusSubscriber(modid = HealthBarsMod.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class HealthBarOverlay {

    private static final ResourceLocation LAYER_ID =
            ResourceLocation.fromNamespaceAndPath(HealthBarsMod.MODID, "health_bars");

    /** Render distance for bars, in blocks. Beyond this the bar is not drawn at all. */
    private static final double MAX_DISTANCE = 40.0D;
    /** Bars narrower than this many pixels are dropped as unreadable specks. */
    private static final int MIN_BAR_WIDTH = 16;
    /** Hard cap so a crowded farm cannot flood the screen. */
    private static final int MAX_BARS = 64;

    private static final int COLOR_GREEN = 0xFF3FC24A;
    private static final int COLOR_AMBER = 0xFFE0A32A;
    private static final int COLOR_RED = 0xFFE24A3A;
    private static final int COLOR_BORDER = 0xFF101010;
    private static final int COLOR_SLOT = 0xFF2A2A2A;
    private static final int COLOR_HIGHLIGHT = 0x66FFFFFF;
    private static final int COLOR_TEXT = 0xFFF2F2F2;
    private static final int COLOR_TICK = 0x40FFFFFF;

    private HealthBarOverlay() {}

    @SubscribeEvent
    public static void registerLayers(RegisterGuiLayersEvent event) {
        event.registerAboveAll(LAYER_ID, HealthBarOverlay::render);
    }

    private static void render(GuiGraphics graphics, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.options.hideGui) {
            return;
        }
        float partialTick = delta.getGameTimeDeltaPartialTick(false);
        Camera camera = mc.gameRenderer.getMainCamera();
        Vec3 camPos = camera.getPosition();
        Quaternionf camRot = camera.rotation();

        double fov = mc.options.fov().get().doubleValue();
        double tanHalfY = Math.tan(Math.toRadians(fov) * 0.5D);
        int screenW = graphics.guiWidth();
        int screenH = graphics.guiHeight();
        double tanHalfX = tanHalfY * (screenW / (double) screenH);

        List<Bar> bars = new ArrayList<>();
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity living)) {
                continue;
            }
            if (living == mc.player || living.isRemoved() || living.isInvisible() || living.isDeadOrDying()) {
                continue;
            }
            double dx = living.getX() - camPos.x;
            double dy = living.getY() - camPos.y;
            double dz = living.getZ() - camPos.z;
            double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (distance > MAX_DISTANCE || distance < 0.5D) {
                continue;
            }

            // Anchor: just above the top of the entity's bounding box.
            double anchorUp = living.getBbHeight() + 0.55D;
            Vector3f view = camRot.transform(
                    new Vector3f((float) dx, (float) (dy + anchorUp), (float) dz));
            double depth = -view.z();
            if (depth < 0.2D) {
                continue; // behind the camera or right on the near plane
            }

            double sx = ((view.x() / depth) / tanHalfX * 0.5D + 0.5D) * screenW;
            double sy = (0.5D - (view.y() / depth) / tanHalfY * 0.5D) * screenH;
            if (sx < -120 || sx > screenW + 120 || sy < -120 || sy > screenH + 120) {
                continue;
            }

            float hp = living.getHealth();
            float maxHp = Math.max(1.0F, living.getMaxHealth());
            double scale = Mth.clamp(6.0D / distance, 0.45D, 1.15D);
            int barW = Mth.clamp((int) Math.round(58 * scale), 22, 92);
            if (barW < MIN_BAR_WIDTH) {
                continue;
            }
            int barH = Mth.clamp(barW / 8, 4, 11);
            bars.add(new Bar((int) Math.round(sx), (int) Math.round(sy), depth, barW, barH,
                    Mth.clamp(hp / maxHp, 0.0F, 1.0F), hp, maxHp));
        }

        if (bars.isEmpty()) {
            return;
        }
        // Draw far ones first so close ones stack on top.
        bars.sort(Comparator.comparingDouble((Bar b) -> b.depth).reversed());
        int drawn = 0;
        for (Bar bar : bars) {
            if (drawn++ >= MAX_BARS) {
                break;
            }
            bar.draw(graphics);
        }
    }

    private record Bar(int cx, int bottom, double depth, int width, int height, float ratio,
                       float hp, float maxHp) {

        void draw(GuiGraphics g) {
            int halfW = width / 2;
            int left = cx - halfW;
            int right = left + width;
            int top = bottom - height;
            int bottomEdge = bottom;

            // Frame.
            g.fill(left - 1, top - 1, right + 1, bottomEdge + 1, COLOR_BORDER);
            // Empty slot.
            g.fill(left, top, right, bottomEdge, COLOR_SLOT);
            // Filled portion.
            int filled = (int) Math.round(width * ratio);
            if (filled > 0) {
                int color = ratio > 0.6F ? COLOR_GREEN : (ratio > 0.3F ? COLOR_AMBER : COLOR_RED);
                g.fill(left, top, left + filled, bottomEdge, color);
                // Top highlight for a slightly glassy look.
                g.fill(left, top, left + filled, top + Math.max(1, height / 4), COLOR_HIGHLIGHT);
            }
            // Quarter ticks.
            if (width >= 32) {
                for (int i = 1; i < 4; i++) {
                    int x = left + width * i / 4;
                    g.fill(x, top, x + 1, bottomEdge, COLOR_TICK);
                }
            }
            // Numbers underneath.
            if (width >= 34) {
                String label = String.format("%.0f/%.0f", hp, maxHp);
                Font font = Minecraft.getInstance().font;
                int textW = font.width(label);
                g.drawString(font, label, cx - textW / 2, bottomEdge + 2, COLOR_TEXT, true);
            }
        }
    }
}
