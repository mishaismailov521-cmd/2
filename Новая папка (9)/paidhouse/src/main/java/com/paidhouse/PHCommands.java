package com.paidhouse;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.command.CommandSource;
import net.minecraft.command.argument.EntityArgumentType;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.world.GameMode;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static net.minecraft.server.command.CommandManager.argument;
import static net.minecraft.server.command.CommandManager.literal;

/** Все команды /ph ... Каждая из них доступна ведущему (или оператору). */
public final class PHCommands {
    private static final String[] TYPES = {"button", "parkour", "boxes", "manual", "random"};

    private static boolean op(ServerCommandSource s) { return s.hasPermissionLevel(2); }

    private static boolean canHost(ServerCommandSource s) {
        return s.hasPermissionLevel(2) || (s.getEntity() != null && GameState.isHost(s.getEntity().getUuid()));
    }

    private static int say(CommandContext<ServerCommandSource> c, String msg) {
        c.getSource().sendFeedback(() -> Text.literal(msg), false);
        return 1;
    }

    private static int err(CommandContext<ServerCommandSource> c, String msg) {
        c.getSource().sendError(Text.literal(msg));
        return 0;
    }

    public static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            LiteralArgumentBuilder<ServerCommandSource> root = literal("ph");

            // --- роли ---
            root.then(literal("host").requires(PHCommands::op)
                    .then(argument("player", EntityArgumentType.player()).executes(PHCommands::setHost)));
            root.then(literal("add").requires(PHCommands::canHost)
                    .then(argument("player", EntityArgumentType.player()).executes(PHCommands::addPlayer)));
            root.then(literal("remove").requires(PHCommands::canHost)
                    .then(argument("player", EntityArgumentType.player()).executes(PHCommands::removePlayer)));

            // --- игра ---
            root.then(literal("start").requires(PHCommands::canHost)
                    .executes(c -> start(c, GameState.startMoney))
                    .then(argument("money", LongArgumentType.longArg(0)).executes(c -> start(c, LongArgumentType.getLong(c, "money")))));
            root.then(literal("stop").requires(PHCommands::canHost).executes(PHCommands::stop));
            root.then(literal("goal").requires(PHCommands::canHost)
                    .then(argument("amount", LongArgumentType.longArg(1)).executes(c -> {
                        GameState.goal = LongArgumentType.getLong(c, "amount");
                        GameState.syncAll(c.getSource().getServer());
                        return say(c, "Цель игры: " + Fmt.money(GameState.goal));
                    })));
            root.then(literal("status").requires(PHCommands::canHost).executes(PHCommands::status));
            root.then(literal("split").requires(PHCommands::canHost)
                    .then(argument("p1", IntegerArgumentType.integer(0, 100))
                            .then(argument("p2", IntegerArgumentType.integer(0, 100))
                                    .then(argument("p3", IntegerArgumentType.integer(0, 100)).executes(c -> {
                                        int a = IntegerArgumentType.getInteger(c, "p1"), b = IntegerArgumentType.getInteger(c, "p2"), d = IntegerArgumentType.getInteger(c, "p3");
                                        if (a + b + d > 100) return err(c, "Сумма долей не может быть больше 100%");
                                        GameState.split = new int[]{a, b, d};
                                        return say(c, "Призы за места: " + a + "% / " + b + "% / " + d + "%");
                                    })))));

            // --- деньги ---
            LiteralArgumentBuilder<ServerCommandSource> money = literal("money").requires(PHCommands::canHost);
            for (String op : new String[]{"add", "take", "set"}) {
                money.then(literal(op).then(argument("player", EntityArgumentType.player())
                        .then(argument("amount", LongArgumentType.longArg(0)).executes(c -> money(c, op)))));
            }
            root.then(money);

            // --- челленджи ---
            LiteralArgumentBuilder<ServerCommandSource> ch = literal("challenge").requires(PHCommands::canHost);
            ch.then(literal("start").then(argument("type", StringArgumentType.word())
                    .suggests((c, b) -> CommandSource.suggestMatching(List.of(TYPES), b))
                    .then(argument("amount", LongArgumentType.longArg(1)).executes(c -> {
                        String e = ChallengeManager.start(c.getSource().getServer(), StringArgumentType.getString(c, "type"), LongArgumentType.getLong(c, "amount"));
                        return e == null ? 1 : err(c, e);
                    }))));
            ch.then(literal("end").executes(c -> { ChallengeManager.finish(c.getSource().getServer()); return 1; }));
            ch.then(literal("cancel").executes(c -> { ChallengeManager.cancel(c.getSource().getServer()); return 1; }));
            ch.then(literal("rank")
                    .then(argument("first", EntityArgumentType.player())
                            .then(argument("second", EntityArgumentType.player())
                                    .then(argument("third", EntityArgumentType.player()).executes(c -> {
                                        if (GameState.challenge == null) return err(c, "Сейчас нет челленджа");
                                        UUID a = EntityArgumentType.getPlayer(c, "first").getUuid();
                                        UUID b = EntityArgumentType.getPlayer(c, "second").getUuid();
                                        UUID d = EntityArgumentType.getPlayer(c, "third").getUuid();
                                        if (a.equals(b) || b.equals(d) || a.equals(d)) return err(c, "Укажи трёх разных игроков");
                                        if (!GameState.isContestant(a) || !GameState.isContestant(b) || !GameState.isContestant(d)) return err(c, "Все трое должны быть участниками");
                                        ChallengeManager.rank(c.getSource().getServer(), a, b, d);
                                        return 1;
                                    })))));
            root.then(ch);

