package com.icy.soup.board;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** Minimal reflection over net.minecraft.server, so no server jar is needed to compile. */
public final class Nms {

    private static Method send;
    private static Method getHandle;
    private static Field playerConnection;

    private Nms() {
    }

    public static String version() {
        String[] p = Bukkit.getServer().getClass().getPackage().getName().split("\\.");
        return p.length > 3 ? p[3] : "";
    }

    public static Class<?> type(String name) throws ClassNotFoundException {
        return Class.forName("net.minecraft.server." + version() + "." + name);
    }

    public static Class<?> craft(String name) throws ClassNotFoundException {
        return Class.forName("org.bukkit.craftbukkit." + version() + "." + name);
    }

    public static Field field(Class<?> type, String name) throws NoSuchFieldException {
        Field f = type.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    public static Object handle(Player player) throws Exception {
        if (getHandle == null) getHandle = player.getClass().getMethod("getHandle");
        return getHandle.invoke(player);
    }

    public static Object connection(Player player) throws Exception {
        Object handle = handle(player);
        if (playerConnection == null) playerConnection = handle.getClass().getField("playerConnection");
        return playerConnection.get(handle);
    }

    public static void send(Player player, Object packet) throws Exception {
        Object connection = connection(player);
        if (connection == null) return;
        if (send == null) send = connection.getClass().getMethod("sendPacket", type("Packet"));
        send.invoke(connection, packet);
    }
}
