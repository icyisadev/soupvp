package com.icy.soup.hook;

import com.icy.soup.util.Reflect;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;

/** Rank colours, chat colours, 2FA lock and rank grants from Flare. Everything has a fallback. */
public final class FlareHook {

    private static Method apply;
    private static Class<?> rankModule;
    private static Class<?> twoFactorModule;

    private FlareHook() {
    }

    public static boolean init() {
        apply = null;
        rankModule = null;
        twoFactorModule = null;
        Plugin flare = plugin();
        if (flare == null) return false;
        ClassLoader loader = flare.getClass().getClassLoader();
        try {
            apply = Class.forName("com.icy.flare.chat.ChatFormat", true, loader).getMethod("apply", String.class, Player.class);
            rankModule = Class.forName("com.icy.flare.modules.ranks.RankModule", true, loader);
            twoFactorModule = Class.forName("com.icy.flare.modules.twofa.TwoFactorModule", true, loader);
        } catch (Throwable ignored) {
            // an older / newer Flare: use what was found
        }
        return apply != null;
    }

    private static Plugin plugin() {
        Plugin flare = Bukkit.getPluginManager().getPlugin("Flare");
        return flare != null && flare.isEnabled() ? flare : null;
    }

    /** Fills Flare's {prefix} {rank_prefix} {rank_color} {rank_suffix} {tag} {chatcolor}. "" without Flare. */
    public static String apply(String template, Player player) {
        if (apply == null || plugin() == null) return "";
        try {
            Object out = apply.invoke(null, template, player);
            return out == null ? "" : (String) out;
        } catch (Throwable t) {
            return "";
        }
    }

    public static String rankColor(Player player) {
        String color = apply("{rank_color}", player);
        return color.isEmpty() ? "&f" : color;
    }

    /** Flare swaps the inventory for a QR map while an OP sets up 2FA, so Soup must not touch it. */
    public static boolean isLocked(Player player) {
        Object module = module(twoFactorModule);
        if (module == null) return false;
        try {
            return Boolean.TRUE.equals(Reflect.call(module, "isLocked", player));
        } catch (Throwable t) {
            return false;
        }
    }

    /** {rank name, time it was granted (0 = unknown / default rank)} */
    public static Object[] lastRank(Player player) {
        Object module = module(rankModule);
        if (module == null) return null;
        try {
            Object profile = Reflect.call(Reflect.call(plugin(), "profiles"), "get", player);
            if (profile == null) return null;
            Object rank = Reflect.call(module, "topRank", profile);
            if (rank == null) return null;
            Object grant = Reflect.call(module, "topGrant", profile);
            return new Object[]{Reflect.call(rank, "getName"), grant == null ? 0L : Reflect.call(grant, "getAddedAt")};
        } catch (Throwable t) {
            return null;
        }
    }

    private static Object module(Class<?> type) {
        Plugin flare = plugin();
        if (flare == null || type == null) return null;
        try {
            Object modules = Reflect.call(flare, "modules");
            return modules == null ? null : Reflect.call(modules, "get", type);
        } catch (Throwable t) {
            return null;
        }
    }
}
