package com.icy.soup.lunar;

import com.icy.soup.Soup;
import com.icy.soup.claim.Claim;
import com.icy.soup.util.ClientVersion;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Which borders and timers Lunar players should see. How they are sent is up to the class below it.
 * Public, because Bukkit skips event handlers inherited from a class that isn't.
 */
public abstract class LunarBase implements LunarHook, Listener {

    private static final ItemStack SOUP = new ItemStack(Material.MUSHROOM_SOUP);
    private static final ItemStack SWORD = new ItemStack(Material.DIAMOND_SWORD);
    private static final ItemStack COMPASS = new ItemStack(Material.COMPASS);
    /** 1.12.2: Lunar has no borders on newer versions. */
    private static final int LAST_WITH_BORDERS = 340;

    protected final Soup plugin;
    private final Map<UUID, Set<String>> shown = new HashMap<>();
    /** viewer -> timer id -> when it ends, as last sent */
    private final Map<UUID, Map<String, Long>> sent = new HashMap<>();
    private final Map<UUID, Boolean> canSeeBorders = new HashMap<>();

    LunarBase(Soup plugin) {
        this.plugin = plugin;
    }

    /** Online players on Lunar Client. */
    protected abstract Collection<Player> viewers();

    protected abstract boolean isLunar(Player player);

    protected abstract void showBorder(Player player, String id, String world, Color color, int minX, int minZ, int maxX, int maxZ);

    protected abstract void hideBorder(Player player, String id);

    protected abstract void showCooldown(Player player, Timer timer);

    protected abstract void hideCooldown(Player player, String id);

    @Override
    public void start() {
        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getScheduler().runTaskTimer(plugin, this::tickBorders, 5L, 5L);
        Bukkit.getScheduler().runTaskTimer(plugin, this::tickCooldowns, 3L, 3L);
    }

    @Override
    public void stop() {
        for (Player player : viewers()) {
            for (String id : shown.getOrDefault(player.getUniqueId(), new HashSet<>())) hideBorder(player, id);
            for (String id : sent.getOrDefault(player.getUniqueId(), new HashMap<>()).keySet()) hideCooldown(player, id);
        }
        shown.clear();
        sent.clear();
    }

    // ------------------------------------------------------------------ border

    @Override
    public boolean showsBorder(Player player) {
        if (!plugin.config().getBoolean("lunar.border.enabled", true) || !isLunar(player)) return false;
        return canSeeBorders.computeIfAbsent(player.getUniqueId(), u -> ClientVersion.of(player) <= LAST_WITH_BORDERS);
    }

    private void tickBorders() {
        for (Player player : viewers()) {
            Map<String, Claim> wanted = new HashMap<>();
            if (showsBorder(player) && plugin.border().isBlocked(player)) {
                for (Claim c : plugin.claims().spawns()) if (c.world.equals(player.getWorld().getName())) wanted.put(c.id(), c);
            }
            Set<String> current = shown.computeIfAbsent(player.getUniqueId(), k -> new HashSet<>());
            current.removeIf(id -> {
                if (wanted.containsKey(id)) return false;
                hideBorder(player, id);
                return true;
            });
            for (Map.Entry<String, Claim> e : wanted.entrySet()) {
                if (!current.add(e.getKey())) continue;
                Claim c = e.getValue();
                int min = plugin.config().getInt("lunar.border.min-offset", 0);
                int max = plugin.config().getInt("lunar.border.max-offset", 0);
                showBorder(player, e.getKey(), c.world, color(), c.minX + min, c.minZ + min, c.maxX + max, c.maxZ + max);
            }
        }
    }

    private Color color() {
        try {
            return Color.decode(plugin.config().getString("lunar.border.color", "#FF5555").trim());
        } catch (NumberFormatException e) {
            return new Color(0xFF5555);
        }
    }

    // ------------------------------------------------------------------ cooldowns

    private boolean on(String what) {
        return plugin.config().getBoolean("lunar.cooldowns.enabled", true) && plugin.config().getBoolean("lunar.cooldowns." + what, true);
    }

    @Override
    public boolean showsCooldowns(Player player) {
        return on("abilities") && isLunar(player);
    }

    private List<Timer> timers(Player player) {
        List<Timer> out = new ArrayList<>();
        if (on("abilities")) out.addAll(plugin.abilities().timers(player));
        if (on("perks")) out.addAll(plugin.perks().timers(player));
        if (on("refill")) out.add(new Timer("soup-refill", plugin.refill().left(player), SOUP));
        if (on("combat")) out.add(new Timer("soup-combat", plugin.combat().left(player), SWORD));
        if (on("spawn")) out.add(new Timer("soup-spawn", plugin.spawn().warmupLeft(player), COMPASS));
        out.removeIf(t -> t.left <= 0);
        return out;
    }

    /** Lunar counts down by itself, so a timer is only sent when it starts, restarts or stops early. */
    private void tickCooldowns() {
        long now = System.currentTimeMillis();
        for (Player player : viewers()) {
            Map<String, Long> before = sent.computeIfAbsent(player.getUniqueId(), k -> new HashMap<>());
            Set<String> running = new HashSet<>();
            for (Timer t : timers(player)) {
                running.add(t.id);
                Long ends = before.get(t.id);
                if (ends != null && Math.abs(ends - now - t.left) < 500) continue;
                showCooldown(player, t);
                before.put(t.id, now + t.left);
            }
            before.keySet().removeIf(id -> {
                if (running.contains(id)) return false;
                hideCooldown(player, id);
                return true;
            });
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        shown.remove(uuid);
        sent.remove(uuid);
        canSeeBorders.remove(uuid);
    }
}