            root.then(literal("finish").requires(PHCommands::canHost).then(literal("set").executes(c -> {
                ServerPlayerEntity p = c.getSource().getPlayerOrThrow();
                ChallengeManager.finishPos = p.getPos();
                ChallengeManager.finishWorld = p.getServerWorld().getRegistryKey();
                return say(c, "Финиш паркура установлен (радиус " + ChallengeManager.finishRadius + " блока).");
            })));

            root.then(literal("box").requires(PHCommands::canHost)
                    .then(literal("add").executes(c -> {
                        ServerPlayerEntity p = c.getSource().getPlayerOrThrow();
                        HitResult hr = p.raycast(8.0, 1f, false);
                        if (hr.getType() != HitResult.Type.BLOCK) return err(c, "Посмотри на блок-коробку (бочка/сундук) ближе 8 блоков");
                        ChallengeManager.boxes.add(((BlockHitResult) hr).getBlockPos().toImmutable());
                        return say(c, "Коробка добавлена. Всего: " + ChallengeManager.boxes.size() + " (нужно ≥ 4)");
                    }))
                    .then(literal("clear").executes(c -> { ChallengeManager.boxes.clear(); return say(c, "Коробки очищены"); })));

            // --- власть ведущего ---
            root.then(literal("freeze").requires(PHCommands::canHost)
                    .then(literal("all").executes(c -> freezeAll(c, true)))
                    .then(argument("player", EntityArgumentType.player()).executes(c -> freezeOne(c, true))));
            root.then(literal("unfreeze").requires(PHCommands::canHost)
                    .then(literal("all").executes(c -> freezeAll(c, false)))
                    .then(argument("player", EntityArgumentType.player()).executes(c -> freezeOne(c, false))));
            root.then(literal("tpall").requires(PHCommands::canHost).executes(PHCommands::tpAll));
            root.then(literal("title").requires(PHCommands::canHost)
                    .then(argument("text", StringArgumentType.greedyString()).executes(c -> {
                        GameState.title(c.getSource().getServer(), StringArgumentType.getString(c, "text"), "", Formatting.GOLD);
                        return 1;
                    })));
            root.then(literal("timer").requires(PHCommands::canHost)
                    .then(literal("stop").executes(c -> { GameState.stopTimer(); return say(c, "Таймер остановлен"); }))
                    .then(argument("seconds", IntegerArgumentType.integer(1, 3600)).executes(c -> {
                        GameState.startTimer(IntegerArgumentType.getInteger(c, "seconds"));
                        return say(c, "Таймер запущен");
                    })));
            root.then(literal("toggle").requires(PHCommands::canHost)
                    .then(literal("shop").executes(c -> {
                        GameState.shopEnabled = !GameState.shopEnabled;
                        GameState.syncAll(c.getSource().getServer());
                        return say(c, "Магазин: " + (GameState.shopEnabled ? "ОТКРЫТ" : "ЗАКРЫТ"));
                    }))
                    .then(literal("roulette").executes(c -> {
                        GameState.rouletteEnabled = !GameState.rouletteEnabled;
                        GameState.syncAll(c.getSource().getServer());
                        return say(c, "Рулетка: " + (GameState.rouletteEnabled ? "ОТКРЫТА" : "ЗАКРЫТА"));
                    })));

