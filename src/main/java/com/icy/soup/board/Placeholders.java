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

    public static String apply(Soup plugin, Player player, String s) {
        if (s.indexOf('%') < 0) return s;
        PlayerData d = plugin.data().get(player);
        int level = plugin.levels().of(d);
        return s.replace("%player_name%", player.getName())
                .replace("%player_kills%", CC.number(d.kills))
                .replace("%killstreak%", CC.number(d.killstreak))
                .replace("%best_killstreak%", CC.number(d.bestStreak))
                .replace("%deaths%", CC.number(d.deaths))
                .replace("%formatted_tokens%", CC.number(d.credits))
                .replace("%level%", plugin.levels().display(level))
                .replace("%kills_to_next%", CC.number(plugin.levels().left(d)))
                .replace("%bounty%", CC.number(plugin.bounties().get(player.getUniqueId())))
                .replace("%max_online%", String.valueOf(Bukkit.getMaxPlayers()))
                .replace("%online%", String.valueOf(online()));
    }

    private static int online() {
        int n = 0;
        for (Player p : Bukkit.getOnlinePlayers()) if (!BoltHook.isVanished(p)) n++;
        return n;
    }
}
