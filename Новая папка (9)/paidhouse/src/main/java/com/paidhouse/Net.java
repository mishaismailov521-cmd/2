package com.paidhouse;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.util.Identifier;

public final class Net {
    public static final Identifier SYNC = new Identifier(PaidHouse.ID, "sync");                       // S2C
    public static final Identifier ROULETTE_RESULT = new Identifier(PaidHouse.ID, "roulette_result"); // S2C
    public static final Identifier ROULETTE_BET = new Identifier(PaidHouse.ID, "roulette_bet");       // C2S
    public static final Identifier SHOP_BUY = new Identifier(PaidHouse.ID, "shop_buy");               // C2S

    public static void registerServer() {
        ServerPlayNetworking.registerGlobalReceiver(ROULETTE_BET, (server, player, handler, buf, sender) -> {
            long bet = buf.readLong();
            server.execute(() -> Roulette.bet(server, player, bet));
        });
        ServerPlayNetworking.registerGlobalReceiver(SHOP_BUY, (server, player, handler, buf, sender) -> {
            String id = buf.readString(64);
            String target = buf.readString(64);
            server.execute(() -> Shop.buy(server, player, id, target));
        });
    }

    private Net() {}
}
