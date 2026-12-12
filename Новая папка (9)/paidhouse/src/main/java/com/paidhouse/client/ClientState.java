package com.paidhouse.client;

import com.paidhouse.Fmt;

import java.util.ArrayList;
import java.util.List;

public final class ClientState {
    public record Row(String name, long money) {}
    public record Pop(String text, int color, long born) {}

    public static int role;               // 0 зритель, 1 участник, 2 ведущий
    public static boolean running, shopEnabled = true, rouletteEnabled = true;
    public static long goal = 1_000_000L;
    public static long balance;
    public static double displayed;
    public static long lastBalance = -1;
    public static String challenge = "";
    public static final List<Row> board = new ArrayList<>();
    public static final List<Pop> pops = new ArrayList<>();
    public static long flashUntil;
    public static int flashColor = 0xFF3DDC57;

    public static void apply(int r, boolean run, long g, long bal, boolean shop, boolean rou, String ch, List<Row> rows) {
        long now = System.currentTimeMillis();
        if (lastBalance >= 0 && r == 1 && bal != lastBalance) {
            long d = bal - lastBalance;
            boolean plus = d > 0;
            pops.add(new Pop((plus ? "+" : "-") + Fmt.money(Math.abs(d)), plus ? 0x4CFF6A : 0xFF5555, now));
            flashColor = plus ? 0xFF7CFF93 : 0xFFFF5555;
            flashUntil = now + 700;
        }
        if (lastBalance < 0) displayed = bal;
        lastBalance = bal;
        role = r; running = run; goal = g; balance = bal; shopEnabled = shop; rouletteEnabled = rou; challenge = ch;
        board.clear();
        board.addAll(rows);
    }

    public static void reset() {
        role = 0; running = false; balance = 0; displayed = 0; lastBalance = -1; challenge = "";
        board.clear(); pops.clear();
    }

    private ClientState() {}
}
