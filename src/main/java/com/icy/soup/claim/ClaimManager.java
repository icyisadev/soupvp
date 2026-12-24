package com.icy.soup.claim;

import com.icy.soup.Soup;
import com.icy.soup.util.CC;
import com.icy.soup.util.ConfigFile;
import com.icy.soup.util.Items;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** System factions with their land (claims.yml), and the claiming wand with its glass pillars. */
public final class ClaimManager {

    private final Soup plugin;
    private final ConfigFile file;
    private final List<Claim> claims = new ArrayList<>();
    /** The safezones among them. Made again after every change. */
    private List<Claim> spawns;
    private ItemStack wand;
    private YamlConfiguration wandFrom;
    private final Map<String, Claim.Type> factions = new LinkedHashMap<>();
    private final Map<UUID, Location[]> selections = new HashMap<>();
    private final Map<UUID, List<Location>> pillars = new HashMap<>();

    public ClaimManager(Soup plugin) {
        this.plugin = plugin;
        this.file = new ConfigFile(plugin, "claims.yml");
        load();
    }

    public void load() {
        file.reload();
        // built-in factions must not come back after /f forcedisband
        file.get().setDefaults(new YamlConfiguration());
        claims.clear();
        spawns = null;
        factions.clear();
        ConfigurationSection root = file.get().getConfigurationSection("factions");
        if (root == null) {
            // first start, or a claims.yml from before /faction existed
            factions.put("Spawn", Claim.Type.SAFEZONE);
            factions.put("Warzone", Claim.Type.WARZONE);
            read("Spawn", file.get().getStringList("spawn"));
            read("Warzone", file.get().getStringList("warzone"));
            save();
            return;
        }
        for (String name : root.getKeys(false)) {
            Claim.Type type = type(root.getString(name + ".type"));
            if (type == null) {
                plugin.getLogger().warning("claims.yml: skipping faction '" + name + "', its type must be SAFEZONE or WARZONE");
                continue;
            }
            factions.put(name, type);
            read(name, root.getStringList(name + ".claims"));
        }
    }

    private void read(String faction, List<String> lines) {
        for (String line : lines) {
            try {
                String[] p = line.split(";");
                claims.add(new Claim(faction, factions.get(faction), p[0], Integer.parseInt(p[1]), Integer.parseInt(p[2]),
                        Integer.parseInt(p[3]), Integer.parseInt(p[4])));
            } catch (RuntimeException e) {
                plugin.getLogger().warning("claims.yml: skipping broken line '" + line + "'");
            }
        }
    }

    private void save() {
        file.get().set("spawn", null);
        file.get().set("warzone", null);
        file.get().set("factions", null);
        file.get().createSection("factions");
        for (Map.Entry<String, Claim.Type> f : factions.entrySet()) {
            List<String> lines = new ArrayList<>();
            for (Claim c : of(f.getKey())) lines.add(c.world + ";" + c.minX + ";" + c.minZ + ";" + c.maxX + ";" + c.maxZ);
            file.get().set("factions." + f.getKey() + ".type", f.getValue().name());
            file.get().set("factions." + f.getKey() + ".claims", lines);
        }
        file.save();
    }

    // ------------------------------------------------------------------ system factions

    /** SAFEZONE or WARZONE, any case; null for anything else. */
    public static Claim.Type type(String name) {
        for (Claim.Type t : Claim.Type.values()) if (t.name().equalsIgnoreCase(name)) return t;
        return null;
    }

    public Map<String, Claim.Type> factions() {
        return factions;
    }

    /** The faction's name as it was created, or null. */
    public String find(String name) {
        for (String f : factions.keySet()) if (f.equalsIgnoreCase(name)) return f;
        return null;
    }

    public static boolean isValidName(String name) {
        return name.matches("[A-Za-z0-9_]{1,16}");
    }

