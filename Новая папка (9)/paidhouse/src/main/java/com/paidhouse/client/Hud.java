package com.paidhouse.client;

import com.paidhouse.Fmt;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Деньги в правом верхнем углу: доллар в зелёной рамке + таблица лидеров + баннер челленджа. */
public final class Hud {
    private static long last = System.currentTimeMillis();

    public static void render(DrawContext ctx, float tickDelta) {
        MinecraftClient mc = MinecraftClient.getInstance();
        long now = System.currentTimeMillis();
        float dt = Math.min(0.1f, (now - last) / 1000f);
        last = now;

        // плавный счётчик денег
        double diff = ClientState.balance - ClientState.displayed;
        ClientState.displayed += diff * Math.min(1.0, dt * 7.0);
        if (Math.abs(diff) < 1) ClientState.displayed = ClientState.balance;

        if (mc.player == null || mc.options.hudHidden) return;
        if (ClientState.role == 0 && ClientState.board.isEmpty()) return;

        TextRenderer tr = mc.textRenderer;
        int sw = ctx.getScaledWindowWidth();
        int y = 6;
        int plateH = 26;

        if (ClientState.role == 1) {
            String txt = Fmt.money(Math.round(ClientState.displayed));
            float flash = Math.max(0f, (ClientState.flashUntil - now) / 700f);
            float scale = 1.4f + 0.25f * flash;
            int textW = (int) (tr.getWidth(Fmt.money(Math.max(ClientState.balance, Math.round(ClientState.displayed)))) * 1.4f);
            int plateW = Math.max(120, textW + 44);
            int x = sw - plateW - 6;

            int border = Gfx.lerp(0xFF3DDC57, ClientState.flashColor, flash);
            Gfx.frame(ctx, x, y, plateW, plateH, 0xE60B2A12, border);
            ctx.fill(x + 2, y + 2, x + plateW - 2, y + 3, 0x33FFFFFF);
            // значок доллара
            ctx.fill(x + 4, y + 4, x + 22, y + 22, 0xFF2FBF4A);
            ctx.fill(x + 4, y + 4, x + 22, y + 6, 0xFF7CF08F);
            Gfx.centered(ctx, tr, "$", x + 13, y + 6, 1.6f, 0xFFFFFFFF);
            int color = Gfx.lerp(0xFFFFFFFF, ClientState.flashColor, flash);
            Gfx.text(ctx, tr, txt, x + 28, y + (plateH - 8 * scale) / 2f + 1, scale, color, true);

            // всплывающие "+$5 000"
            ClientState.pops.removeIf(p -> now - p.born() > 1700);
            for (ClientState.Pop p : ClientState.pops) {
                float age = (now - p.born()) / 1700f;
                int px = x - tr.getWidth(p.text()) - 8;
                int py = y + 8 - (int) (age * 16);
                ctx.drawText(tr, p.text(), px, py, Gfx.alpha(p.color(), (int) (255 * (1 - age))), true);
            }
        } else if (ClientState.role == 2) {
            String t = "ВЕДУЩИЙ";
            int w = tr.getWidth(t) + 24;
            int x = sw - w - 6;
            Gfx.frame(ctx, x, y, w, 20, 0xE62A2208, 0xFFFFC83D);
            Gfx.centered(ctx, tr, t, x + w / 2f, y + 6, 1f, 0xFFFFD84A);
            plateH = 20;
        }

        // таблица лидеров
        List<ClientState.Row> rows = new ArrayList<>(ClientState.board);
        rows.sort(Comparator.comparingLong(ClientState.Row::money).reversed());
        int lbW = 150;
        int lx = sw - lbW - 6;
        int ly = y + plateH + 6;
        for (int i = 0; i < rows.size(); i++) {
            ClientState.Row r = rows.get(i);
            int ry = ly + i * 20;
            Gfx.frame(ctx, lx, ry, lbW, 18, 0x990B1410, 0xFF1F5A2E);
            ctx.drawText(tr, (i + 1) + ". " + tr.trimToWidth(r.name(), 62), lx + 4, ry + 2, 0xFFFFFFFF, true);
            String m = Fmt.money(r.money());
            ctx.drawText(tr, m, lx + lbW - 4 - tr.getWidth(m), ry + 2, 0xFF7CFF93, true);
            float ratio = ClientState.goal <= 0 ? 0 : Math.min(1f, r.money() / (float) ClientState.goal);
            ctx.fill(lx + 3, ry + 13, lx + lbW - 3, ry + 16, 0xFF123018);
            ctx.fill(lx + 3, ry + 13, lx + 3 + (int) ((lbW - 6) * ratio), ry + 16, 0xFF3DDC57);
        }

        // баннер челленджа
        if (!ClientState.challenge.isEmpty()) {
            String t = "ЧЕЛЛЕНДЖ: " + ClientState.challenge;
            int w = tr.getWidth(t) + 20;
            int x = (sw - w) / 2;
            float pulse = 0.5f + 0.5f * (float) Math.sin(now / 250.0);
            Gfx.frame(ctx, x, 8, w, 18, 0xE61E1604, Gfx.lerp(0xFF9A7A12, 0xFFFFD84A, pulse));
            Gfx.centered(ctx, tr, t, sw / 2f, 13, 1f, 0xFFFFE680);
        }
    }

    private Hud() {}
}
