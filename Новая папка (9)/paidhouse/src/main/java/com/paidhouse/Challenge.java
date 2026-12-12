package com.paidhouse;

import net.minecraft.util.math.BlockPos;

import java.util.*;

public class Challenge {
    public enum Type {
        BUTTON("Нажми кнопку первым"),
        PARKOUR("Паркур до финиша"),
        BOXES("Выбери коробку"),
        MANUAL("Особое задание");

        public final String title;
        Type(String title) { this.title = title; }
    }

    public final Type type;
    public final long prize;
    public final List<UUID> order = new ArrayList<>();
    public final Set<BlockPos> prizeBoxes = new HashSet<>();
    public final Set<BlockPos> openedBoxes = new HashSet<>();
    public final Set<UUID> picked = new HashSet<>();

    public Challenge(Type type, long prize) {
        this.type = type;
        this.prize = prize;
    }

    public String describe() {
        return type.title + " · приз " + Fmt.money(prize);
    }
}
