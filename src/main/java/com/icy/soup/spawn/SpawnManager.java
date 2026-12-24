package com.icy.soup.spawn;

import com.icy.soup.Soup;
import com.icy.soup.hook.BoltHook;
import com.icy.soup.hook.FlareHook;
import com.icy.soup.util.ConfigFile;
import com.icy.soup.util.Items;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerPickupItemEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Spawn point, /spawn countdown, the spawn hotbar, and the switch between "in spawn" (hotbar)
 * and "fighting" (kit).
 */
public final class SpawnManager implements Listener {

    public enum State {
        SPAWN, FIGHT
    }

    private static final String[] ITEMS = {"kit-selector", "previous-kit", "perks", "profile"};

    private static final class Warmup {
        final Location from;
        final long ends;

        Warmup(Location from, long ends) {
            this.from = from;
            this.ends = ends;
        }
    }

    private final Soup plugin;
    private final ConfigFile file;
    private final Map<UUID, State> states = new HashMap<>();
    private final Map<UUID, Warmup> warmups = new HashMap<>();
    /** Players who just left spawn: their first landing doesn't hurt. */
    private final Map<UUID, Long> safeLanding = new HashMap<>();

    public SpawnManager(Soup plugin) {
        this.plugin = plugin;
        this.file = new ConfigFile(plugin, "spawn.yml");
    }

