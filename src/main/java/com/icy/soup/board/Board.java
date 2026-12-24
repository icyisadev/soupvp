package com.icy.soup.board;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** One viewer's sidebar (flicker-free, ported from Mage), rank-coloured nametags and hearts under names. */
final class Board {

    private static final int MAX_LINES = 15;

    private final Player player;
    private final Scoreboard scoreboard = Bukkit.getScoreboardManager().getNewScoreboard();
    private final String[] entries = new String[MAX_LINES];
    private final Team[] lines = new Team[MAX_LINES];
    private final String[] texts = new String[MAX_LINES];
    private final Map<String, String> tags = new HashMap<>();
    private final Map<String, Integer> hearts = new HashMap<>();
    private Objective sidebar;
    private Objective health;
    private int shown;
    /** Has everyone's name colour / health been filled in once? */
    boolean hasNames;
    boolean hasHearts;

    Board(Player player) {
        this.player = player;
        ChatColor[] colors = ChatColor.values();
        for (int i = 0; i < MAX_LINES; i++) entries[i] = colors[i].toString() + ChatColor.RESET;
        player.setScoreboard(scoreboard);
    }

    Player player() {
        return player;
    }

    void hide() {
        if (sidebar == null) return;
        sidebar.unregister();
        sidebar = null;
        shown = 0;
    }

    void sidebar(String title, List<String> text) {
        if (sidebar == null) {
            sidebar = scoreboard.registerNewObjective("soup", "dummy");
            sidebar.setDisplaySlot(DisplaySlot.SIDEBAR);
        }
        if (title.length() > 32) title = title.substring(0, 32);
        if (!title.equals(sidebar.getDisplayName())) sidebar.setDisplayName(title);
        int count = Math.min(MAX_LINES, text.size());
        for (int i = 0; i < count; i++) {
            if (lines[i] == null) {
                lines[i] = scoreboard.registerNewTeam("soup_line_" + i);
                add(lines[i], entries[i]);
            }
            if (!text.get(i).equals(texts[i])) {
                texts[i] = text.get(i);
                String[] split = split(texts[i]);
                if (!split[0].equals(lines[i].getPrefix())) lines[i].setPrefix(split[0]);
                if (!split[1].equals(lines[i].getSuffix())) lines[i].setSuffix(split[1]);
            }
            if (count != shown) sidebar.getScore(entries[i]).setScore(count - i);
        }
        for (int i = count; i < shown; i++) scoreboard.resetScores(entries[i]);
        shown = count;
    }

    /** Colours a name with the rank colour. Players with the same colour share a team. */
    void nametag(String name, String color) {
        if (color.length() > 14) color = color.substring(0, 14);
        if (color.equals(tags.get(name))) return;
        String teamName = "nt" + color.replace(String.valueOf(ChatColor.COLOR_CHAR), "");
        if (teamName.length() > 16) teamName = teamName.substring(0, 16);
        Team team = scoreboard.getTeam(teamName);
        if (team == null) {
            team = scoreboard.registerNewTeam(teamName);
            team.setPrefix(color);
        }
        add(team, name); // moves the name out of its old team
        tags.put(name, color);
    }

    /** "20 (heart)" under the name: 1 heart = 2. */
    void hearts(String name, int value, String symbol) {
        if (health == null) {
            health = scoreboard.registerNewObjective("soup_hp", "dummy");
            health.setDisplayName(symbol);
            health.setDisplaySlot(DisplaySlot.BELOW_NAME);
        }
        Integer old = hearts.put(name, value);
        if (old == null || old != value) health.getScore(name).setScore(value);
    }

    void forget(String name) {
        if (tags.remove(name) != null) {
            for (Team team : scoreboard.getTeams()) if (team.getName().startsWith("nt")) remove(team, name);
        }
        if (hearts.remove(name) != null) scoreboard.resetScores(name);
    }

    @SuppressWarnings("deprecation")
    private static void add(Team team, String entry) {
        try {
            team.addEntry(entry);
        } catch (NoSuchMethodError old) { // 1.7.10
            team.addPlayer(Bukkit.getOfflinePlayer(entry));
        }
    }

    @SuppressWarnings("deprecation")
    private static void remove(Team team, String entry) {
        try {
            team.removeEntry(entry);
        } catch (NoSuchMethodError old) {
            team.removePlayer(Bukkit.getOfflinePlayer(entry));
        }
    }

    /** 16-character prefix + 16-character suffix, never cutting a colour code and carrying colours over. */
    static String[] split(String text) {
        if (text.length() <= 16) return new String[]{text, ""};
        int cut = text.charAt(15) == ChatColor.COLOR_CHAR ? 15 : 16;
        String prefix = text.substring(0, cut);
        String rest = text.substring(cut);
        boolean ownColour = rest.length() > 1 && rest.charAt(0) == ChatColor.COLOR_CHAR
                && ChatColor.getByChar(rest.charAt(1)) != null && ChatColor.getByChar(rest.charAt(1)).isColor();
        // the entry between prefix and suffix ends in a reset, so the suffix needs its colours again
        String suffix = ownColour ? rest : ChatColor.getLastColors(prefix) + rest;
        if (suffix.length() > 16) suffix = suffix.substring(0, 16);
        if (suffix.endsWith(String.valueOf(ChatColor.COLOR_CHAR))) suffix = suffix.substring(0, suffix.length() - 1);
        return new String[]{prefix, suffix};
    }
}
