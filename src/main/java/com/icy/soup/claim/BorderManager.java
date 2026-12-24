package com.icy.soup.claim;

import com.icy.soup.Soup;
import com.icy.soup.spawn.SpawnManager;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Keeps players who left spawn from walking back in. They see client-side red stained glass on
 * the edge; Lunar Client players get an Apollo border instead (lunar/ApolloHook).
 */
public final class BorderManager implements Listener {

    private static final byte RED = 14;

    private final Soup plugin;
    private final Map<UUID, Set<Vector>> shown = new HashMap<>();
    /** Where the glass was last worked out: it stays the same until they step onto another block. */
    private final Map<UUID, Location> drawnAt = new HashMap<>();
    private int runs;

    public BorderManager(Soup plugin) {
        this.plugin = plugin;
    }

    public void start() {
        long ticks = Math.max(1, plugin.config().getInt("spawn-border.update-ticks", 4));
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, ticks, ticks);
    }

    /** Is spawn closed to this player right now? */
    public boolean isBlocked(Player player) {
        if (!plugin.config().getBoolean("spawn-border.enabled", true)) return false;
        if (plugin.spawn().state(player) != SpawnManager.State.FIGHT) return false;
        if (plugin.config().getBoolean("spawn-border.only-in-combat", false) && !plugin.combat().isTagged(player)) return false;
        return !plugin.spawn().isExempt(player); // asks Flare and Bolt, so it goes last
    }

    private void tick() {
        List<Claim> spawns = plugin.claims().spawns();
        int radius = Math.max(2, plugin.config().getInt("spawn-border.glass.radius", 7));
        int height = Math.max(1, plugin.config().getInt("spawn-border.glass.height", 4));
        if (++runs % 5 == 0) drawnAt.clear(); // blocks or claims next to them may have changed
        for (Player player : Bukkit.getOnlinePlayers()) {
            Location loc = player.getLocation();
            if (!isNear(loc, spawns, radius) || !isBlocked(player) || plugin.lunar().showsBorder(player)) {
                clear(player);
                continue;
            }
            Location last = drawnAt.get(player.getUniqueId());
            if (last != null && last.getBlockX() == loc.getBlockX() && last.getBlockY() == loc.getBlockY()
                    && last.getBlockZ() == loc.getBlockZ() && last.getWorld() == loc.getWorld()) continue;
            drawnAt.put(player.getUniqueId(), loc);
            update(player, loc, spawns, radius, height);
        }
    }

    private static boolean isNear(Location loc, List<Claim> spawns, int radius) {
        int x = loc.getBlockX();
        int z = loc.getBlockZ();
        for (Claim c : spawns) if (c.overlaps(loc.getWorld().getName(), x - radius, z - radius, x + radius, z + radius)) return true;
        return false;
    }

    private void update(Player player, Location loc, List<Claim> spawns, int radius, int height) {
        World world = loc.getWorld();
        int px = loc.getBlockX();
        int py = loc.getBlockY();
        int pz = loc.getBlockZ();

        Set<Vector> wanted = new HashSet<>();
        for (Claim c : spawns) {
            if (!c.world.equals(world.getName()) || px < c.minX - radius || px > c.maxX + radius
                    || pz < c.minZ - radius || pz > c.maxZ + radius) continue;
            for (int x = Math.max(c.minX, px - radius); x <= Math.min(c.maxX, px + radius); x++) {
                column(world, x, c.minZ, px, py, pz, radius, height, wanted);
                column(world, x, c.maxZ, px, py, pz, radius, height, wanted);
            }
            for (int z = Math.max(c.minZ, pz - radius); z <= Math.min(c.maxZ, pz + radius); z++) {
                column(world, c.minX, z, px, py, pz, radius, height, wanted);
                column(world, c.maxX, z, px, py, pz, radius, height, wanted);
            }
        }
        Set<Vector> current = shown.getOrDefault(player.getUniqueId(), new HashSet<>());
        for (Vector v : current) if (!wanted.contains(v)) restore(player, v);
        for (Vector v : wanted) if (!current.contains(v)) glass(player, v);
        if (wanted.isEmpty()) shown.remove(player.getUniqueId());
        else shown.put(player.getUniqueId(), wanted);
    }

    private void column(World world, int x, int z, int px, int py, int pz, int radius, int height, Set<Vector> out) {
        if ((x - px) * (x - px) + (z - pz) * (z - pz) > radius * radius) return;
        for (int y = Math.max(0, py - 1); y <= Math.min(255, py + height); y++) {
            if (!world.getBlockAt(x, y, z).getType().isSolid()) out.add(new Vector(x, y, z));
        }
    }

    @SuppressWarnings("deprecation")
    private void glass(Player player, Vector v) {
        player.sendBlockChange(v.toLocation(player.getWorld()), Material.STAINED_GLASS, RED);
    }

    @SuppressWarnings("deprecation")
    private void restore(Player player, Vector v) {
        Block b = v.toLocation(player.getWorld()).getBlock();
        player.sendBlockChange(b.getLocation(), b.getType(), b.getData());
    }

    private void clear(Player player) {
        drawnAt.remove(player.getUniqueId());
        Set<Vector> blocks = shown.remove(player.getUniqueId());
        if (blocks != null) for (Vector v : blocks) restore(player, v);
    }

    public void clearAll() {
        for (Player player : Bukkit.getOnlinePlayers()) clear(player);
    }

    // ------------------------------------------------------------------ the actual wall (server side)

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        Location from = event.getFrom();
        Location to = event.getTo();
        if (event instanceof PlayerTeleportEvent || (from.getBlockX() == to.getBlockX() && from.getBlockZ() == to.getBlockZ())) return;
        if (!plugin.claims().isSpawn(to) || plugin.claims().isSpawn(from) || !isBlocked(event.getPlayer())) return;
        Location back = from.clone();
        back.setYaw(to.getYaw());
        back.setPitch(to.getPitch());
        event.setTo(back);
        plugin.send(event.getPlayer(), "Spawn-Closed", 3000);
    }

    /** Pearls can't get around the wall. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPearl(PlayerTeleportEvent event) {
        if (event.getCause() == PlayerTeleportEvent.TeleportCause.ENDER_PEARL && plugin.claims().isSpawn(event.getTo()) && isBlocked(event.getPlayer())) {
            event.setCancelled(true);
            plugin.send(event.getPlayer(), "Spawn-Closed", 3000);
        }
    }

    /** Clicking fake glass makes the server send the real block, so put the glass back. */
    @EventHandler
    public void onSwing(PlayerAnimationEvent event) {
        resend(event.getPlayer());
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        resend(event.getPlayer());
    }

    private void resend(Player player) {
        if (!shown.containsKey(player.getUniqueId())) return;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            Set<Vector> blocks = shown.get(player.getUniqueId());
            if (blocks == null || !player.isOnline()) return;
            Vector eye = player.getEyeLocation().toVector();
            for (Vector v : blocks) if (v.distanceSquared(eye) < 36) glass(player, v);
        }, 1L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        drawnAt.remove(event.getPlayer().getUniqueId());
        shown.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onWorld(PlayerChangedWorldEvent event) {
        drawnAt.remove(event.getPlayer().getUniqueId());
        shown.remove(event.getPlayer().getUniqueId());
    }
}
