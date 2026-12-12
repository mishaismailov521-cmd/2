package com.paidhouse;

import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/** Рулетка: ровно 50% на 0 (ставка сгорает) и 50% на x2. */
public final class Roulette {
    /** Должно быть чуть больше длительности анимации на клиенте (5000 мс). */
    public static final int PAYOUT_DELAY_TICKS = 110;

    public static void bet(MinecraftServer server, ServerPlayerEntity p, long bet) {
        UUID id = p.getUuid();
        if (!GameState.running || !GameState.rouletteEnabled || !GameState.isContestant(id)) {
            deny(p, "Рулетка сейчас закрыта");
            return;
        }
        if (GameState.spinning.contains(id)) { deny(p, "Рулетка ещё крутится"); return; }
        if (bet <= 0 || bet > GameState.balance(id)) { deny(p, "Неверная ставка"); return; }

        boolean win = ThreadLocalRandom.current().nextBoolean();
        GameState.spinning.add(id);
        GameState.addMoney(server, id, -bet);

        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeLong(bet);
        buf.writeBoolean(win);
        ServerPlayNetworking.send(p, Net.ROULETTE_RESULT, buf);

        String name = p.getName().getString();
        GameState.later(PAYOUT_DELAY_TICKS, () -> {
            GameState.spinning.remove(id);
            if (win) GameState.addMoney(server, id, bet * 2);
            Text msg = win
                    ? Text.literal(name + " поставил " + Fmt.money(bet) + " и УДВОИЛ → " + Fmt.money(bet * 2) + "!").formatted(Formatting.GREEN)
                    : Text.literal(name + " поставил " + Fmt.money(bet) + " — всё СГОРЕЛО!").formatted(Formatting.RED);
            server.getPlayerManager().broadcast(msg, false);
            ServerPlayerEntity pl = server.getPlayerManager().getPlayer(id);
            if (pl != null) GameState.sound(pl, win ? SoundEvents.ENTITY_PLAYER_LEVELUP : SoundEvents.ENTITY_VILLAGER_NO, 1f);
        });
    }

    private static void deny(ServerPlayerEntity p, String msg) {
        p.sendMessage(Text.literal(msg).formatted(Formatting.RED), true);
    }

    private Roulette() {}
}
