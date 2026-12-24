package com.icy.soup.combat;

import com.icy.soup.Soup;
import com.icy.soup.data.PlayerData;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.util.ArrayList;
import java.util.List;

/** Levels come from kills, and every level needs more kills than the one before; the star colour comes from levels.colors in config.yml. */
public final class Levels {

    private final Soup plugin;

    public Levels(Soup plugin) {
        this.plugin = plugin;
    }

    private int first() {
        return Math.max(1, plugin.config().getInt("levels.first-level-kills", 5));
    }

    private int extra() {
        return Math.max(0, plugin.config().getInt("levels.extra-kills-per-level", 1));
    }

    private int max() {
        return Math.max(1, plugin.config().getInt("levels.max", 1001));
    }

    /** Total kills needed to be this level: first + (first + extra) + (first + 2 * extra) ... */
    static long killsFor(int level, int first, int extra) {
        long n = level - 1;
        return n * first + extra * (n * (n - 1) / 2);
    }

    static int levelAt(long kills, int first, int extra, int max) {
        int low = 1;
        int high = max;
        while (low < high) {
            int mid = (low + high + 1) >>> 1;
            if (killsFor(mid, first, extra) <= kills) low = mid;
            else high = mid - 1;
        }
        return low;
    }

    public int of(PlayerData data) {
        return levelAt(data.kills, first(), extra(), max());
    }

    /** Kills left until the next level, 0 at the highest one. */
    public long left(PlayerData data) {
        int level = of(data);
        return level >= max() ? 0 : killsFor(level + 1, first(), extra()) - data.kills;
    }

    /** 12 -> "&e12" plus a star, with the colour of its range */
    public String display(int level) {
        return color(level) + plugin.config().getString("levels.format", "%level%\u272b").replace("%level%", String.valueOf(level));
    }

    private static final class Range {
        final int from;
        final int to;
        final String color;

        Range(int from, int to, String color) {
            this.from = from;
            this.to = to;
            this.color = color;
        }
    }

    /** levels.colors, read once per load of config.yml. Chat uses this from other threads. */
    private static final class Colors {
        final YamlConfiguration from;
        final List<Range> ranges = new ArrayList<>();

        Colors(YamlConfiguration from) {
            this.from = from;
        }
    }

    private volatile Colors colors;

    private String color(int level) {
        YamlConfiguration config = plugin.config();
        Colors current = colors;
        if (current == null || current.from != config) colors = current = read(config);
        for (Range r : current.ranges) if (level >= r.from && level <= r.to) return r.color;
        return "&7";
    }

    private static Colors read(YamlConfiguration config) {
        Colors out = new Colors(config);
        ConfigurationSection c = config.getConfigurationSection("levels.colors");
        if (c != null) {
            for (String range : c.getKeys(false)) {
                if (!c.isSet(range)) continue; // a built-in range the admin replaced
                String[] p = range.split("-");
                try {
                    int from = Integer.parseInt(p[0].trim());
                    int to = p.length > 1 ? Integer.parseInt(p[1].trim()) : from;
                    out.ranges.add(new Range(from, to, c.getString(range)));
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return out;
    }
}
