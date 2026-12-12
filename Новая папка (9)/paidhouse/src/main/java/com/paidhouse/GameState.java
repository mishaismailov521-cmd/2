package com.paidhouse;

import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.packet.s2c.play.PlaySoundS2CPacket;
import net.minecraft.network.packet.s2c.play.SubtitleS2CPacket;
import net.minecraft.network.packet.s2c.play.TitleFadeS2CPacket;
import net.minecraft.network.packet.s2c.play.TitleS2CPacket;
import net.minecraft.registry.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/** Всё состояние шоу живёт здесь (на сервере). */
public final class GameState {
    public static UUID host;
    public static final Map<UUID, Long> balances = new LinkedHashMap<>();
    public static final Map<UUID, String> names = new HashMap<>();
    public static long goal = 1_000_000L;
    public static long startMoney = 5_000L;
    public static boolean running = false;
    public static boolean shopEnabled = true;
    public static boolean rouletteEnabled = true;
    /** Доли призового фонда за 1/2/3 место, в процентах. */
    public static int[] split = {50, 30, 20};
    public static Challenge challenge;
    public static final Set<UUID> spinning = new HashSet<>();

    public record Frozen(double x, double z, long until) {}
    public static final Map<UUID, Frozen> frozen = new HashMap<>();

    private record Task(long at, Runnable r) {}
    private static final List<Task> tasks = new ArrayList<>();
    private static long tickCounter = 0;
    private static long timerEnd = -1;

    public static boolean isHost(UUID id) { return id != null && id.equals(host); }
    public static boolean isContestant(UUID id) { return balances.containsKey(id); }
    public static long balance(UUID id) { return balances.getOrDefault(id, 0L); }

    public static void reset() {
        host = null; balances.clear(); names.clear(); running = false; challenge = null;
        spinning.clear(); frozen.clear(); tasks.clear(); timerEnd = -1;
        ChallengeManager.boxes.clear(); ChallengeManager.finishPos = null;
    }

    public static void later(int ticks, Runnable r) { tasks.add(new Task(tickCounter + ticks, r)); }

    public static void startTimer(int seconds) { timerEnd = tickCounter + seconds * 20L; }
    public static void stopTimer() { timerEnd = -1; }

    public static void freeze(ServerPlayerEntity p, int ticks) {
        frozen.put(p.getUuid(), new Frozen(p.getX(), p.getZ(), ticks < 0 ? -1 : tickCounter + ticks));
    }

    // ---------- деньги ----------
    public static void addMoney(MinecraftServer server, UUID id, long delta) {
        if (!balances.containsKey(id)) return;
        long nb = Math.max(0, balance(id) + delta);
        balances.put(id, nb);
        if (delta > 0 && running && nb >= goal) win(server, id);
        syncAll(server);
    }

    private static void win(MinecraftServer server, UUID id) {
        running = false;
        challenge = null;
        String name = names.getOrDefault(id, "?");
        title(server, "ПОБЕДИТЕЛЬ: " + name, "Дошёл до " + Fmt.money(goal) + "!", Formatting.GOLD);
        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) sound(p, SoundEvents.ENTITY_PLAYER_LEVELUP, 1f);
        server.getPlayerManager().broadcast(Text.literal("★ " + name + " победил в «Платном доме»! ★").formatted(Formatting.GOLD, Formatting.BOLD), false);
    }

    // ---------- эффекты / сообщения ----------
    public static void title(MinecraftServer server, String title, String sub, Formatting color) {
        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
            p.networkHandler.sendPacket(new TitleFadeS2CPacket(5, 60, 20));
            p.networkHandler.sendPacket(new SubtitleS2CPacket(Text.literal(sub).formatted(Formatting.WHITE)));
            p.networkHandler.sendPacket(new TitleS2CPacket(Text.literal(title).formatted(color, Formatting.BOLD)));
        }
    }

    public static void sound(ServerPlayerEntity p, SoundEvent s, float pitch) {
        p.networkHandler.sendPacket(new PlaySoundS2CPacket(Registries.SOUND_EVENT.getEntry(s), SoundCategory.MASTER,
                p.getX(), p.getY(), p.getZ(), 1f, pitch, ThreadLocalRandom.current().nextLong()));
    }

    public static void toHost(MinecraftServer server, Text text) {
        if (host == null) return;
        ServerPlayerEntity h = server.getPlayerManager().getPlayer(host);
        if (h != null) h.sendMessage(text, false);
    }

    // ---------- синхронизация ----------
    public static void syncAll(MinecraftServer server) {
        String ch = challenge == null ? "" : challenge.describe();
        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
            PacketByteBuf buf = PacketByteBufs.create();
            int role = isHost(p.getUuid()) ? 2 : isContestant(p.getUuid()) ? 1 : 0;
            buf.writeByte(role);
            buf.writeBoolean(running);
            buf.writeLong(goal);
            buf.writeLong(balance(p.getUuid()));
            buf.writeBoolean(shopEnabled);
            buf.writeBoolean(rouletteEnabled);
            buf.writeString(ch);
            buf.writeVarInt(balances.size());
            for (Map.Entry<UUID, Long> e : balances.entrySet()) {
                buf.writeString(names.getOrDefault(e.getKey(), "?"));
                buf.writeLong(e.getValue());
            }
            ServerPlayNetworking.send(p, Net.SYNC, buf);
        }
    }

    // ---------- тик ----------
    public static void tick(MinecraftServer server) {
        tickCounter++;

        if (!tasks.isEmpty()) {
            List<Task> due = new ArrayList<>();
            tasks.removeIf(t -> { if (t.at() <= tickCounter) { due.add(t); return true; } return false; });
            for (Task t : due) t.r().run();
        }

        if (!frozen.isEmpty()) {
            for (Iterator<Map.Entry<UUID, Frozen>> it = frozen.entrySet().iterator(); it.hasNext(); ) {
                Map.Entry<UUID, Frozen> e = it.next();
                Frozen f = e.getValue();
                if (f.until() >= 0 && tickCounter > f.until()) { it.remove(); continue; }
                ServerPlayerEntity p = server.getPlayerManager().getPlayer(e.getKey());
                if (p == null) continue;
                if (Math.abs(p.getX() - f.x()) > 0.05 || Math.abs(p.getZ() - f.z()) > 0.05) {
                    p.networkHandler.requestTeleport(f.x(), p.getY(), f.z(), p.getYaw(), p.getPitch());
                }
            }
        }

        ChallengeManager.tick(server);

        if (timerEnd > 0 && tickCounter % 10 == 0) {
            long left = (timerEnd - tickCounter + 19) / 20;
            if (left <= 0) {
                timerEnd = -1;
                title(server, "ВРЕМЯ ВЫШЛО!", "", Formatting.RED);
            } else {
                String s = String.format("Осталось: %d:%02d", left / 60, left % 60);
                for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList())
                    p.sendMessage(Text.literal(s).formatted(left <= 10 ? Formatting.RED : Formatting.GOLD, Formatting.BOLD), true);
            }
        }
    }

    private GameState() {}
}
