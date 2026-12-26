package com.icy.soup.perk;

import com.icy.soup.Soup;
import com.icy.soup.data.PlayerData;
import com.icy.soup.lunar.Timer;
import com.icy.soup.menu.Menu;
import com.icy.soup.spawn.SpawnManager;
import com.icy.soup.util.CC;
import com.icy.soup.util.ConfigFile;
import com.icy.soup.util.Items;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffectType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/** perks.yml: bought once with credits, then turned on and off in the Perks menu. */
public final class PerkManager implements Listener {

    private static final String[] NEW = {"sore-loser", "stunt-devil", "elemental-switch", "regeneration", "relinquish",
            "automatic-soup", "killstreak-saver"};
    private static final Random RANDOM = new Random();

    private final Soup plugin;
    private final ConfigFile file;
    /** player -> perk -> when its effect runs out */
    private final Map<UUID, Map<String, Long>> running = new HashMap<>();

    public PerkManager(Soup plugin) {
        this.plugin = plugin;
        this.file = new ConfigFile(plugin, "perks.yml", true);
        file.upgrade(2, y -> {
            for (String id : NEW) if (!y.isSet("perks." + id)) file.copyDefault("perks." + id);
        });
    }

    public void start() {
        Bukkit.getScheduler().runTaskTimer(plugin, this::tickWater, 10L, 10L);
    }

    public void load() {
        file.reload();
    }

    private ConfigurationSection perk(String id) {
        // checked first: Bukkit brings a deleted perk back from the built-in file when asked for its section
        return file.get().isSet("perks." + id) ? file.get().getConfigurationSection("perks." + id) : null;
    }

    public boolean has(Player player, String id) {
        if (!plugin.data().get(player).activePerks.contains(id)) return false;
        ConfigurationSection c = perk(id);
        return c != null && c.getBoolean("enabled", true);
    }

    public void openMenu(Player player) {
        Menu menu = new Menu(plugin.config().getString("spawn-items.perks.menu-title", "&8Perks"), 36);
        fill(menu, player);
        menu.open(player);
    }

    private void fill(Menu menu, Player player) {
        PlayerData data = plugin.data().get(player);
        ConfigurationSection root = file.get().getConfigurationSection("perks");
        if (root == null) return;
        for (String id : root.getKeys(false)) {
            ConfigurationSection c = perk(id);
            if (c == null || !c.getBoolean("enabled", true)) continue;
            boolean owned = data.ownedPerks.contains(id) || c.getLong("price") <= 0;
            boolean active = data.activePerks.contains(id);
            List<String> lore = new ArrayList<>(c.getStringList("lore"));
            lore.replaceAll(l -> l.replace("%value%", c.getString("value", "")));
            lore.add("");
            if (active) lore.add("&aEnabled &7(click to disable)");
            else if (owned) lore.add("&eClick to enable");
            else {
                lore.add("&fPrice: &b" + CC.number(c.getLong("price")) + " credits");
                lore.add(data.credits >= c.getLong("price") ? "&eClick to buy" : "&cYou can't afford this");
            }
            Material type = Material.matchMaterial(c.getString("icon", "PAPER"));
            ItemStack icon = Items.of(type == null ? Material.PAPER : type, 0, c.getString("name", id), lore);
            if (active) Items.glow(icon);
            int slot = c.getInt("slot", -1);
            if (slot < 0 || slot >= 36) continue;
            menu.set(slot, icon, e -> {
                click(player, id, c);
                fill(menu, player);
            });
        }
    }

    private void click(Player player, String id, ConfigurationSection c) {
        PlayerData data = plugin.data().get(player);
        String name = c.getString("name", id);
        long price = c.getLong("price");
        if (data.activePerks.remove(id)) {
            plugin.send(player, "Perk-Disabled", "%perk%", name);
            return;
        }
        if (price > 0 && !data.ownedPerks.contains(id)) {
            if (data.credits < price) {
                plugin.send(player, "Not-Enough-Credits");
                return;
            }
            data.credits -= price;
            data.ownedPerks.add(id);
            plugin.send(player, "Perk-Bought", "%perk%", name, "%price%", CC.number(price));
        }
        int max = Math.max(1, file.get().getInt("max-active", 2));
        long activeNow = data.activePerks.stream().filter(p -> perk(p) != null).count();
        if (activeNow >= max) {
            plugin.send(player, "Perk-Limit", "%max%", String.valueOf(max));
            return;
        }
        data.activePerks.add(id);
        plugin.send(player, "Perk-Enabled", "%perk%", name);
    }

    // ------------------------------------------------------------------ effects

    /** Credits for a kill after the greed perk. */
    public long killCredits(Player killer, long base) {
        return has(killer, "greed") ? base + Math.round(base * perk("greed").getDouble("value", 50) / 100.0) : base;
    }

