package com.icy.soup.hook;

import com.icy.soup.util.Reflect;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.List;
import java.util.UUID;

/** Staff mode, vanish, freeze and punishment history from Bolt. */
public final class BoltHook {

    private BoltHook() {
    }

    private static Plugin plugin() {
        Plugin bolt = Bukkit.getPluginManager().getPlugin("Bolt");
        return bolt != null && bolt.isEnabled() ? bolt : null;
    }

    public static boolean isStaffMode(Player player) {
        return staff("isInStaffMode", player.getUniqueId());
    }

    public static boolean isVanished(Player player) {
        return staff("isVanished", player.getUniqueId());
    }

    private static boolean staff(String method, UUID uuid) {
        Plugin bolt = plugin();
        if (bolt == null) return false;
        try {
            Object manager = Reflect.call(bolt, "staffMode");
            return manager != null && Boolean.TRUE.equals(Reflect.call(manager, method, uuid));
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean isFrozen(Player player) {
        Plugin bolt = plugin();
        if (bolt == null) return false;
        try {
            Object manager = Reflect.call(bolt, "freeze");
            return manager != null && Boolean.TRUE.equals(Reflect.call(manager, "isFrozen", player));
        } catch (Throwable t) {
            return false;
        }
    }

    /** Newest ban / blacklist / mute / kick as {type, reason, time}, or null when there is none. */
    public static Object[] lastPunishment(UUID uuid) {
        Plugin bolt = plugin();
        if (bolt == null) return null;
        try {
            Object data = Reflect.call(Reflect.call(bolt, "store"), "getCached", uuid);
            if (data == null) return null;
            Object[] newest = null;
            for (Object p : (List<?>) Reflect.call(data, "snapshot")) {
                String type = String.valueOf(p.getClass().getField("type").get(p));
                if (!type.equals("BAN") && !type.equals("BLACKLIST") && !type.equals("MUTE") && !type.equals("KICK")) continue;
                long created = p.getClass().getField("created").getLong(p);
                if (newest == null || created > (long) newest[2]) {
                    newest = new Object[]{type, String.valueOf(p.getClass().getField("reason").get(p)), created};
                }
            }
            return newest;
        } catch (Throwable t) {
            return null;
        }
    }
}
