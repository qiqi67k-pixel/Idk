package com.donuttracker;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.util.math.MathHelper;

/** Draws the custom text overlays on the in-game HUD. */
public final class HudRenderer {
    private HudRenderer() {}

    public static void render(DrawContext ctx, RenderTickCounter tickCounter) {
        MinecraftClient mc = MinecraftClient.getInstance();
        Config cfg = Config.INSTANCE;
        if (!cfg.hudEnabled || mc.options.hudHidden || mc.player == null) return;
        if (mc.currentScreen instanceof EditHudScreen) return; // the editor draws them itself

        for (Config.HudText t : cfg.texts) {
            if (t.visible) draw(ctx, mc.textRenderer, t);
        }
    }

    /** The colour a text is drawn in right now (rainbow / profit colouring / fixed). */
    public static int colorOf(Config.HudText t) {
        if (t.rainbow) {
            return MathHelper.hsvToRgb((System.currentTimeMillis() % 4000L) / 4000f, 0.85f, 1.0f);
        }
        if (t.profitColor) return Tracker.profitColor(t.text);
        return t.color;
    }

    public static void draw(DrawContext ctx, TextRenderer tr, Config.HudText t) {
        String s = Tracker.fill(t.text);
        int color = colorOf(t) | 0xFF000000;
        var m = ctx.getMatrices(); // 2D matrix stack since 1.21.6
        m.pushMatrix();
        m.translate((float) t.x, (float) t.y);
        m.scale(t.scale, t.scale);
        if (t.background) {
            ctx.fill(-2, -2, tr.getWidth(s) + 2, tr.fontHeight + 2, 0x90000000);
        }
        ctx.drawText(tr, s, 0, 0, color, t.shadow);
        m.popMatrix();
    }

    public static int width(TextRenderer tr, Config.HudText t) {
        return Math.max(4, Math.round(tr.getWidth(Tracker.fill(t.text)) * t.scale));
    }

    public static int height(TextRenderer tr, Config.HudText t) {
        return Math.max(4, Math.round(tr.fontHeight * t.scale));
    }
}
