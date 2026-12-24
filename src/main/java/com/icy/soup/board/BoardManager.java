package com.icy.soup.board;

import com.icy.soup.Soup;
import com.icy.soup.hook.FlareHook;
import com.icy.soup.util.CC;
import com.icy.soup.util.ConfigFile;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** scoreboard.yml, nametags and hearts. */
public final class BoardManager implements Listener {

    private final Soup plugin;
    private final ConfigFile file;
    private final Map<UUID, Board> boards = new HashMap<>();
    /** What every board already shows, so that only changes go around. */
    private final Map<String, Integer> health = new HashMap<>();
    private final Map<String, String> colors = new HashMap<>();
    private int ticks;

    public BoardManager(Soup plugin) {
        this.plugin = plugin;
        this.file = new ConfigFile(plugin, "scoreboard.yml", true);
        file.upgrade(2, y -> {
            List<String> lines = new ArrayList<>(y.getStringList("lines"));
            if (lines.contains("%primary%")) return;
            int at = lines.indexOf("%combattag%");
            if (at < 0) return;
            lines.addAll(at + 1, java.util.Arrays.asList("%primary%", "%secondary%"));
            y.set("lines", lines);
        });
    }

    public void load() {
        file.reload();
    }

    public void start() {
        for (Player p : Bukkit.getOnlinePlayers()) boards.put(p.getUniqueId(), new Board(p));
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 2L, 2L);
    }

    public void stop() {
        for (Board b : boards.values()) b.player().setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
        boards.clear();
        health.clear();
        colors.clear();
    }

    private void tick() {
        ticks += 2;
        YamlConfiguration y = file.get();
        boolean sidebar = ticks % 4 == 0;
        boolean names = ticks % 20 == 0;
        boolean hearts = y.getBoolean("nametags.hearts", true);
        String symbol = CC.t(y.getString("nametags.heart-symbol", "&c\u2764"));
        if (names && y.getBoolean("nametags.enabled", true)) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                String color = CC.t(FlareHook.rankColor(p));
                if (color.equals(colors.put(p.getName(), color))) continue;
                for (Board b : boards.values()) if (b.hasNames) b.nametag(p.getName(), color);
            }
            for (Board b : boards.values()) {
                if (b.hasNames) continue;
                b.hasNames = true;
                for (Map.Entry<String, String> e : colors.entrySet()) b.nametag(e.getKey(), e.getValue());
            }
        }
        if (hearts) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                int now = (int) Math.ceil(p.getHealth());
                Integer before = health.put(p.getName(), now);
                if (before != null && before == now) continue;
                for (Board b : boards.values()) if (b.hasHearts) b.hearts(p.getName(), now, symbol);
            }
            for (Board b : boards.values()) {
                if (b.hasHearts) continue;
                b.hasHearts = true;
                for (Map.Entry<String, Integer> e : health.entrySet()) b.hearts(e.getKey(), e.getValue(), symbol);
            }
        }
        if (!sidebar) return;
        boolean enabled = y.getBoolean("enabled", true);
        String title = y.getString("title", "&b&lSoupPvP");
        List<String> lines = y.getStringList("lines");
        for (Board b : boards.values()) {
            if (enabled) render(b, y, title, lines);
            else b.hide();
        }
    }

    private void render(Board board, YamlConfiguration y, String title, List<String> lines) {
        Player player = board.player();
        List<String> out = new ArrayList<>();
        for (String line : lines) {
            // these lines only exist while their timer runs
            if (line.contains("%combattag%")) {
                long left = plugin.combat().left(player);
                if (left > 0) out.add(CC.t(line.replace("%combattag%", y.getString("formats.combattag", "").replace("%time%", CC.clock(left)))));
            } else if (line.contains("%primary%") || line.contains("%secondary%")) {
                if (plugin.lunar().showsCooldowns(player)) continue; // on their screen already
                String which = line.contains("%primary%") ? "primary" : "secondary";
                long left = plugin.abilities().left(player, which.equals("primary") ? 0 : 1);
                if (left > 0) out.add(CC.t(line.replace("%" + which + "%", y.getString("formats." + which, "").replace("%time%", CC.clock(left)))));
            } else if (line.contains("%spawn%")) {
                long left = plugin.spawn().warmupLeft(player);
                if (left > 0) out.add(CC.t(line.replace("%spawn%", y.getString("formats.spawn", "").replace("%time%", CC.clock(left)))));
            } else {
                out.add(CC.t(Placeholders.apply(plugin, player, line)));
            }
        }
        board.sidebar(CC.t(Placeholders.apply(plugin, player, title)), out);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onJoin(PlayerJoinEvent event) {
        boards.put(event.getPlayer().getUniqueId(), new Board(event.getPlayer()));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        boards.remove(event.getPlayer().getUniqueId());
        health.remove(event.getPlayer().getName());
        colors.remove(event.getPlayer().getName());
        for (Board b : boards.values()) b.forget(event.getPlayer().getName());
    }
}
