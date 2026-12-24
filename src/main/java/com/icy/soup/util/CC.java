package com.icy.soup.util;

import org.bukkit.ChatColor;
import org.bukkit.command.CommandSender;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Colours and number / time formatting. */
public final class CC {

    private CC() {
    }

    public static String t(String s) {
        return s == null ? "" : ChatColor.translateAlternateColorCodes('&', s);
    }

    public static List<String> t(List<String> lines) {
        List<String> out = new ArrayList<>(lines.size());
        for (String line : lines) out.add(t(line));
        return out;
    }

    public static String strip(String s) {
        return ChatColor.stripColor(t(s));
    }

    public static void send(CommandSender to, String s) {
        if (s != null && !s.isEmpty()) to.sendMessage(t(s));
    }

    /** 12500 -> "12,500" */
    public static String number(long n) {
        return String.format(Locale.US, "%,d", n);
    }

    /** Seconds left, rounded up, as 00:15. */
    public static String clock(long millis) {
        long s = Math.max(0, (millis + 999) / 1000);
        return String.format("%02d:%02d", s / 60, s % 60);
    }

    /** Seconds left, rounded up, as 45s or 1m 5s. */
    public static String words(long millis) {
        long s = Math.max(0, (millis + 999) / 1000);
        return s < 60 ? s + "s" : (s / 60) + "m" + (s % 60 == 0 ? "" : " " + s % 60 + "s");
    }
}
