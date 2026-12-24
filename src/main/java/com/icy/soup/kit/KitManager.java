package com.icy.soup.kit;

import com.icy.soup.Soup;
import com.icy.soup.data.PlayerData;
import com.icy.soup.menu.Menu;
import com.icy.soup.util.CC;
import com.icy.soup.util.ConfigFile;
import com.icy.soup.util.Items;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** kits.yml, the Kit Selector menu and equipping. */
public final class KitManager {

    private final Soup plugin;
    private final ConfigFile file;
    private final Map<String, Kit> kits = new LinkedHashMap<>();

    public KitManager(Soup plugin) {
        this.plugin = plugin;
        this.file = new ConfigFile(plugin, "kits.yml");
        load();
    }

    public void load() {
        file.reload();
        // built-in kits must not come back after they are deleted from the file
        file.get().setDefaults(new org.bukkit.configuration.file.YamlConfiguration());
        kits.clear();
        ConfigurationSection root = file.get().getConfigurationSection("kits");
        if (root == null) return;
        for (String id : root.getKeys(false)) {
            ConfigurationSection c = root.getConfigurationSection(id);
            if (c == null) continue;
            try {
                Kit kit = new Kit(id.toLowerCase());
                kit.name = c.getString("name", id);
                kit.permission = c.getString("permission", "");
                kit.helmet = Items.parse(c.getString("armor.helmet"));
                kit.chestplate = Items.parse(c.getString("armor.chestplate"));
                kit.leggings = Items.parse(c.getString("armor.leggings"));
                kit.boots = Items.parse(c.getString("armor.boots"));
                kit.items = new ArrayList<>();
                for (String line : c.getStringList("items")) {
                    ItemStack item = Items.parse(line);
                    if (item != null) kit.items.add(item);
                }
                kit.effects = new ArrayList<>();
                for (String line : c.getStringList("effects")) {
                    String[] p = line.trim().split("\\s+");
                    PotionEffectType type = PotionEffectType.getByName(p[0].toUpperCase());
                    if (type == null) throw new IllegalArgumentException("unknown effect '" + p[0] + "'");
                    kit.effects.add(new PotionEffect(type, Integer.MAX_VALUE, p.length > 1 ? Integer.parseInt(p[1]) - 1 : 0, true));
                }
                kit.fillSoup = c.getBoolean("fill-soup", true);
                kit.icon = Items.parse(c.getString("icon", "DIAMOND_SWORD"));
                if (kit.icon == null) kit.icon = new ItemStack(Material.DIAMOND_SWORD);
                org.bukkit.inventory.meta.ItemMeta meta = kit.icon.getItemMeta();
                meta.setDisplayName(CC.t("&b" + kit.name));
                meta.setLore(CC.t(c.getStringList("lore")));
                kit.icon.setItemMeta(meta);
                kits.put(kit.id, kit);
            } catch (RuntimeException e) {
                plugin.getLogger().warning("kits.yml: kit '" + id + "' was skipped: " + e.getMessage());
            }
        }
    }

    public Collection<Kit> all() {
        return kits.values();
    }

    public Kit get(String id) {
        return id == null ? null : kits.get(id.toLowerCase());
    }

    public boolean canUse(Player player, Kit kit) {
        return kit.permission.isEmpty() || player.hasPermission(kit.permission);
    }

    /** The selected kit, else the default from kits.yml, else the first one they may use. */
    public Kit selected(Player player) {
        Kit kit = get(plugin.data().get(player).kit);
        if (kit != null && canUse(player, kit)) return kit;
        kit = get(file.get().getString("default-kit", ""));
        if (kit != null && canUse(player, kit)) return kit;
        for (Kit k : kits.values()) if (canUse(player, k)) return k;
        return null;
    }

    public void select(Player player, Kit kit) {
        if (!canUse(player, kit)) {
            plugin.send(player, "No-Permission");
            return;
        }
        PlayerData data = plugin.data().get(player);
        Kit current = selected(player);
        if (current != kit && current != null) data.previousKit = current.id;
        data.kit = kit.id;
        plugin.send(player, "Kit-Selected", "%kit%", kit.name);
    }

    public void selectPrevious(Player player) {
        Kit previous = get(plugin.data().get(player).previousKit);
        if (previous == null) plugin.send(player, "No-Previous-Kit");
        else select(player, previous);
    }