    public void start() {
        Bukkit.getScheduler().runTaskTimer(plugin, this::tickWarmups, 2L, 2L);
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (Player p : Bukkit.getOnlinePlayers()) evaluate(p, p.getLocation());
        }, 10L, 10L);
        for (Player p : Bukkit.getOnlinePlayers()) { // after a /reload: keep whatever they are doing
            states.put(p.getUniqueId(), plugin.claims().spawns().isEmpty() || plugin.claims().isSpawn(p.getLocation()) ? State.SPAWN : State.FIGHT);
        }
    }

    // ------------------------------------------------------------------ location

    public Location location() {
        YamlConfiguration y = file.get();
        World world = Bukkit.getWorld(y.getString("spawn.world", ""));
        if (world == null) return null;
        return new Location(world, y.getDouble("spawn.x"), y.getDouble("spawn.y"), y.getDouble("spawn.z"),
                (float) y.getDouble("spawn.yaw"), (float) y.getDouble("spawn.pitch"));
    }

    public void setLocation(Location l) {
        YamlConfiguration y = file.get();
        y.set("spawn.world", l.getWorld().getName());
        y.set("spawn.x", l.getX());
        y.set("spawn.y", l.getY());
        y.set("spawn.z", l.getZ());
        y.set("spawn.yaw", l.getYaw());
        y.set("spawn.pitch", l.getPitch());
        file.save();
    }

    // ------------------------------------------------------------------ /spawn

    public void startWarmup(Player player) {
        if (location() == null) {
            plugin.send(player, "Spawn-Not-Set");
            return;
        }
        if (warmups.containsKey(player.getUniqueId())) return;
        long millis = Math.round(plugin.config().getDouble("spawn.delay-seconds", 5) * 1000);
        warmups.put(player.getUniqueId(), new Warmup(player.getLocation(), System.currentTimeMillis() + millis));
        plugin.send(player, "Spawn-Warmup", "%time%", com.icy.soup.util.CC.words(millis));
    }

    /** Milliseconds until the teleport, 0 when there is none. */
    public long warmupLeft(Player player) {
        Warmup w = warmups.get(player.getUniqueId());
        return w == null ? 0 : Math.max(1, w.ends - System.currentTimeMillis());
    }

    public void cancelWarmup(Player player, String message) {
        if (warmups.remove(player.getUniqueId()) != null) plugin.send(player, message);
    }

    private void tickWarmups() {
        for (UUID uuid : warmups.keySet().toArray(new UUID[0])) {
            Player player = Bukkit.getPlayer(uuid);
            Warmup w = warmups.get(uuid);
            if (player == null) {
                warmups.remove(uuid);
            } else if (moved(w.from, player.getLocation())) {
                cancelWarmup(player, "Moved");
            } else if (System.currentTimeMillis() >= w.ends) {
                warmups.remove(uuid);
                Location spawn = location();
                if (spawn != null && player.teleport(spawn)) {
                    toSpawn(player);
                    plugin.send(player, "Spawn");
                }
            }
        }
    }

    /** Looking around is fine, walking or being pushed is not. */
    private static boolean moved(Location a, Location b) {
        return !a.getWorld().equals(b.getWorld()) || a.distanceSquared(b) > 0.04;
    }

    // ------------------------------------------------------------------ state

    public State state(Player player) {
        return states.get(player.getUniqueId());
    }

    /** Staff mode, builders, dead players and Flare's 2FA setup are left completely alone. */
    public boolean isExempt(Player player) {
        return (player.getGameMode() != GameMode.SURVIVAL && player.getGameMode() != GameMode.ADVENTURE)
                || player.isDead() || BoltHook.isStaffMode(player) || FlareHook.isLocked(player);
    }

    private void evaluate(Player player, Location at) {
        State state = state(player);
        // Without a spawn claim there is no edge to walk over, so everyone just keeps the hotbar.
        boolean inSpawn = plugin.claims().spawns().isEmpty() ? state != State.FIGHT : plugin.claims().isSpawn(at);
        if (inSpawn) {
            if (state != State.SPAWN || !isItem(player.getInventory().getItem(slot("kit-selector")), "kit-selector")) toSpawn(player);
        } else if (state != State.FIGHT && !isExempt(player)) {
            toFight(player);
        }
    }

    /** Heals and hands out the spawn hotbar. */
    public void toSpawn(Player player) {
        if (isExempt(player)) return;
        states.put(player.getUniqueId(), State.SPAWN);
        plugin.abilities().setKit(player, null);
        safeLanding.remove(player.getUniqueId());
        boolean wand = hasWand(player);
        player.getInventory().clear();
        player.getInventory().setArmorContents(new ItemStack[4]);
        for (PotionEffect e : new java.util.ArrayList<>(player.getActivePotionEffects())) player.removePotionEffect(e.getType());
        player.setHealth(player.getMaxHealth());
        player.setFoodLevel(20);
        player.setSaturation(20f);
        player.setFireTicks(0);
        player.setFallDistance(0f);
        for (String key : ITEMS) player.getInventory().setItem(slot(key), item(key, player));
        if (wand) returnWand(player);
        player.updateInventory();
    }

    private void toFight(Player player) {
        states.put(player.getUniqueId(), State.FIGHT);
        plugin.profiles().close(player);
        if (player.getOpenInventory().getTopInventory().getHolder() instanceof com.icy.soup.menu.Menu) player.closeInventory();
        if (plugin.config().getBoolean("spawn.no-fall-damage-when-leaving", true)) {
            safeLanding.put(player.getUniqueId(), System.currentTimeMillis() + 10_000L);
        }
        boolean wand = hasWand(player);
        plugin.kits().equip(player);
        if (wand) returnWand(player);
    }

    /** Admins claiming in survival keep their wand when the inventory is swapped. */
    private boolean hasWand(Player player) {
        for (ItemStack item : player.getInventory().getContents()) if (plugin.claims().isWand(item)) return true;
        return false;
    }

    private void returnWand(Player player) {
        player.getInventory().setItem(8, plugin.claims().wand());
    }

    // ------------------------------------------------------------------ hotbar items

    private int slot(String key) {
        return Math.max(0, Math.min(8, plugin.config().getInt("spawn-items." + key + ".slot")));
    }

    private ItemStack item(String key, Player player) {
        ConfigurationSection c = plugin.config().getConfigurationSection("spawn-items." + key);
        if (key.equals("profile")) return Items.head(player.getName(), c.getString("name"), c.getStringList("lore"));
        Material type = Material.matchMaterial(c.getString("material", "STONE"));
        return Items.of(type == null ? Material.STONE : type, 0, c.getString("name"), c.getStringList("lore"));
    }

    private boolean isItem(ItemStack item, String key) {
        if (Items.isEmpty(item)) return false;
        String path = "spawn-items." + key;
        Material type = key.equals("profile") ? Material.SKULL_ITEM : Material.matchMaterial(plugin.config().getString(path + ".material", "STONE"));
        return item.getType() == type && item.hasItemMeta() && item.getItemMeta().hasDisplayName() && item.getItemMeta().getDisplayName().equals(com.icy.soup.util.CC.t(plugin.config().getString(path + ".name")));
    }

    private String keyOf(ItemStack item) {
        if (Items.isEmpty(item)) return null;
        for (String key : ITEMS) if (isItem(item, key)) return key;
        return null;
    }

    @EventHandler(priority = EventPriority.NORMAL)
    public void onUse(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Player player = event.getPlayer();
        String key = keyOf(event.getItem());
        if (key == null || isExempt(player) || BoltHook.isFrozen(player)) return;
        if (event.getAction() == Action.RIGHT_CLICK_BLOCK && event.isCancelled()) return; // the refill sign handled it
        event.setCancelled(true);
        switch (key) {
            case "kit-selector": plugin.kits().openMenu(player); break;
            case "previous-kit": plugin.kits().selectPrevious(player); break;
            case "perks": plugin.perks().openMenu(player); break;
            default: plugin.profiles().use(player); break;
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent event) {
        if (keyOf(event.getItemDrop().getItemStack()) != null) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPickup(PlayerPickupItemEvent event) {
        if (state(event.getPlayer()) == State.SPAWN && !isExempt(event.getPlayer())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        ItemStack hotbar = event.getHotbarButton() < 0 ? null : event.getWhoClicked().getInventory().getItem(event.getHotbarButton());
        if (keyOf(event.getCurrentItem()) != null || keyOf(event.getCursor()) != null || keyOf(hotbar) != null) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onDrag(InventoryDragEvent event) {
        if (keyOf(event.getOldCursor()) != null) event.setCancelled(true);
    }

    // ------------------------------------------------------------------ events

    @EventHandler(priority = EventPriority.HIGH)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        states.remove(player.getUniqueId());
        // a tick later: Flare's 2FA and Bolt have handled the join by then
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline()) return;
            Location spawn = location();
            if (spawn != null && !player.isDead() && plugin.config().getBoolean("spawn.teleport-on-join", true)) player.teleport(spawn);
            if (!isExempt(player)) {
                if (plugin.claims().spawns().isEmpty() || plugin.claims().isSpawn(player.getLocation())) toSpawn(player);
                else evaluate(player, player.getLocation());
            }
            if (player.hasPermission("soup.claim") && (spawn == null || plugin.claims().spawns().isEmpty())) plugin.send(player, "Setup-Needed");
        }, 2L);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onRespawn(PlayerRespawnEvent event) {
        Location spawn = location();
        if (spawn != null) event.setRespawnLocation(spawn);
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline() && (plugin.claims().spawns().isEmpty() || plugin.claims().isSpawn(player.getLocation()))) toSpawn(player);
            else if (player.isOnline() && !isExempt(player)) toFight(player);
        }, 1L);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        Location a = event.getFrom();
        Location b = event.getTo();
        if (event instanceof PlayerTeleportEvent || (a.getBlockX() == b.getBlockX() && a.getBlockZ() == b.getBlockZ())) return;
        if (state(event.getPlayer()) != null) evaluate(event.getPlayer(), b);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        Player player = event.getPlayer();
        if (state(player) == null) return; // still joining
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) evaluate(player, player.getLocation());
        });
    }

    @EventHandler
    public void onWorld(PlayerChangedWorldEvent event) {
        plugin.profiles().close(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onFall(EntityDamageEvent event) {
        if (event.getCause() != EntityDamageEvent.DamageCause.FALL || !(event.getEntity() instanceof Player)) return;
        Long until = safeLanding.remove(event.getEntity().getUniqueId());
        if (until != null && until > System.currentTimeMillis()) event.setCancelled(true);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        states.remove(uuid);
        warmups.remove(uuid);
        safeLanding.remove(uuid);
    }
}
