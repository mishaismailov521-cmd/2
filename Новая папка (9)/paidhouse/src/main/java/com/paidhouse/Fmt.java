package com.paidhouse;

import java.util.Locale;

public final class Fmt {
    public static String money(long v) {
        return "$" + String.format(Locale.US, "%,d", v).replace(',', ' ');
    }
    private Fmt() {}
}
