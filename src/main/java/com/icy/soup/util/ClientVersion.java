package com.icy.soup.util;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.lang.reflect.Method;

/** Protocol version of a player's client: 47 = 1.8, 4 / 5 = 1.7, -1 = unknown (treated as 1.8). Same as Mage. */
public final class ClientVersion {

    private ClientVersion() {
    }

    public static int of(Player player) {
        try {
            if (Bukkit.getPluginManager().isPluginEnabled("ViaVersion")) {
                Class<?> via = Class.forName("com.viaversion.viaversion.api.Via");
                Object api = via.getMethod("getAPI").invoke(null);
                return (int) api.getClass().getMethod("getPlayerVersion", Object.class).invoke(api, player);
            }
        } catch (Throwable ignored) {
        }
        try {
            if (Bukkit.getPluginManager().isPluginEnabled("ProtocolSupport")) {
                Object version = Class.forName("protocolsupport.api.ProtocolSupportAPI")
                        .getMethod("getProtocolVersion", Player.class).invoke(null, player);
                return (int) version.getClass().getMethod("getId").invoke(version);
            }
        } catch (Throwable ignored) {
        }
        try {
            Object handle = player.getClass().getMethod("getHandle").invoke(player);
            Object connection = handle.getClass().getField("playerConnection").get(handle);
            Object network = connection.getClass().getField("networkManager").get(connection);
            for (String name : new String[]{"getVersion", "getProtocolVersion"}) {
                try {
                    Method method = network.getClass().getMethod(name);
                    Object value = method.invoke(network);
                    if (value instanceof Number) return ((Number) value).intValue();
                } catch (NoSuchMethodException ignored) {
                }
            }
        } catch (Throwable ignored) {
        }
        return -1;
    }

    public static boolean isLegacy(Player player) {
        int version = of(player);
        return version >= 0 && version < 47;
    }
}
