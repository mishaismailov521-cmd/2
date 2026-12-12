package com.paidhouse.client;

import com.paidhouse.Fmt;
import com.paidhouse.Net;
import com.paidhouse.Shop;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ShopScreen extends Screen {
    private static final int CW = 150, CH = 46, GAP = 8;

    private Shop.Cat cat = Shop.Cat.FOOD;
    private int targetIdx = 0;
    private ButtonWidget targetBtn;
    private final Map<String, Float> hover = new HashMap<>();
    private final Map<String, Float> flash = new HashMap<>();
    private long lastFrame = System.currentTimeMillis();

    public ShopScreen() {
        super(Text.literal("Магазин"));
    }

    private int gx() { return width / 2 - (2 * CW + GAP) / 2; }
    private int gy() { return 76; }

    @Override
    protected void init() {
        Shop.Cat[] cats = Shop.Cat.values();
        int x0 = width / 2 - (cats.length * 80 + (cats.length - 1) * 4) / 2;
        for (int i = 0; i < cats.length; i++) {
            Shop.Cat c = cats[i];
            addDrawableChild(ButtonWidget.builder(Text.literal(c.title), b -> cat = c).dimensions(x0 + i * 84, 48, 80, 20).build());
        }
        targetBtn = ButtonWidget.builder(Text.literal("Цель"), b -> {
            List<String> t = targets();
            if (!t.isEmpty()) targetIdx = (targetIdx + 1) % t.size();
        }).dimensions(width / 2 - 100, gy() + 3 * (CH + GAP) + 4, 200, 20).build();
        addDrawableChild(targetBtn);
    }

    private List<String> targets() {
        String me = MinecraftClient.getInstance().player == null ? "" : MinecraftClient.getInstance().player.getName().getString();
        List<String> out = new ArrayList<>();
        for (ClientState.Row r : ClientState.board) if (!r.name().equals(me)) out.add(r.name());
        return out;
    }

    private String currentTarget() {
        List<String> t = targets();
        if (t.isEmpty()) return "";
        return t.get(Math.floorMod(targetIdx, t.size()));
    }

    private boolean open() {
        return ClientState.running && ClientState.shopEnabled;
    }

    @Override
    public void render(DrawContext ctx, int mx, int my, float delta) {
        long now = System.currentTimeMillis();
        float dt = Math.min(0.1f, (now - lastFrame) / 1000f);
        lastFrame = now;

        renderBackground(ctx);
        TextRenderer tr = this.textRenderer;
        Gfx.centered(ctx, tr, "МАГАЗИН", width / 2f, 12, 2.2f, 0xFFFFD84A);
        Gfx.centered(ctx, tr, "Баланс: " + Fmt.money(Math.round(ClientState.displayed)), width / 2f, 34, 1.2f, 0xFF7CFF93);

        targetBtn.visible = cat == Shop.Cat.SABOTAGE;
        String tg = currentTarget();
        targetBtn.setMessage(Text.literal("Цель пакости: " + (tg.isEmpty() ? "нет целей" : tg) + "  ▸"));

        List<Shop.Entry> items = Shop.byCat(cat);
        for (int i = 0; i < items.size(); i++) {
            Shop.Entry e = items.get(i);
            int x = gx() + (i % 2) * (CW + GAP);
            int y = gy() + (i / 2) * (CH + GAP);
            boolean hov = open() && mx >= x && mx < x + CW && my >= y && my < y + CH;
            float h = hover.getOrDefault(e.id(), 0f);
            h += ((hov ? 1f : 0f) - h) * Math.min(1f, dt * 14f);
            hover.put(e.id(), h);
            float f = Math.max(0f, flash.getOrDefault(e.id(), 0f) - dt * 2.5f);
            flash.put(e.id(), f);

            int yy = y - Math.round(2 * h);
            boolean afford = ClientState.balance >= e.price();
            int bg = Gfx.lerp(0xCC101820, 0xEE1C2B3A, h);
            bg = Gfx.lerp(bg, 0xEE1E7A38, f);
            int border = Gfx.lerp(Gfx.alpha(cat.color, 170), cat.color, h);
            Gfx.frame(ctx, x, yy, CW, CH, bg, border);

            MatrixStack m = ctx.getMatrices();
            m.push();
            m.translate(x + 7, yy + 9, 0);
            m.scale(1.7f, 1.7f, 1f);
            ctx.drawItem(e.stack(), 0, 0);
            m.pop();

            ctx.drawText(tr, tr.trimToWidth(e.name(), CW - 42), x + 38, yy + 6, 0xFFFFFFFF, true);
            ctx.drawText(tr, Fmt.money(e.price()), x + 38, yy + 18, afford ? 0xFF7CFF93 : 0xFFFF6666, true);
            ctx.drawText(tr, tr.trimToWidth(e.desc(), CW - 42), x + 38, yy + 30, 0xFF9AA5B1, false);
        }

        if (!open()) {
            Gfx.centered(ctx, tr, ClientState.running ? "Магазин закрыт ведущим" : "Игра не запущена", width / 2f, gy() - 8, 1.2f, 0xFFFF5555);
        }
        super.render(ctx, mx, my, delta);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        if (!open()) return false;
        List<Shop.Entry> items = Shop.byCat(cat);
        for (int i = 0; i < items.size(); i++) {
            Shop.Entry e = items.get(i);
            int x = gx() + (i % 2) * (CW + GAP);
            int y = gy() + (i / 2) * (CH + GAP);
            if (mx >= x && mx < x + CW && my >= y && my < y + CH) {
                if (e.needsTarget() && currentTarget().isEmpty()) return true;
                PacketByteBuf buf = PacketByteBufs.create();
                buf.writeString(e.id());
                buf.writeString(e.needsTarget() ? currentTarget() : "");
                ClientPlayNetworking.send(Net.SHOP_BUY, buf);
                flash.put(e.id(), 1f);
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