    public void onKill(Player killer) {
        if (killer.isDead()) return;
        if (has(killer, "vampire")) {
            killer.setHealth(Math.min(killer.getMaxHealth(), killer.getHealth() + perk("vampire").getDouble("value", 8)));
        }
        if (has(killer, "rush")) {
            timed(killer, "rush", PotionEffectType.SPEED, perk("rush").getInt("value", 8), 1);
        }
        if (has(killer, "rage")) {
            timed(killer, "rage", PotionEffectType.INCREASE_DAMAGE, perk("rage").getInt("value", 4), 0);
        }
        if (has(killer, "regeneration")) {
            timed(killer, "regeneration", PotionEffectType.REGENERATION, perk("regeneration").getInt("value", 5), 1);
        }
        if (has(killer, "scavenger")) {
            // full bowls first, then empty slots
            int left = perk("scavenger").getInt("value", 6);
            for (int i = 0; i < 36 && left > 0; i++) {
                ItemStack item = killer.getInventory().getItem(i);
                if (Items.isEmpty(item) || (item.getType() == Material.BOWL && item.getAmount() == 1)) {
                    killer.getInventory().setItem(i, new ItemStack(Material.MUSHROOM_SOUP));
                    left--;
                }
            }
            killer.updateInventory();
        }
    }

    private void timed(Player player, String id, PotionEffectType type, int seconds, int amplifier) {
        if (!plugin.abilities().effect(player, type, seconds * 20, amplifier)) return;
        running.computeIfAbsent(player.getUniqueId(), u -> new HashMap<>()).put(id, System.currentTimeMillis() + seconds * 1000L);
    }

    /** Perk effects that are running, for Lunar Client. */
    public List<Timer> timers(Player player) {
        List<Timer> out = new ArrayList<>();
        Map<String, Long> map = running.get(player.getUniqueId());
        if (map == null) return out;
        long now = System.currentTimeMillis();
        map.values().removeIf(until -> until <= now);
        for (Map.Entry<String, Long> e : map.entrySet()) {
            ConfigurationSection c = perk(e.getKey());
            Material icon = c == null ? null : Material.matchMaterial(c.getString("icon", "PAPER"));
            out.add(new Timer("soup-perk-" + e.getKey(), e.getValue() - now, new ItemStack(icon == null ? Material.PAPER : icon)));
        }
        return out;
    }

    public void clearTimers(Player player) {
        running.remove(player.getUniqueId());
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        clearTimers(event.getEntity());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        clearTimers(event.getPlayer());
    }

    /** Sore Loser: a random message in chat, sent like the player typed it so mutes still count. */
    public void onKilledBy(Player victim, Player killer) {
        if (!has(victim, "sore-loser")) return;
        List<String> messages = perk("sore-loser").getStringList("messages");
        if (messages.isEmpty()) return;
        String message = messages.get(RANDOM.nextInt(messages.size())).replace("%killer%", killer.getName());
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (victim.isOnline() && !message.startsWith("/")) victim.chat(message);
        });
    }

    /** Killstreak Saver: used up by keeping the streak. */
    public boolean saveStreak(Player victim) {
        PlayerData data = plugin.data().get(victim);
        if (data.killstreak <= 0 || !has(victim, "killstreak-saver")) return false;
        data.activePerks.remove("killstreak-saver");
        data.ownedPerks.remove("killstreak-saver");
        plugin.send(victim, "Killstreak-Saved", "%killstreak%", CC.number(data.killstreak));
        return true;
    }

    private boolean fighting(Player player) {
        return plugin.spawn().state(player) == SpawnManager.State.FIGHT && !plugin.spawn().isExempt(player);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player) || !(event.getEntity() instanceof Player)) return;
        Player player = (Player) event.getDamager();
        if (!has(player, "relinquish") || RANDOM.nextDouble() * 100 >= perk("relinquish").getDouble("value", 20)) return;
        int slot = player.getInventory().first(Material.BOWL);
        if (slot < 0) return;
        ItemStack bowls = player.getInventory().getItem(slot);
        if (bowls.getAmount() > 1) bowls.setAmount(bowls.getAmount() - 1);
        player.getInventory().setItem(slot, bowls.getAmount() > 1 ? bowls : null);
    }

    /** Elemental Switch: lava is harmless ... */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onLava(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player)) return;
        Player player = (Player) event.getEntity();
        boolean lava = event.getCause() == EntityDamageEvent.DamageCause.LAVA;
        if (!lava && (event.getCause() != EntityDamageEvent.DamageCause.FIRE_TICK || !isIn(player, Material.LAVA, Material.STATIONARY_LAVA))) return;
        if (!fighting(player) || !has(player, "elemental-switch")) return;
        event.setCancelled(true);
        player.setFireTicks(0);
    }

    /** ... and water burns. */
    private void tickWater() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (has(player, "elemental-switch") && isIn(player, Material.WATER, Material.STATIONARY_WATER) && fighting(player)
                    && !plugin.claims().isSpawn(player.getLocation())) {
                player.damage(perk("elemental-switch").getDouble("value", 4));
            }
        }
    }

    private static boolean isIn(Player player, Material a, Material b) {
        Material feet = player.getLocation().getBlock().getType();
        return feet == a || feet == b;
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onFall(EntityDamageEvent event) {
        if (event.getCause() != EntityDamageEvent.DamageCause.FALL || !(event.getEntity() instanceof Player)) return;
        Player player = (Player) event.getEntity();
        if (has(player, "stunt-devil") && RANDOM.nextDouble() * 100 < perk("stunt-devil").getDouble("value", 50)) {
            event.setCancelled(true);
        } else if (has(player, "featherweight")) {
            event.setDamage(event.getDamage() * (1 - Math.min(100, perk("featherweight").getDouble("value", 75)) / 100.0));
        }
    }
}
