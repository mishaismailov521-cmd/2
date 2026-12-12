package com.paidhouse;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;

public class PaidHouse implements ModInitializer {
    public static final String ID = "paidhouse";

    @Override
    public void onInitialize() {
        Net.registerServer();
        PHCommands.register();
        ChallengeManager.registerEvents();
        ServerTickEvents.END_SERVER_TICK.register(GameState::tick);
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> server.execute(() -> GameState.syncAll(server)));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> GameState.reset());
    }
}