    /** New name and / or type; the land and the position in the list stay. */
    public void change(String faction, String newName, Claim.Type newType) {
        Map<String, Claim.Type> old = new LinkedHashMap<>(factions);
        factions.clear();
        for (Map.Entry<String, Claim.Type> f : old.entrySet()) {
            if (f.getKey().equals(faction)) factions.put(newName, newType);
            else factions.put(f.getKey(), f.getValue());
        }
        spawns = null;
        claims.replaceAll(c -> c.faction.equals(faction) ? new Claim(newName, newType, c.world, c.minX, c.minZ, c.maxX, c.maxZ) : c);
        save();
    }

    public void create(String name, Claim.Type type) {
        factions.put(name, type);
        save();
    }

    /** Removes the faction and all of its land. */
    public void disband(String name) {
        factions.remove(name);
        spawns = null;
        claims.removeIf(c -> c.faction.equals(name));
        save();
    }

    public List<Claim> of(String faction) {
        List<Claim> out = new ArrayList<>();
        for (Claim c : claims) if (c.faction.equals(faction)) out.add(c);
        return out;
    }

    /** Coloured name, like Mage's system factions. */
    public String display(String faction) {
        Claim.Type type = factions.get(faction);
        return CC.t(plugin.config().getString("claims.system-colors." + (type == null ? "WILDERNESS" : type.name()), "&f") + faction);
    }

    public List<Claim> all() {
        return claims;
    }

    public void add(Claim claim) {
        claims.add(claim);
        spawns = null;
        save();
    }

    public void remove(Claim claim) {
        claims.remove(claim);
        spawns = null;
        save();
    }

    /** The claim here, or null. A safezone wins where it overlaps a warzone. */
    public Claim at(Location loc) {
        Claim found = null;
        for (Claim c : claims) {
            if (!c.contains(loc)) continue;
            if (c.type == Claim.Type.SAFEZONE) return c;
            found = c;
        }
        return found;
    }

    public boolean isSpawn(Location loc) {
        List<Claim> all = spawns();
        for (int i = 0; i < all.size(); i++) if (all.get(i).contains(loc)) return true;
        return false;
    }

    public List<Claim> spawns() {
        if (spawns == null) {
            List<Claim> out = new ArrayList<>();
            for (Claim c : claims) if (c.type == Claim.Type.SAFEZONE) out.add(c);
            spawns = Collections.unmodifiableList(out);
        }
        return spawns;
    }

    // ------------------------------------------------------------------ wand

    public ItemStack wand() {
        return builtWand().clone();
    }

    private ItemStack builtWand() {
        if (wandFrom != plugin.config()) {
            wand = buildWand();
            wandFrom = plugin.config();
        }
        return wand;
    }

    private ItemStack buildWand() {
        Material type = Material.matchMaterial(plugin.config().getString("claims.wand.material", "GOLD_HOE"));
        return Items.of(type == null ? Material.GOLD_HOE : type, 0, plugin.config().getString("claims.wand.name"),
                plugin.config().getStringList("claims.wand.lore"));
    }

    public boolean isWand(ItemStack item) {
        if (Items.isEmpty(item) || item.getType() != builtWand().getType()) return false;
        return item.hasItemMeta() && item.getItemMeta().hasDisplayName() && item.getItemMeta().getDisplayName().equals(builtWand().getItemMeta().getDisplayName());
    }

    public void select(Player player, int index, Location loc) {
        Location[] sel = selections.computeIfAbsent(player.getUniqueId(), k -> new Location[2]);
        sel[index] = loc;
        redraw(player, sel);
    }

    /** The selection as a claim, or null when a corner is missing or the corners are in different worlds. */
    public Claim selection(Player player, String faction) {
        Location[] sel = selections.get(player.getUniqueId());
        if (sel == null || sel[0] == null || sel[1] == null || !sel[0].getWorld().equals(sel[1].getWorld())) return null;
        return new Claim(faction, factions.get(faction), sel[0].getWorld().getName(), sel[0].getBlockX(), sel[0].getBlockZ(), sel[1].getBlockX(), sel[1].getBlockZ());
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
        return display(claim == null ? "Wilderness" : claim.faction);
    }
}
