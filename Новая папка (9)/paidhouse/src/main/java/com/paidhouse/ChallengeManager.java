package com.paidhouse;

import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.*;

public final class ChallengeManager {
    public static final List<BlockPos> boxes = new ArrayList<>();
    public static Vec3d finishPos;
    public static RegistryKey<World> finishWorld;
    public static double finishRadius = 2.5;

    public static long share(long prize, int placeIndex) {
        return prize * GameState.split[placeIndex] / 100;
    }

    /** @return текст ошибки или null, если челлендж запущен */
    public static String start(MinecraftServer server, String typeName, long prize) {
        if (!GameState.running) return "Игра не запущена (/ph start)";
        if (GameState.challenge != null) return "Челлендж уже идёт. Заверши его: /ph challenge end";
        if (prize <= 0) return "Сумма должна быть больше 0";

        boolean parkourOk = finishPos != null;
        boolean boxesOk = boxes.size() >= 4;
        Challenge.Type type;
        switch (typeName.toLowerCase()) {
            case "button" -> type = Challenge.Type.BUTTON;
            case "manual" -> type = Challenge.Type.MANUAL;
            case "parkour" -> {
                if (!parkourOk) return "Сначала задай финиш: встань на финиш и введи /ph finish set";
                type = Challenge.Type.PARKOUR;
            }
            case "boxes" -> {
                if (!boxesOk) return "Нужно минимум 4 коробки: смотри на блок и вводи /ph box add";
                type = Challenge.Type.BOXES;
            }
            case "random" -> {
                List<Challenge.Type> pool = new ArrayList<>(List.of(Challenge.Type.BUTTON));
                if (parkourOk) pool.add(Challenge.Type.PARKOUR);
                if (boxesOk) pool.add(Challenge.Type.BOXES);
                type = pool.get(new Random().nextInt(pool.size()));
            }
            default -> { return "Тип: button, parkour, boxes, manual, random"; }
        }

        Challenge c = new Challenge(type, prize);
        if (type == Challenge.Type.BOXES) {
            List<BlockPos> copy = new ArrayList<>(boxes);
            Collections.shuffle(copy);
            c.prizeBoxes.addAll(copy.subList(0, 3));
        }
        GameState.challenge = c;

        GameState.title(server, "ЧЕЛЛЕНДЖ!", c.describe(), Formatting.GOLD);
        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList())
            GameState.sound(p, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1f);
        server.getPlayerManager().broadcast(Text.literal(
                "Призы: 1 место — " + Fmt.money(share(prize, 0)) +
                ", 2 место — " + Fmt.money(share(prize, 1)) +
                ", 3 место — " + Fmt.money(share(prize, 2))).formatted(Formatting.YELLOW), false);
        GameState.syncAll(server);
        return null;
    }

    public static void finishPlayer(MinecraftServer server, ServerPlayerEntity p) {
        Challenge c = GameState.challenge;
        UUID id = p.getUuid();
        if (c == null || !GameState.isContestant(id) || c.order.contains(id) || c.order.size() >= 3) return;
        c.order.add(id);
        int place = c.order.size();
        server.getPlayerManager().broadcast(Text.literal(p.getName().getString() + " — " + place + " место!").formatted(Formatting.YELLOW, Formatting.BOLD), false);
        GameState.sound(p, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1f);
        if (place >= 3) finish(server); else GameState.syncAll(server);
    }

    /** Завершает челлендж и выдаёт призы тем, кто успел занять места. */
    public static void finish(MinecraftServer server) {
        Challenge c = GameState.challenge;
        if (c == null) return;
        GameState.challenge = null;
        if (c.order.isEmpty()) {
            server.getPlayerManager().broadcast(Text.literal("Никто не справился — приз сгорел.").formatted(Formatting.RED), false);
            GameState.syncAll(server);
            return;
        }
        String firstName = GameState.names.getOrDefault(c.order.get(0), "?");
        for (int i = 0; i < c.order.size() && i < 3; i++) {
            UUID id = c.order.get(i);
            long s = share(c.prize, i);
            server.getPlayerManager().broadcast(Text.literal((i + 1) + " место — " + GameState.names.getOrDefault(id, "?") + ": +" + Fmt.money(s)).formatted(Formatting.GREEN), false);
            GameState.addMoney(server, id, s);
        }
        GameState.title(server, "ЧЕЛЛЕНДЖ ЗАВЕРШЁН", "Победитель: " + firstName, Formatting.GREEN);
        GameState.syncAll(server);
    }

    public static void cancel(MinecraftServer server) {
        GameState.challenge = null;
        server.getPlayerManager().broadcast(Text.literal("Челлендж отменён ведущим.").formatted(Formatting.GRAY), false);
        GameState.syncAll(server);
    }

    public static void rank(MinecraftServer server, UUID a, UUID b, UUID c3) {
        Challenge c = GameState.challenge;
        if (c == null) return;
        c.order.clear();
        c.order.addAll(List.of(a, b, c3));
        finish(server);
    }

    public static void tick(MinecraftServer server) {
        Challenge c = GameState.challenge;
        if (c == null || c.type != Challenge.Type.PARKOUR || finishPos == null) return;
        for (UUID id : new ArrayList<>(GameState.balances.keySet())) {
            ServerPlayerEntity p = server.getPlayerManager().getPlayer(id);
            if (p == null || p.getServerWorld().getRegistryKey() != finishWorld) continue;
            if (p.getPos().squaredDistanceTo(finishPos) <= finishRadius * finishRadius) finishPlayer(server, p);
            if (GameState.challenge != c) break;
        }
    }

    public static void registerEvents() {
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            if (world.isClient() || hand != Hand.MAIN_HAND || !(player instanceof ServerPlayerEntity sp)) return ActionResult.PASS;
            Challenge c = GameState.challenge;
            if (c == null || !GameState.isContestant(sp.getUuid())) return ActionResult.PASS;
            MinecraftServer server = sp.getServer();
            if (server == null) return ActionResult.PASS;
            BlockPos pos = hit.getBlockPos();

            if (c.type == Challenge.Type.BUTTON && world.getBlockState(pos).isIn(BlockTags.BUTTONS)) {
                finishPlayer(server, sp);
                return ActionResult.PASS;
            }

            if (c.type == Challenge.Type.BOXES && boxes.contains(pos)) {
                if (c.picked.contains(sp.getUuid())) { sp.sendMessage(Text.literal("Ты уже сделал выбор!").formatted(Formatting.RED), true); return ActionResult.FAIL; }
                if (c.openedBoxes.contains(pos)) { sp.sendMessage(Text.literal("Эту коробку уже открыли!").formatted(Formatting.RED), true); return ActionResult.FAIL; }
                c.picked.add(sp.getUuid());
                c.openedBoxes.add(pos.toImmutable());
                if (c.prizeBoxes.contains(pos)) {
                    sp.sendMessage(Text.literal("ПРИЗОВАЯ КОРОБКА!").formatted(Formatting.GOLD, Formatting.BOLD), true);
                    finishPlayer(server, sp);
                } else {
                    sp.sendMessage(Text.literal("Пусто... ловушка!").formatted(Formatting.RED, Formatting.BOLD), true);
                    sp.addStatusEffect(new StatusEffectInstance(StatusEffects.BLINDNESS, 60, 0));
                    GameState.sound(sp, SoundEvents.ENTITY_VILLAGER_NO, 1f);
                }
                if (GameState.challenge == c && c.picked.size() >= GameState.balances.size()) finish(server);
                return ActionResult.FAIL;
            }
            return ActionResult.PASS;
        });
    }

    private ChallengeManager() {}
}
