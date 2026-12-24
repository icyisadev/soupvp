package com.icy.soup.claim;

import com.icy.soup.Soup;
import com.icy.soup.util.CC;
import com.icy.soup.util.ConfigFile;
import com.icy.soup.util.Items;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Spawn and Warzone claims (claims.yml) and the claiming wand with its glass pillars. */
public final class ClaimManager {

    private final Soup plugin;
    private final ConfigFile file;
    private final List<Claim> claims = new ArrayList<>();
    private final Map<UUID, Location[]> selections = new HashMap<>();
    private final Map<UUID, List<Location>> pillars = new HashMap<>();

    public ClaimManager(Soup plugin) {
        this.plugin = plugin;
        this.file = new ConfigFile(plugin, "claims.yml");
        load();
    }

    public void load() {
        file.reload();
        claims.clear();
        for (Claim.Type type : Claim.Type.values()) {
            for (String line : file.get().getStringList(type.name().toLowerCase())) {
                try {
                    String[] p = line.split(";");
                    claims.add(new Claim(type, p[0], Integer.parseInt(p[1]), Integer.parseInt(p[2]),
                            Integer.parseInt(p[3]), Integer.parseInt(p[4])));
                } catch (RuntimeException e) {
                    plugin.getLogger().warning("claims.yml: skipping broken line '" + line + "'");
                }
            }
        }
    }

    private void save() {
        for (Claim.Type type : Claim.Type.values()) {
            List<String> lines = new ArrayList<>();
            for (Claim c : claims) {
                if (c.type == type) lines.add(c.world + ";" + c.minX + ";" + c.minZ + ";" + c.maxX + ";" + c.maxZ);
            }
            file.get().set(type.name().toLowerCase(), lines);
        }
        file.save();
    }

    public List<Claim> all() {
        return claims;
    }

    public void add(Claim claim) {
        claims.add(claim);
        save();
    }

    public void remove(Claim claim) {
        claims.remove(claim);
        save();
    }

    /** The claim here, or null. Spawn wins where it overlaps Warzone. */
    public Claim at(Location loc) {
        Claim found = null;
        for (Claim c : claims) {
            if (!c.contains(loc)) continue;
            if (c.type == Claim.Type.SPAWN) return c;
            found = c;
        }
        return found;
    }

    public boolean isSpawn(Location loc) {
        Claim c = at(loc);
        return c != null && c.type == Claim.Type.SPAWN;
    }

    public List<Claim> spawns() {
        List<Claim> out = new ArrayList<>();
        for (Claim c : claims) if (c.type == Claim.Type.SPAWN) out.add(c);
        return out;
    }

    // ------------------------------------------------------------------ wand

    public ItemStack wand() {
        Material type = Material.matchMaterial(plugin.config().getString("claims.wand.material", "GOLD_HOE"));
        return Items.of(type == null ? Material.GOLD_HOE : type, 0, plugin.config().getString("claims.wand.name"),
                plugin.config().getStringList("claims.wand.lore"));
    }

    public boolean isWand(ItemStack item) {
        if (Items.isEmpty(item) || !item.hasItemMeta() || !item.getItemMeta().hasDisplayName()) return false;
        ItemStack wand = wand();
        return item.getType() == wand.getType() && item.getItemMeta().getDisplayName().equals(wand.getItemMeta().getDisplayName());
    }

    public void select(Player player, int index, Location loc) {
        Location[] sel = selections.computeIfAbsent(player.getUniqueId(), k -> new Location[2]);
        sel[index] = loc;
        redraw(player, sel);
    }

    /** The selection as a claim, or null when a corner is missing or the corners are in different worlds. */
    public Claim selection(Player player, Claim.Type type) {
        Location[] sel = selections.get(player.getUniqueId());
        if (sel == null || sel[0] == null || sel[1] == null || !sel[0].getWorld().equals(sel[1].getWorld())) return null;
        return new Claim(type, sel[0].getWorld().getName(), sel[0].getBlockX(), sel[0].getBlockZ(), sel[1].getBlockX(), sel[1].getBlockZ());
    }

    public void clearSelection(Player player) {
        selections.remove(player.getUniqueId());
        redraw(player, new Location[2]);
        pillars.remove(player.getUniqueId());
    }

    public void forget(Player player) {
        selections.remove(player.getUniqueId());
        pillars.remove(player.getUniqueId());
    }

    @SuppressWarnings("deprecation")
    private void redraw(Player player, Location[] sel) {
        List<Location> shown = pillars.computeIfAbsent(player.getUniqueId(), k -> new ArrayList<>());
        for (Location old : shown) {
            Block b = old.getBlock();
            if (old.getWorld().equals(player.getWorld())) player.sendBlockChange(old, b.getType(), b.getData());
        }
        shown.clear();
        for (Location base : sel) {
            if (base == null) continue;
            for (int i = 1; i <= 30 && base.getBlockY() + i < 256; i++) {
                Location l = new Location(base.getWorld(), base.getBlockX(), base.getBlockY() + i, base.getBlockZ());
                if (l.getBlock().getType() != Material.AIR) continue;
                player.sendBlockChange(l, i % 3 == 1 ? Material.DIAMOND_BLOCK : Material.GLASS, (byte) 0);
                shown.add(l);
            }
        }
    }

    public String display(Claim claim) {
        return CC.t(plugin.config().getString("claims.names." + (claim == null ? "none" : claim.type.name().toLowerCase())));
    }
}