    /** Replaces the inventory with the selected kit. */
    public void equip(Player player) {
        Kit kit = selected(player);
        PlayerInventory inv = player.getInventory();
        inv.clear();
        inv.setArmorContents(new ItemStack[4]);
        for (PotionEffect e : player.getActivePotionEffects()) player.removePotionEffect(e.getType());
        if (kit == null) {
            player.updateInventory();
            return;
        }
        inv.setHelmet(copy(kit.helmet));
        inv.setChestplate(copy(kit.chestplate));
        inv.setLeggings(copy(kit.leggings));
        inv.setBoots(copy(kit.boots));
        for (ItemStack item : kit.items) inv.addItem(item.clone());
        if (kit.fillSoup) {
            for (int i = 0; i < 36; i++) {
                if (Items.isEmpty(inv.getItem(i))) inv.setItem(i, new ItemStack(Material.MUSHROOM_SOUP));
            }
        }
        for (PotionEffect e : kit.effects) player.addPotionEffect(e, true);
        inv.setHeldItemSlot(0);
        player.updateInventory();
        plugin.send(player, "Kit-Equipped", "%kit%", kit.name);
    }

    private static ItemStack copy(ItemStack item) {
        return item == null ? null : item.clone();
    }

    public void openMenu(Player player) {
        int rows = Math.max(1, Math.min(6, (kits.size() + 8) / 9));
        Menu menu = new Menu(plugin.config().getString("spawn-items.kit-selector.menu-title", "&8Kit Selector"), rows * 9);
        Kit selected = selected(player);
        int slot = 0;
        for (Kit kit : kits.values()) {
            if (slot >= rows * 9) break;
            boolean allowed = canUse(player, kit);
            ItemStack icon = kit.icon.clone();
            org.bukkit.inventory.meta.ItemMeta meta = icon.getItemMeta();
            List<String> lore = meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
            lore.add("");
            lore.add(CC.t(!allowed ? "&cLocked" : kit == selected ? "&aSelected" : "&eClick to select"));
            meta.setLore(lore);
            icon.setItemMeta(meta);
            if (kit == selected) Items.glow(icon);
            menu.set(slot++, icon, e -> {
                select(player, kit);
                if (allowed) player.closeInventory();
            });
        }
        menu.open(player);
    }

    // ------------------------------------------------------------------ /soup kit

    /** Saves what the player is carrying as a kit. */
    public void create(Player player, String id) {
        PlayerInventory inv = player.getInventory();
        String path = "kits." + id.toLowerCase();
        List<String> items = new ArrayList<>();
        ItemStack first = null;
        for (int i = 0; i < 36; i++) {
            ItemStack item = inv.getItem(i);
            if (Items.isEmpty(item) || item.getType() == Material.MUSHROOM_SOUP) continue;
            if (first == null) first = item;
            items.add(Items.format(item));
        }
        ConfigurationSection c = file.get().getConfigurationSection(path);
        if (c == null) {
            c = file.get().createSection(path);
            c.set("name", id);
            c.set("icon", first == null ? "MUSHROOM_SOUP" : first.getType().name());
            c.set("lore", new ArrayList<>());
            c.set("permission", "");
        }
        c.set("armor.helmet", armor(inv.getHelmet()));
        c.set("armor.chestplate", armor(inv.getChestplate()));
        c.set("armor.leggings", armor(inv.getLeggings()));
        c.set("armor.boots", armor(inv.getBoots()));
        c.set("items", items);
        List<String> effects = new ArrayList<>();
        for (PotionEffect e : player.getActivePotionEffects()) effects.add(e.getType().getName() + " " + (e.getAmplifier() + 1));
        c.set("effects", effects);
        c.set("fill-soup", true);
        file.save();
        load();
    }

    private static String armor(ItemStack item) {
        return Items.isEmpty(item) ? "" : Items.format(item);
    }

    public boolean delete(String id) {
        if (get(id) == null) return false;
        ConfigurationSection root = file.get().getConfigurationSection("kits");
        for (String key : root.getKeys(false)) if (key.equalsIgnoreCase(id)) root.set(key, null);
        file.save();
        load();
        return true;
    }
}
