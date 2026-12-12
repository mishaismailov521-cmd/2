package com.paidhouse.client;

import com.paidhouse.Fmt;
import com.paidhouse.Net;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Рулетка: лента клеток "0" / "x2", плавное торможение, конфетти при выигрыше. Шанс ровно 50/50 решает сервер. */
public class RouletteScreen extends Screen {
    private static final int CELL = 64;
    private static final long DURATION = 5000;
    private static final long LOCK = 5500;

    private long bet = 1000;
    private boolean spinning, revealed, win, waiting;
    private long waitUntil, startMs, revealAt, resultBet;
    private double offset = CELL * 0.5, startOffset, targetOffset;
    private long lastCell = Long.MIN_VALUE;
    private long lastFrame = System.currentTimeMillis();
    private final Random rnd = new Random();
    private final List<float[]> confetti = new ArrayList<>(); // x, y, vx, vy, color
    private ButtonWidget spinBtn;

    public RouletteScreen() {
        super(Text.literal("Рулетка"));
    }

    private void btn(int x, int y, int w, int h, String label, Runnable r) {
        addDrawableChild(ButtonWidget.builder(Text.literal(label), b -> r.run()).dimensions(x, y, w, h).build());
    }

    @Override
    protected void init() {
        int cx = width / 2;
        int by = height / 2 + 28;
        int x0 = cx - 158;
        btn(x0, by, 76, 20, "+100", () -> addBet(100));
        btn(x0 + 80, by, 76, 20, "+1 000", () -> addBet(1000));
        btn(x0 + 160, by, 76, 20, "+10 000", () -> addBet(10000));
        btn(x0 + 240, by, 76, 20, "+50 000", () -> addBet(50000));
        btn(cx - 159, by + 24, 102, 20, "×2", () -> bet = Math.min(ClientState.balance, bet * 2));
        btn(cx - 51, by + 24, 102, 20, "ВСЁ", () -> bet = ClientState.balance);
        btn(cx + 57, by + 24, 102, 20, "Сброс", () -> bet = 0);
        spinBtn = ButtonWidget.builder(Text.literal("КРУТИТЬ!"), b -> spin()).dimensions(cx - 100, by + 52, 200, 24).build();
        addDrawableChild(spinBtn);
    }

    private void addBet(long v) {
        bet = Math.min(ClientState.balance, bet + v);
    }

    private boolean canSpin() {
        long now = System.currentTimeMillis();
        return ClientState.running && ClientState.rouletteEnabled && bet > 0 && bet <= ClientState.balance
                && !waiting && (!spinning || now >= startMs + LOCK);
    }

    private void spin() {
        if (!canSpin()) return;
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeLong(bet);
        ClientPlayNetworking.send(Net.ROULETTE_BET, buf);
        waiting = true;
        waitUntil = System.currentTimeMillis() + 1500;
    }

    /** Результат пришёл с сервера — запускаем анимацию так, чтобы она остановилась на нужной клетке. */
    public void onResult(long b, boolean w) {
        waiting = false;
        resultBet = b;
        win = w;
        spinning = true;
        revealed = false;
        confetti.clear();
        startMs = System.currentTimeMillis();
        startOffset = offset;
        lastCell = Long.MIN_VALUE;
        long idx = (long) Math.floor(startOffset / CELL) + 28 + rnd.nextInt(9);
        if ((Math.floorMod(idx, 2L) == 1) != w) idx++;           // нечётные клетки = x2, чётные = 0
        targetOffset = idx * CELL + CELL / 2.0 + (rnd.nextDouble() - 0.5) * CELL * 0.7;
    }

    private void click(float pitch) {
        MinecraftClient.getInstance().getSoundManager().play(PositionedSoundInstance.master(SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, pitch, 0.35f));
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return !(spinning && !revealed);
    }

