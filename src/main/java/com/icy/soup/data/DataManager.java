package com.icy.soup.data;

import com.icy.soup.Soup;
import com.icy.soup.util.CC;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/** Loads players while they log in, keeps them in memory, saves on quit and every minute. */
public final class DataManager implements Listener {

    private final Soup plugin;
    private final Map<UUID, PlayerData> loading = new ConcurrentHashMap<>();
    /** Looked up during login and not in the database. */
    private final Set<UUID> unknown = ConcurrentHashMap.newKeySet();
    /** Being kicked because loading failed: must not be saved. */
    private final Set<UUID> failed = ConcurrentHashMap.newKeySet();
    private final Map<UUID, PlayerData> online = new ConcurrentHashMap<>();

    public DataManager(Soup plugin) {
        this.plugin = plugin;
    }

    public void start() {
        for (Player player : Bukkit.getOnlinePlayers()) { // after a /reload
            PlayerData data = null;
            try {
                if (plugin.database().isEnabled()) data = plugin.database().loadBlocking(player.getUniqueId());
            } catch (Exception e) {
                plugin.getLogger().log(Level.SEVERE, "Could not load " + player.getName(), e);
                player.kickPlayer(CC.t(plugin.msg("Data-Error")));
                continue;
            }
            begin(player, data);
        }
        long period = Math.max(10, plugin.config().getInt("database.autosave-seconds", 60)) * 20L;
        Bukkit.getScheduler().runTaskTimer(plugin, this::saveAll, period, period);
    }

    /** Never null for an online player. */
    public PlayerData get(Player player) {
        PlayerData data = online.get(player.getUniqueId());
        if (data == null) data = begin(player, loading.remove(player.getUniqueId()));
        return data;
    }

    public PlayerData getOnline(UUID uuid) {
        return online.get(uuid);
    }

    private PlayerData begin(Player player, PlayerData data) {
        long now = System.currentTimeMillis();
        if (data == null) {
            data = new PlayerData(player.getUniqueId(), player.getName());
            data.credits = plugin.config().getLong("credits.starting", 0);
            data.firstLogin = now;
        }
        data.name = player.getName();
        data.previousLogin = data.lastLogin;
        data.lastLogin = now;
        data.sessionStart = now;
        online.put(player.getUniqueId(), data);
        return data;
    }

    public void saveAll() {
        List<PlayerData> copies = new ArrayList<>();
        for (PlayerData data : online.values()) if (!failed.contains(data.uuid)) copies.add(data.copy());
        plugin.database().save(copies);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPreLogin(AsyncPlayerPreLoginEvent event) {
        if (event.getLoginResult() != AsyncPlayerPreLoginEvent.Result.ALLOWED || !plugin.database().isEnabled()) return;
        try {
            PlayerData data = plugin.database().loadBlocking(event.getUniqueId());
            loading.remove(event.getUniqueId());
            unknown.remove(event.getUniqueId());
            if (data == null) unknown.add(event.getUniqueId());
            else loading.put(event.getUniqueId(), data);
        } catch (Exception e) {
            // letting them in would overwrite their stats with zeros
            plugin.getLogger().log(Level.SEVERE, "Could not load " + event.getName(), e);
            event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER, CC.t(plugin.msg("Data-Error")));
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        PlayerData data = loading.remove(player.getUniqueId());
        boolean isNew = unknown.remove(player.getUniqueId());
        if (data == null && !isNew && plugin.database().isEnabled()) {
            // no pre-login lookup happened (some forks skip it): never assume "new" and overwrite their stats
            try {
                data = plugin.database().loadBlocking(player.getUniqueId());
            } catch (Exception e) {
                plugin.getLogger().log(Level.SEVERE, "Could not load " + player.getName(), e);
                failed.add(player.getUniqueId());
                Bukkit.getScheduler().runTask(plugin, () -> player.kickPlayer(CC.t(plugin.msg("Data-Error"))));
            }
        }
        begin(player, data);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        PlayerData data = online.remove(event.getPlayer().getUniqueId());
        if (failed.remove(event.getPlayer().getUniqueId()) || data == null) return;
        // logging in again while still online: the new session was loaded before this save
        loading.computeIfPresent(data.uuid, (id, old) -> data.copy());
        if (unknown.remove(data.uuid)) loading.put(data.uuid, data.copy());
        List<PlayerData> one = new ArrayList<>();
        one.add(data.copy());
        plugin.database().save(one);
    }
}
