package com.donuttracker;

import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/** Full-screen editor where you drag the text overlays to wherever you want them. */
public class EditHudScreen extends Screen {
    private final Screen parent;
    private int selected;
    private boolean dragging = false;
    private double offX, offY;

    public EditHudScreen(Screen parent, int selected) {
        super(Text.literal("Move overlays"));
        this.parent = parent;
        this.selected = selected;
    }

    private List<Config.HudText> texts() {
        return Config.INSTANCE.texts;
    }

    private Config.HudText sel() {
        List<Config.HudText> l = texts();
        return selected >= 0 && selected < l.size() ? l.get(selected) : null;
    }

    @Override
    public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
        // No blur: we want to see exactly where things sit on the real HUD.
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        ctx.fill(0, 0, width, height, 0x55000000);
        // centre guide lines
        ctx.fill(width / 2, 0, width / 2 + 1, height, 0x33FFFFFF);
        ctx.fill(0, height / 2, width, height / 2 + 1, 0x33FFFFFF);

        List<Config.HudText> list = texts();
        for (int i = 0; i < list.size(); i++) {
            Config.HudText t = list.get(i);
            HudRenderer.draw(ctx, textRenderer, t);
            int w = HudRenderer.width(textRenderer, t);
            int h = HudRenderer.height(textRenderer, t);
            int col = i == selected ? 0xFFFFFF55 : t.visible ? 0x88FFFFFF : 0x44FFFFFF;
            outline(ctx, t.x - 3, t.y - 3, t.x + w + 3, t.y + h + 3, col);
            if (!t.visible) {
                ctx.drawText(textRenderer, "(hidden)", t.x, t.y + h + 5, 0xFF888888, false);
            }
        }

        center(ctx, "Drag a text to move it", height - 38, 0xFFFFFFFF);
        center(ctx, "Arrow keys nudge (Shift = 10px)   Scroll = resize   Esc = done", height - 26, 0xFFBBBBBB);
        super.render(ctx, mouseX, mouseY, delta);
    }

    private void center(DrawContext ctx, String s, int y, int color) {
        ctx.drawText(textRenderer, s, (width - textRenderer.getWidth(s)) / 2, y, color, true);
    }

    private static void outline(DrawContext ctx, int x1, int y1, int x2, int y2, int color) {
        ctx.fill(x1, y1, x2, y1 + 1, color);
        ctx.fill(x1, y2 - 1, x2, y2, color);
        ctx.fill(x1, y1, x1 + 1, y2, color);
        ctx.fill(x2 - 1, y1, x2, y2, color);
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        double mx = click.x();
        double my = click.y();
        if (click.button() == 0) {
            List<Config.HudText> list = texts();
            for (int i = list.size() - 1; i >= 0; i--) { // topmost first
                Config.HudText t = list.get(i);
                int w = HudRenderer.width(textRenderer, t);
                int h = HudRenderer.height(textRenderer, t);
                if (mx >= t.x - 4 && mx <= t.x + w + 4 && my >= t.y - 4 && my <= t.y + h + 4) {
                    selected = i;
                    dragging = true;
                    offX = mx - t.x;
                    offY = my - t.y;
                    return true;
                }
            }
        }
        return super.mouseClicked(click, doubled);
    }

    @Override
    public boolean mouseDragged(Click click, double offsetX, double offsetY) {
        Config.HudText t = sel();
        if (dragging && t != null) {
            t.x = clamp((int) Math.round(click.x() - offX), 0, Math.max(0, width - 8));
            t.y = clamp((int) Math.round(click.y() - offY), 0, Math.max(0, height - 8));
            return true;
        }
        return super.mouseDragged(click, offsetX, offsetY);
    }

    @Override
    public boolean mouseReleased(Click click) {
        if (dragging) {
            dragging = false;
            Config.save();
            return true;
        }
        return super.mouseReleased(click);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
        Config.HudText t = sel();
        if (t != null && vertical != 0) {
            float s = t.scale + (vertical > 0 ? 0.1f : -0.1f);
            t.scale = Math.max(0.5f, Math.min(5.0f, Math.round(s * 10f) / 10f));
            return true;
        }
        return super.mouseScrolled(mx, my, horizontal, vertical);
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        Config.HudText t = sel();
        if (t != null) {
            int step = (input.modifiers() & GLFW.GLFW_MOD_SHIFT) != 0 ? 10 : 1;
            switch (input.key()) {
                case GLFW.GLFW_KEY_LEFT -> { t.x = clamp(t.x - step, 0, width); return true; }
                case GLFW.GLFW_KEY_RIGHT -> { t.x = clamp(t.x + step, 0, width); return true; }
                case GLFW.GLFW_KEY_UP -> { t.y = clamp(t.y - step, 0, height); return true; }
                case GLFW.GLFW_KEY_DOWN -> { t.y = clamp(t.y + step, 0, height); return true; }
                default -> { }
            }
        }
        return super.keyPressed(input);
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    @Override
    public void removed() {
        Config.save();
    }

    @Override
    public void close() {
        client.setScreen(parent);
    }
}
