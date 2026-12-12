package com.paidhouse.client;

import com.paidhouse.Net;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

public class PaidHouseClient implements ClientModInitializer {
    private static KeyBinding shopKey, rouletteKey, hostKey;

    @Override
    public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(Net.SYNC, (client, handler, buf, sender) -> {
            int role = buf.readByte();
            boolean running = buf.readBoolean();
            long goal = buf.readLong();
            long bal = buf.readLong();
            boolean shop = buf.readBoolean();
            boolean rou = buf.readBoolean();
            String ch = buf.readString();
            int n = buf.readVarInt();
            List<ClientState.Row> rows = new ArrayList<>();
            for (int i = 0; i < n; i++) rows.add(new ClientState.Row(buf.readString(), buf.readLong()));
            client.execute(() -> ClientState.apply(role, running, goal, bal, shop, rou, ch, rows));
        });

        ClientPlayNetworking.registerGlobalReceiver(Net.ROULETTE_RESULT, (client, handler, buf, sender) -> {
            long bet = buf.readLong();
            boolean win = buf.readBoolean();
            client.execute(() -> {
                if (client.currentScreen instanceof RouletteScreen rs) rs.onResult(bet, win);
            });
        });

        HudRenderCallback.EVENT.register(Hud::render);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> ClientState.reset());

        shopKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.paidhouse.shop", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_K, "category.paidhouse"));
        rouletteKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.paidhouse.roulette", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_J, "category.paidhouse"));
        hostKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.paidhouse.host", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_H, "category.paidhouse"));

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (shopKey.wasPressed()) {
                if (ClientState.role == 1) mc.setScreen(new ShopScreen());
                else deny(mc, "Магазин доступен только участникам");
            }
            while (rouletteKey.wasPressed()) {
                if (ClientState.role == 1) mc.setScreen(new RouletteScreen());
                else deny(mc, "Рулетка доступна только участникам");
            }
            while (hostKey.wasPressed()) {
                if (ClientState.role == 2) mc.setScreen(new HostPanelScreen());
                else deny(mc, "Пульт доступен только ведущему");
            }
        });
    }

    private static void deny(MinecraftClient mc, String msg) {
        if (mc.player != null) mc.player.sendMessage(Text.literal(msg).formatted(Formatting.RED), true);
    }
}
