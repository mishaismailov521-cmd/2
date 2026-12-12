package com.paidhouse.client;

import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.util.math.MatrixStack;

public final class Gfx {
    public static void frame(DrawContext c, int x, int y, int w, int h, int bg, int border) {
        c.fill(x, y, x + w, y + h, border);
        c.fill(x + 1, y + 1, x + w - 1, y + h - 1, bg);
    }

    public static int lerp(int a, int b, float t) {
        t = Math.max(0f, Math.min(1f, t));
        int aa = (int) (((a >>> 24) & 255) * (1 - t) + ((b >>> 24) & 255) * t);
        int ar = (int) (((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
        int ag = (int) (((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
        int ab = (int) ((a & 255) * (1 - t) + (b & 255) * t);
        return (aa << 24) | (ar << 16) | (ag << 8) | ab;
    }

    public static int alpha(int rgb, int a) {
        return (Math.max(5, Math.min(255, a)) << 24) | (rgb & 0xFFFFFF);
    }

    public static void text(DrawContext c, TextRenderer tr, String s, float x, float y, float scale, int color, boolean shadow) {
        MatrixStack m = c.getMatrices();
        m.push();
        m.translate(x, y, 0);
        m.scale(scale, scale, 1f);
        c.drawText(tr, s, 0, 0, color, shadow);
        m.pop();
    }

    public static void centered(DrawContext c, TextRenderer tr, String s, float cx, float y, float scale, int color) {
        text(c, tr, s, cx - tr.getWidth(s) * scale / 2f, y, scale, color, true);
    }

    private Gfx() {}
}
