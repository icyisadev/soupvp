package com.icy.soup.board;

import com.icy.soup.Soup;
import com.icy.soup.data.PlayerData;
import com.icy.soup.hook.BoltHook;
import com.icy.soup.util.CC;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/** Placeholders shared by scoreboard.yml and tab.yml. */
public final class Placeholders {

    private Placeholders() {
    }

    private static int online;
    private static long countedAt;

    /** Only looks up what the text asks for. */
    public static String apply(Soup plugin, Player player, String s) {
        int start = s.indexOf('%');
        if (start < 0) return s;
        StringBuilder out = new StringBuilder(s.length() + 16);
        int done = 0;
        while (start >= 0) {
            int end = s.indexOf('%', start + 1);
            if (end < 0) break;
            String value = value(plugin, player, s.substring(start + 1, end));
            if (value == null) { // a normal percent sign
                start = end;
                continue;
            }
            out.append(s, done, start).append(value);
            done = end + 1;
            start = s.indexOf('%', done);
        }
        return done == 0 ? s : out.append(s, done, s.length()).toString();
    }

    private static String value(Soup plugin, Player player, String name) {
        PlayerData d = plugin.data().get(player);
        switch (name) {
            case "player_name": return player.getName();
            case "player_kills": return CC.number(d.kills);
            case "killstreak": return CC.number(d.killstreak);
            case "best_killstreak": return CC.number(d.bestStreak);
            case "deaths": return CC.number(d.deaths);
            case "formatted_tokens": return CC.number(d.credits);
            case "level": return plugin.levels().display(plugin.levels().of(d));
            case "kills_to_next": return CC.number(plugin.levels().left(d));
            case "bounty": return CC.number(plugin.bounties().get(player.getUniqueId()));
            case "max_online": return String.valueOf(Bukkit.getMaxPlayers());
            case "online": return String.valueOf(online());
            default: return null;
        }
    }

    /** Asks Bolt about every player, so one count is shared by everyone's scoreboard and tab for a moment. */
    private static int online() {
        long now = System.nanoTime();
        if (countedAt != 0 && now - countedAt < 250_000_000L) return online;
        int n = 0;
        for (Player p : Bukkit.getOnlinePlayers()) if (!BoltHook.isVanished(p)) n++;
        online = n;
        countedAt = now;
        return n;
    }
}
