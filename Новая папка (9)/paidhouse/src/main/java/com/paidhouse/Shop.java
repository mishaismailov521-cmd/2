package com.paidhouse;

import net.minecraft.entity.effect.StatusEffect;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.item.ArmorItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class Shop {
    public enum Cat {
        FOOD("Еда", 0xFFE0A030),
        CLOTHES("Одежда", 0xFF4FA3E0),
        BOOST("Бусты", 0xFF3DDC57),
        SABOTAGE("Пакости", 0xFFE04040);

        public final String title;
        public final int color;
        Cat(String t, int c) { title = t; color = c; }
    }

    public record Entry(String id, Cat cat, String name, String desc, long price, Item icon, int count, boolean needsTarget) {
        public ItemStack stack() { return new ItemStack(icon, count); }
    }

    public static final List<Entry> CATALOG = List.of(
            // Еда
            new Entry("steak", Cat.FOOD, "Стейк ×8", "Сытно и недорого", 300, Items.COOKED_BEEF, 8, false),
            new Entry("carrot", Cat.FOOD, "Золотая морковь ×8", "Лучшая еда для бега", 600, Items.GOLDEN_CARROT, 8, false),
            new Entry("pie", Cat.FOOD, "Тыквенные пироги ×4", "Домашняя выпечка", 400, Items.PUMPKIN_PIE, 4, false),
            new Entry("cake", Cat.FOOD, "Торт", "Для праздника", 1500, Items.CAKE, 1, false),
            new Entry("gapple", Cat.FOOD, "Золотое яблоко", "Регенерация и поглощение", 2000, Items.GOLDEN_APPLE, 1, false),
            new Entry("egapple", Cat.FOOD, "Зачарованное яблоко", "Для богачей", 12000, Items.ENCHANTED_GOLDEN_APPLE, 1, false),
            // Одежда
            new Entry("lboots", Cat.CLOTHES, "Кожаные ботинки", "Базовая обувь", 500, Items.LEATHER_BOOTS, 1, false),
            new Entry("lpants", Cat.CLOTHES, "Кожаные штаны", "Стильно", 600, Items.LEATHER_LEGGINGS, 1, false),
            new Entry("ljacket", Cat.CLOTHES, "Кожаная куртка", "Для крутых", 800, Items.LEATHER_CHESTPLATE, 1, false),
            new Entry("ghelm", Cat.CLOTHES, "Золотая шляпа", "Блестит на солнце", 1200, Items.GOLDEN_HELMET, 1, false),
            new Entry("chain", Cat.CLOTHES, "Кольчуга", "Серьёзный образ", 3000, Items.CHAINMAIL_CHESTPLATE, 1, false),
            new Entry("elytra", Cat.CLOTHES, "Элитры", "Крылья мечты", 20000, Items.ELYTRA, 1, false),
            // Бусты
            new Entry("speed", Cat.BOOST, "Скорость II · 30с", "Беги быстрее всех", 1500, Items.SUGAR, 1, false),
            new Entry("jump", Cat.BOOST, "Прыгучесть III · 30с", "Для паркура", 1000, Items.RABBIT_FOOT, 1, false),
            new Entry("night", Cat.BOOST, "Ночное зрение · 2 мин", "Видишь в темноте", 800, Items.GOLDEN_CARROT, 1, false),
            new Entry("regen", Cat.BOOST, "Регенерация II · 20с", "Быстрое лечение", 2000, Items.GHAST_TEAR, 1, false),
            // Пакости
            new Entry("blind", Cat.SABOTAGE, "Слепота · 10с", "Цель ничего не видит", 1000, Items.INK_SAC, 1, true),
            new Entry("nausea", Cat.SABOTAGE, "Тошнота · 15с", "Экран цели плывёт", 1200, Items.SPIDER_EYE, 1, true),
            new Entry("slow", Cat.SABOTAGE, "Замедление · 15с", "Цель еле ползёт", 1500, Items.COBWEB, 1, true),
            new Entry("freeze", Cat.SABOTAGE, "Заморозка · 8с", "Цель не может двигаться", 3000, Items.BLUE_ICE, 1, true),
            new Entry("swap", Cat.SABOTAGE, "Поменяться местами", "Телепорт с целью", 4000, Items.ENDER_PEARL, 1, true),
            new Entry("fine", Cat.SABOTAGE, "Штраф −$5 000", "Цель теряет деньги", 3000, Items.REDSTONE, 1, true)
    );

    public static List<Entry> byCat(Cat cat) {
        List<Entry> out = new ArrayList<>();
        for (Entry e : CATALOG) if (e.cat() == cat) out.add(e);
        return out;
    }

    private static Entry find(String id) {
        for (Entry e : CATALOG) if (e.id().equals(id)) return e;
        return null;
    }

    public static void buy(MinecraftServer server, ServerPlayerEntity p, String id, String targetName) {
        UUID me = p.getUuid();
        if (!GameState.running || !GameState.shopEnabled || !GameState.isContestant(me)) { deny(p, "Магазин сейчас недоступен"); return; }
        Entry e = find(id);
        if (e == null) return;
        if (GameState.balance(me) < e.price()) { deny(p, "Не хватает денег: нужно " + Fmt.money(e.price())); return; }

        ServerPlayerEntity target = null;
        if (e.needsTarget()) {
            target = server.getPlayerManager().getPlayer(targetName);
            if (target == null || target == p || !GameState.isContestant(target.getUuid())) { deny(p, "Выбери цель пакости"); return; }
        }

        GameState.addMoney(server, me, -e.price());
        if (e.needsTarget()) sabotage(server, p, target, e); else deliver(p, e);

        GameState.sound(p, SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, 1f);
        p.sendMessage(Text.literal("Куплено: " + e.name()).formatted(Formatting.GREEN), true);
        String who = p.getName().getString();
        GameState.toHost(server, Text.literal("[Магазин] " + who + " купил «" + e.name() + "»" +
                (target != null ? " → на " + target.getName().getString() : "") + " за " + Fmt.money(e.price())).formatted(Formatting.DARK_GREEN));
    }

    private static void deliver(ServerPlayerEntity p, Entry e) {
        switch (e.id()) {
            case "speed" -> eff(p, StatusEffects.SPEED, 30, 1);
            case "jump" -> eff(p, StatusEffects.JUMP_BOOST, 30, 2);
            case "night" -> eff(p, StatusEffects.NIGHT_VISION, 120, 0);
            case "regen" -> eff(p, StatusEffects.REGENERATION, 20, 1);
            default -> {
                ItemStack s = e.stack();
                if (s.getItem() instanceof ArmorItem a && p.getEquippedStack(a.getSlotType()).isEmpty()) p.equipStack(a.getSlotType(), s);
                else p.getInventory().offerOrDrop(s);
            }
        }
    }

    private static void sabotage(MinecraftServer server, ServerPlayerEntity p, ServerPlayerEntity t, Entry e) {
        switch (e.id()) {
            case "blind" -> eff(t, StatusEffects.BLINDNESS, 10, 0);
            case "nausea" -> eff(t, StatusEffects.NAUSEA, 15, 0);
            case "slow" -> eff(t, StatusEffects.SLOWNESS, 15, 2);
            case "freeze" -> GameState.freeze(t, 160);
            case "fine" -> GameState.addMoney(server, t.getUuid(), -5000);
            case "swap" -> {
                ServerWorld wa = p.getServerWorld(), wb = t.getServerWorld();
                Vec3d a = p.getPos(), b = t.getPos();
                float ay = p.getYaw(), by = t.getYaw();
                p.teleport(wb, b.x, b.y, b.z, by, p.getPitch());
                t.teleport(wa, a.x, a.y, a.z, ay, t.getPitch());
            }
            default -> {}
        }
        t.sendMessage(Text.literal("Тебе подкинули пакость: " + e.name()).formatted(Formatting.RED, Formatting.BOLD), true);
        GameState.sound(t, SoundEvents.ENTITY_VILLAGER_NO, 0.8f);
    }

    private static void eff(ServerPlayerEntity p, StatusEffect effect, int seconds, int amp) {
        p.addStatusEffect(new StatusEffectInstance(effect, seconds * 20, amp));
    }

    private static void deny(ServerPlayerEntity p, String msg) {
        p.sendMessage(Text.literal(msg).formatted(Formatting.RED), true);
    }

    private Shop() {}
}
