package com.paidhouse.client;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;

/** Пульт ведущего: все команды /ph одной кнопкой. */
public class HostPanelScreen extends Screen {
    private static final String[] TYPES = {"random", "button", "parkour", "boxes", "manual"};
    private static final String[] TYPE_RU = {"Случайный", "Кнопка", "Паркур", "Коробки", "Особый"};
    private static int typeIdx = 0;
    private static int playerIdx = 0;

    private TextFieldWidget prize, amount, titleField;
    private ButtonWidget typeBtn, playerBtn;

    public HostPanelScreen() {
        super(Text.literal("Пульт ведущего"));
    }

    private ButtonWidget btn(int x, int y, int w, String label, Runnable r) {
        return addDrawableChild(ButtonWidget.builder(Text.literal(label), b -> r.run()).dimensions(x, y, w, 20).build());
    }

    private TextFieldWidget field(int x, int y, int w, String text, int max) {
        TextFieldWidget f = new TextFieldWidget(this.textRenderer, x, y, w, 20, Text.empty());
        f.setMaxLength(max);
        f.setText(text);
        return addDrawableChild(f);
    }

    private static void cmd(String s) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player != null) mc.player.networkHandler.sendChatCommand(s);
    }

    private static String digits(String s) {
        String d = s.replaceAll("[^0-9]", "");
        return d.isEmpty() ? "0" : d;
    }

    private static List<String> players() {
        List<String> out = new ArrayList<>();
        for (ClientState.Row r : ClientState.board) out.add(r.name());
        return out;
    }

    private String currentPlayer() {
        List<String> p = players();
        return p.isEmpty() ? "" : p.get(Math.floorMod(playerIdx, p.size()));
    }

    @Override
    protected void init() {
        int colW = 150, gap = 10;
        int x0 = width / 2 - (3 * colW + 2 * gap) / 2;
        int x1 = x0 + colW + gap, x2 = x1 + colW + gap;
        int y0 = 50;

        // колонка 1 — челленджи
        typeBtn = btn(x0, y0 + 14, colW, "Тип: " + TYPE_RU[typeIdx], () -> {
            typeIdx = (typeIdx + 1) % TYPES.length;
            typeBtn.setMessage(Text.literal("Тип: " + TYPE_RU[typeIdx]));
        });
        prize = field(x0, y0 + 38, colW, "100000", 9);
        btn(x0, y0 + 62, colW, "СТАРТ ЧЕЛЛЕНДЖА", () -> cmd("ph challenge start " + TYPES[typeIdx] + " " + digits(prize.getText())));
        btn(x0, y0 + 86, colW, "Завершить и выдать", () -> cmd("ph challenge end"));
        btn(x0, y0 + 110, colW, "Отмена челленджа", () -> cmd("ph challenge cancel"));
        btn(x0, y0 + 138, colW, "Финиш паркура = здесь", () -> cmd("ph finish set"));
        btn(x0, y0 + 162, colW, "Коробка: блок под прицелом", () -> cmd("ph box add"));
        btn(x0, y0 + 186, colW, "Коробки: очистить", () -> cmd("ph box clear"));

        // колонка 2 — игра
        btn(x1, y0 + 14, colW, "СТАРТ ИГРЫ", () -> cmd("ph start"));
        btn(x1, y0 + 38, colW, "Стоп игры", () -> cmd("ph stop"));
        btn(x1, y0 + 66, colW, "Заморозить всех", () -> cmd("ph freeze all"));
        btn(x1, y0 + 90, colW, "Разморозить всех", () -> cmd("ph unfreeze all"));
        btn(x1, y0 + 114, colW, "ТП всех ко мне", () -> cmd("ph tpall"));
        btn(x1, y0 + 142, colW, "Рулетка: вкл/выкл", () -> cmd("ph toggle roulette"));
        btn(x1, y0 + 166, colW, "Магазин: вкл/выкл", () -> cmd("ph toggle shop"));
        btn(x1, y0 + 190, colW, "Статус в чат", () -> cmd("ph status"));

        // колонка 3 — деньги и шоу
        playerBtn = btn(x2, y0 + 14, colW, "Игрок: " + currentPlayer(), () -> {
            if (!players().isEmpty()) playerIdx = (playerIdx + 1) % players().size();
            playerBtn.setMessage(Text.literal("Игрок: " + currentPlayer()));
        });
        amount = field(x2, y0 + 38, colW, "10000", 9);
        btn(x2, y0 + 62, 73, "+ Выдать", () -> cmd("ph money add " + currentPlayer() + " " + digits(amount.getText())));
        btn(x2 + 77, y0 + 62, 73, "- Забрать", () -> cmd("ph money take " + currentPlayer() + " " + digits(amount.getText())));
        titleField = field(x2, y0 + 94, colW, "", 60);
        btn(x2, y0 + 118, colW, "Объявить на весь экран", () -> {
            if (!titleField.getText().isBlank()) cmd("ph title " + titleField.getText());
        });
        btn(x2, y0 + 146, 73, "Таймер 60с", () -> cmd("ph timer 60"));
        btn(x2 + 77, y0 + 146, 73, "Таймер 5м", () -> cmd("ph timer 300"));
        btn(x2, y0 + 170, colW, "Стоп таймера", () -> cmd("ph timer stop"));
    }

    @Override
    public void render(DrawContext ctx, int mx, int my, float delta) {
        renderBackground(ctx);
        TextRenderer tr = this.textRenderer;
        int colW = 150, gap = 10;
        int x0 = width / 2 - (3 * colW + 2 * gap) / 2;
        Gfx.centered(ctx, tr, "ПУЛЬТ ВЕДУЩЕГО", width / 2f, 12, 2.2f, 0xFFFFD84A);
        Gfx.centered(ctx, tr, "Ты бог этого шоу. Всё, что здесь, — команды /ph.", width / 2f, 34, 1f, 0xFF9AA5B1);
        ctx.drawText(tr, "ЧЕЛЛЕНДЖ (приз в $)", x0, 52, 0xFFFFD84A, true);
        ctx.drawText(tr, "ИГРА", x0 + colW + gap, 52, 0xFF7CFF93, true);
        ctx.drawText(tr, "ДЕНЬГИ И ШОУ", x0 + 2 * (colW + gap), 52, 0xFF4FA3E0, true);
        super.render(ctx, mx, my, delta);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