            dispatcher.register(root);
        });
    }

    // ---------------- реализация ----------------

    private static int setHost(CommandContext<ServerCommandSource> c) throws CommandSyntaxException {
        ServerPlayerEntity p = EntityArgumentType.getPlayer(c, "player");
        GameState.host = p.getUuid();
        GameState.balances.remove(p.getUuid());
        p.changeGameMode(GameMode.CREATIVE);
        GameState.syncAll(c.getSource().getServer());
        return say(c, p.getName().getString() + " теперь ВЕДУЩИЙ (креатив, полный контроль). Пульт: клавиша H");
    }

    private static int addPlayer(CommandContext<ServerCommandSource> c) throws CommandSyntaxException {
        ServerPlayerEntity p = EntityArgumentType.getPlayer(c, "player");
        if (GameState.isHost(p.getUuid())) return err(c, "Ведущий не может быть участником");
        if (!GameState.isContestant(p.getUuid()) && GameState.balances.size() >= 4) return err(c, "Уже 4 участника");
        GameState.balances.put(p.getUuid(), GameState.startMoney);
        GameState.names.put(p.getUuid(), p.getName().getString());
        p.changeGameMode(GameMode.ADVENTURE);
        GameState.syncAll(c.getSource().getServer());
        return say(c, p.getName().getString() + " добавлен в участники (" + GameState.balances.size() + "/4)");
    }

    private static int removePlayer(CommandContext<ServerCommandSource> c) throws CommandSyntaxException {
        ServerPlayerEntity p = EntityArgumentType.getPlayer(c, "player");
        GameState.balances.remove(p.getUuid());
        GameState.names.remove(p.getUuid());
        GameState.syncAll(c.getSource().getServer());
        return say(c, p.getName().getString() + " убран из участников");
    }

    private static int start(CommandContext<ServerCommandSource> c, long startMoney) {
        MinecraftServer s = c.getSource().getServer();
        if (GameState.host == null) return err(c, "Сначала назначь ведущего: /ph host <игрок>");
        if (GameState.balances.isEmpty()) return err(c, "Добавь участников: /ph add <игрок>");
        GameState.startMoney = startMoney;
        for (UUID id : GameState.balances.keySet()) GameState.balances.put(id, startMoney);
        GameState.challenge = null;
        GameState.running = true;
        GameState.title(s, "ПЛАТНЫЙ ДОМ", "Цель: " + Fmt.money(GameState.goal), Formatting.GREEN);
        GameState.syncAll(s);
        return 1;
    }

    private static int stop(CommandContext<ServerCommandSource> c) {
        MinecraftServer s = c.getSource().getServer();
        GameState.running = false;
        GameState.challenge = null;
        GameState.frozen.clear();
        GameState.stopTimer();
        GameState.title(s, "ИГРА ОСТАНОВЛЕНА", "", Formatting.RED);
        GameState.syncAll(s);
        return 1;
    }

    private static int status(CommandContext<ServerCommandSource> c) {
        StringBuilder sb = new StringBuilder();
        sb.append("Игра: ").append(GameState.running ? "идёт" : "стоит")
                .append(" | цель ").append(Fmt.money(GameState.goal))
                .append(" | магазин ").append(GameState.shopEnabled ? "вкл" : "выкл")
                .append(" | рулетка ").append(GameState.rouletteEnabled ? "вкл" : "выкл")
                .append("\nПризы: ").append(GameState.split[0]).append("/").append(GameState.split[1]).append("/").append(GameState.split[2]).append("%")
                .append(" | коробок: ").append(ChallengeManager.boxes.size())
                .append(" | финиш: ").append(ChallengeManager.finishPos == null ? "не задан" : "задан");
        for (var e : GameState.balances.entrySet())
            sb.append("\n  ").append(GameState.names.getOrDefault(e.getKey(), "?")).append(": ").append(Fmt.money(e.getValue()));
        if (GameState.challenge != null) sb.append("\nЧеллендж: ").append(GameState.challenge.describe());
        return say(c, sb.toString());
    }

    private static int money(CommandContext<ServerCommandSource> c, String op) throws CommandSyntaxException {
        ServerPlayerEntity p = EntityArgumentType.getPlayer(c, "player");
        long a = LongArgumentType.getLong(c, "amount");
        UUID id = p.getUuid();
        if (!GameState.isContestant(id)) return err(c, "Это не участник");
        MinecraftServer s = c.getSource().getServer();
        switch (op) {
            case "add" -> GameState.addMoney(s, id, a);
            case "take" -> GameState.addMoney(s, id, -a);
            default -> GameState.addMoney(s, id, a - GameState.balance(id));
        }
        return say(c, p.getName().getString() + ": " + Fmt.money(GameState.balance(id)));
    }

    private static int freezeAll(CommandContext<ServerCommandSource> c, boolean on) {
        MinecraftServer s = c.getSource().getServer();
        for (UUID id : GameState.balances.keySet()) {
            ServerPlayerEntity p = s.getPlayerManager().getPlayer(id);
            if (p == null) continue;
            if (on) GameState.freeze(p, -1); else GameState.frozen.remove(id);
        }
        return say(c, on ? "Все участники заморожены" : "Все разморожены");
    }

    private static int freezeOne(CommandContext<ServerCommandSource> c, boolean on) throws CommandSyntaxException {
        ServerPlayerEntity p = EntityArgumentType.getPlayer(c, "player");
        if (on) GameState.freeze(p, -1); else GameState.frozen.remove(p.getUuid());
        return say(c, p.getName().getString() + (on ? " заморожен" : " разморожен"));
    }

    private static int tpAll(CommandContext<ServerCommandSource> c) throws CommandSyntaxException {
        ServerPlayerEntity h = c.getSource().getPlayerOrThrow();
        ServerWorld w = h.getServerWorld();
        MinecraftServer s = c.getSource().getServer();
        List<UUID> ids = new ArrayList<>(GameState.balances.keySet());
        for (UUID id : ids) {
            ServerPlayerEntity p = s.getPlayerManager().getPlayer(id);
            if (p != null) p.teleport(w, h.getX(), h.getY(), h.getZ(), h.getYaw(), h.getPitch());
        }
        return say(c, "Участники телепортированы к тебе");
    }

    private PHCommands() {}
}