    @Override
    public void render(DrawContext ctx, int mx, int my, float delta) {
        long now = System.currentTimeMillis();
        float dt = Math.min(0.1f, (now - lastFrame) / 1000f);
        lastFrame = now;
        if (waiting && now > waitUntil) waiting = false;
        bet = Math.min(bet, ClientState.balance);

        renderBackground(ctx);
        TextRenderer tr = this.textRenderer;
        int ww = Math.min(width - 40, 400), wh = 72;
        int wx = (width - ww) / 2, wy = height / 2 - 80, cx = wx + ww / 2;

        // ---- анимация ----
        if (spinning && !revealed) {
            double t = Math.min(1.0, (now - startMs) / (double) DURATION);
            double e = 1 - Math.pow(1 - t, 4);
            offset = startOffset + (targetOffset - startOffset) * e;
            long cell = Math.floorDiv((long) Math.floor(offset), (long) CELL);
            if (cell != lastCell) {
                if (lastCell != Long.MIN_VALUE) click(0.8f + (float) (1 - t) * 0.8f);
                lastCell = cell;
            }
            if (t >= 1.0) {
                revealed = true;
                revealAt = now;
                if (win) {
                    for (int i = 0; i < 160; i++) {
                        double a = rnd.nextDouble() * Math.PI;
                        double sp = 120 + rnd.nextDouble() * 260;
                        int[] cols = {0xFFFFD84A, 0xFF3DDC57, 0xFF4FA3E0, 0xFFFF5555, 0xFFFFFFFF};
                        confetti.add(new float[]{cx, wy + wh / 2f, (float) (Math.cos(a) * sp), (float) (-Math.sin(a) * sp - 80), cols[rnd.nextInt(cols.length)]});
                    }
                    click(1.6f);
                } else {
                    MinecraftClient.getInstance().getSoundManager().play(PositionedSoundInstance.master(SoundEvents.ENTITY_VILLAGER_NO, 1f, 0.8f));
                }
            }
        } else if (!spinning) {
            offset += dt * 40;
        }

        // ---- заголовок ----
        Gfx.centered(ctx, tr, "РУЛЕТКА", width / 2f, 16, 2.2f, 0xFFFFD84A);
        Gfx.centered(ctx, tr, "Баланс: " + Fmt.money(Math.round(ClientState.displayed)), width / 2f, 40, 1.2f, 0xFF7CFF93);

        // ---- результат над лентой ----
        if (revealed) {
            float age = Math.min(1f, (now - revealAt) / 400f);
            float pulse = 1.6f + 0.5f * (1 - age) + 0.08f * (float) Math.sin(now / 120.0);
            if (win) {
                Gfx.centered(ctx, tr, "x2!  +" + Fmt.money(resultBet * 2), width / 2f, wy - 30, pulse, 0xFF4CFF6A);
            } else {
                float shake = (float) Math.sin(now / 35.0) * 3f * (1 - age);
                Gfx.centered(ctx, tr, "СГОРЕЛО  -" + Fmt.money(resultBet), width / 2f + shake, wy - 30, pulse, 0xFFFF5555);
            }
        } else if (spinning) {
            Gfx.centered(ctx, tr, "Крутится...", width / 2f, wy - 26, 1.4f, 0xFFFFFFFF);
        } else {
            Gfx.centered(ctx, tr, "Шанс 50% · 0 — ставка сгорает · x2 — ставка удваивается", width / 2f, wy - 22, 1f, 0xFFBBBBBB);
        }

        // ---- лента ----
        int border = revealed ? (win ? 0xFF3DDC57 : 0xFFE04040) : 0xFFFFD84A;
        if (revealed) border = Gfx.lerp(border, 0xFFFFFFFF, 0.5f + 0.5f * (float) Math.sin(now / 150.0));
        ctx.fill(wx - 3, wy - 3, wx + ww + 3, wy + wh + 3, border);
        ctx.fill(wx, wy, wx + ww, wy + wh, 0xFF0A0A0A);
        ctx.enableScissor(wx, wy, wx + ww, wy + wh);
        long first = (long) Math.floor((offset - ww / 2.0) / CELL);
        long lastI = (long) Math.floor((offset + ww / 2.0) / CELL);
        for (long i = first; i <= lastI; i++) {
            int x1 = (int) Math.round(cx + i * CELL - offset);
            boolean x2 = Math.floorMod(i, 2L) == 1;
            int col = x2 ? 0xFF1FA84A : 0xFFB3261E;
            ctx.fill(x1 + 2, wy + 4, x1 + CELL - 2, wy + wh - 4, col);
            ctx.fill(x1 + 2, wy + 4, x1 + CELL - 2, wy + 9, 0x33FFFFFF);
            Gfx.centered(ctx, tr, x2 ? "x2" : "0", x1 + CELL / 2f, wy + wh / 2f - 8, 2f, 0xFFFFFFFF);
        }
        for (int k = 0; k < 12; k++) {
            int a = (12 - k) * 14;
            int c = (Math.min(255, a) << 24) | 0x0A0A0A;
            ctx.fill(wx + k * 8, wy, wx + k * 8 + 8, wy + wh, c);
            ctx.fill(wx + ww - k * 8 - 8, wy, wx + ww - k * 8, wy + wh, c);
        }
        ctx.disableScissor();

        // указатель
        ctx.fill(cx - 1, wy - 6, cx + 1, wy + wh + 6, 0xFFFFD84A);
        for (int k = 0; k < 6; k++) ctx.fill(cx - 6 + k, wy - 10 + k, cx + 7 - k, wy - 9 + k, 0xFFFFD84A);

        // ---- ставка ----
        Gfx.centered(ctx, tr, "Ставка: " + Fmt.money(bet), width / 2f, wy + wh + 12, 1.5f, 0xFFFFFFFF);

        spinBtn.active = canSpin();

        // ---- конфетти ----
        for (float[] f : confetti) {
            f[0] += f[2] * dt;
            f[1] += f[3] * dt;
            f[3] += 420 * dt;
            if (f[1] < height) ctx.fill((int) f[0], (int) f[1], (int) f[0] + 4, (int) f[1] + 4, (int) f[4]);
        }
        confetti.removeIf(f -> f[1] > height + 10);

        super.render(ctx, mx, my, delta);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
