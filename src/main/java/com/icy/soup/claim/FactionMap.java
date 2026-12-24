package com.icy.soup.claim;

import com.icy.soup.Soup;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** /f map from Mage: client-side pillars on the corners of nearby claims, toggled on and off. */
public final class FactionMap implements Listener {

    private static final Material[] MATERIALS = {
            Material.DIAMOND_BLOCK, Material.GOLD_BLOCK, Material.EMERALD_BLOCK, Material.IRON_BLOCK,
            Material.LAPIS_BLOCK, Material.REDSTONE_BLOCK, Material.COAL_BLOCK, Material.QUARTZ_BLOCK,
            Material.GLOWSTONE, Material.SPONGE, Material.HAY_BLOCK, Material.PUMPKIN, Material.MELON_BLOCK,
            Material.BOOKSHELF, Material.NETHERRACK, Material.SOUL_SAND, Material.SNOW_BLOCK, Material.CLAY,
            Material.ENDER_STONE, Material.OBSIDIAN};

    private final Soup plugin;
    private final Map<UUID, List<Location>> shown = new HashMap<>();

    public FactionMap(Soup plugin) {
        this.plugin = plugin;
    }

    public void toggle(Player player) {
        if (shown.containsKey(player.getUniqueId())) {
            hide(player);
            plugin.send(player, "Faction-Map-Hidden");
        } else {
            show(player);
        }
    }

    private void show(Player player) {
        int radius = Math.max(8, plugin.config().getInt("claims.map-radius", 64));
        Location loc = player.getLocation();
        List<Location> blocks = new ArrayList<>();
        int index = 0;
        for (Claim c : plugin.claims().all()) {
            if (!c.overlaps(loc.getWorld().getName(), loc.getBlockX() - radius, loc.getBlockZ() - radius,
                    loc.getBlockX() + radius, loc.getBlockZ() + radius)) continue;
            Material material = MATERIALS[index++ % MATERIALS.length];
            for (int[] corner : new int[][]{{c.minX, c.minZ}, {c.minX, c.maxZ}, {c.maxX, c.minZ}, {c.maxX, c.maxZ}}) {
                pillar(player, loc, corner[0], corner[1], material, blocks);
            }
            plugin.send(player, "Faction-Map-Entry", "%faction%", plugin.claims().display(c), "%material%", pretty(material));
        }
        if (index == 0) {
            plugin.send(player, "Faction-Map-None", "%radius%", String.valueOf(radius));
            return;
        }
        shown.put(player.getUniqueId(), blocks);
        plugin.send(player, "Faction-Map-Shown");
    }

    @SuppressWarnings("deprecation")
    private static void pillar(Player player, Location base, int x, int z, Material material, List<Location> out) {
        int startY = Math.max(0, base.getBlockY() - 5);
        int endY = Math.min(255, base.getBlockY() + 40);
        for (int y = startY; y <= endY; y++) {
            Location l = new Location(base.getWorld(), x, y, z);
            if (l.getBlock().getType() != Material.AIR) continue;
            player.sendBlockChange(l, (y - startY) % 3 == 0 ? material : Material.GLASS, (byte) 0);
            out.add(l);
        }
    }

    @SuppressWarnings("deprecation")
    private void hide(Player player) {
        List<Location> blocks = shown.remove(player.getUniqueId());
        if (blocks == null) return;
        for (Location l : blocks) {
            if (!l.getWorld().equals(player.getWorld())) continue;
            Block b = l.getBlock();
            player.sendBlockChange(l, b.getType(), b.getData());
        }
    }

    public void hideAll() {
        for (Player player : Bukkit.getOnlinePlayers()) hide(player);
    }

    /** DIAMOND_BLOCK -> Diamond Block */
    private static String pretty(Material material) {
        StringBuilder sb = new StringBuilder();
        for (String word : material.name().toLowerCase(Locale.ROOT).split("_")) {
            if (sb.length() > 0) sb.append(' ');
            sb.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return sb.toString();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        shown.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onWorld(PlayerChangedWorldEvent event) {
        shown.remove(event.getPlayer().getUniqueId());
    }
}
