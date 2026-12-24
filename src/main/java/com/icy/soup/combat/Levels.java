package com.icy.soup.combat;

import com.icy.soup.Soup;
import com.icy.soup.data.PlayerData;
import org.bukkit.configuration.ConfigurationSection;

/** Levels come from kills; the star colour comes from levels.colors in config.yml. */
public final class Levels {

    private final Soup plugin;

    public Levels(Soup plugin) {
        this.plugin = plugin;
    }

    public int of(PlayerData data) {
        int per = Math.max(1, plugin.config().getInt("levels.kills-per-level", 5));
        return Math.min(Math.max(1, plugin.config().getInt("levels.max", 1001)), 1 + data.kills / per);
    }

    /** 12 -> "&e12" plus a star, with the colour of its range */
    public String display(int level) {
        return color(level) + plugin.config().getString("levels.format", "%level%\u272b").replace("%level%", String.valueOf(level));
    }

    private String color(int level) {
        ConfigurationSection c = plugin.config().getConfigurationSection("levels.colors");
        if (c != null) {
            for (String range : c.getKeys(false)) {
                if (!c.isSet(range)) continue; // a built-in range the admin replaced
                String[] p = range.split("-");
                try {
                    int from = Integer.parseInt(p[0].trim());
                    int to = p.length > 1 ? Integer.parseInt(p[1].trim()) : from;
                    if (level >= from && level <= to) return c.getString(range);
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return "&7";
    }
}
