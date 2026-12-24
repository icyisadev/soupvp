package com.icy.soup.util;

import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Item helpers, plus the one-line item format used by kits.yml. */
public final class Items {

    private static final Map<String, String> ENCHANTS = new HashMap<>();

    static {
        String[][] names = {
                {"sharpness", "DAMAGE_ALL"}, {"smite", "DAMAGE_UNDEAD"}, {"knockback", "KNOCKBACK"},
                {"fire_aspect", "FIRE_ASPECT"}, {"unbreaking", "DURABILITY"}, {"efficiency", "DIG_SPEED"},
                {"power", "ARROW_DAMAGE"}, {"punch", "ARROW_KNOCKBACK"}, {"flame", "ARROW_FIRE"},
                {"infinity", "ARROW_INFINITE"}, {"protection", "PROTECTION_ENVIRONMENTAL"},
                {"fire_protection", "PROTECTION_FIRE"}, {"blast_protection", "PROTECTION_EXPLOSIONS"},
                {"projectile_protection", "PROTECTION_PROJECTILE"}, {"feather_falling", "PROTECTION_FALL"},
                {"thorns", "THORNS"}, {"looting", "LOOT_BONUS_MOBS"}, {"respiration", "OXYGEN"}};
        for (String[] n : names) ENCHANTS.put(n[0], n[1]);
    }

    private Items() {
    }

    public static ItemStack of(Material type, int data, String name, List<String> lore) {
        ItemStack item = new ItemStack(type, 1, (short) data);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            if (name != null) meta.setDisplayName(CC.t(name));
            if (lore != null && !lore.isEmpty()) meta.setLore(CC.t(lore));
            item.setItemMeta(meta);
        }
        return item;
    }

    public static ItemStack head(String owner, String name, List<String> lore) {
        ItemStack item = of(Material.SKULL_ITEM, 3, name, lore);
        if (item.getItemMeta() instanceof SkullMeta) {
            SkullMeta meta = (SkullMeta) item.getItemMeta();
            meta.setOwner(owner);
            item.setItemMeta(meta);
        }
        return item;
    }

    public static ItemStack glow(ItemStack item) {
        item.addUnsafeEnchantment(Enchantment.DURABILITY, 1);
        return item;
    }

    public static boolean isEmpty(ItemStack item) {
        return item == null || item.getType() == Material.AIR || item.getAmount() <= 0;
    }

    /** "TYPE[:data] [amount] [enchant:level ...] [color:#RRGGBB] [name:&bAnything to the end]" */
    public static ItemStack parse(String line) {
        if (line == null || line.trim().isEmpty()) return null;
        line = line.trim();
        String name = null;
        int at = line.toLowerCase(Locale.ROOT).indexOf(" name:");
        if (at >= 0) {
            name = line.substring(at + 6);
            line = line.substring(0, at);
        }
        String[] parts = line.split("\\s+");
        String[] type = parts[0].split(":");
        Material material = Material.matchMaterial(type[0]);
        if (material == null) throw new IllegalArgumentException("unknown item '" + type[0] + "'");
        if (material == Material.AIR) return null;
        ItemStack item = new ItemStack(material, 1, type.length > 1 ? Short.parseShort(type[1]) : 0);
        for (int i = 1; i < parts.length; i++) {
            if (parts[i].matches("\\d+")) {
                item.setAmount(Integer.parseInt(parts[i]));
                continue;
            }
            String[] e = parts[i].split(":");
            if (e[0].equalsIgnoreCase("color") && item.getItemMeta() instanceof LeatherArmorMeta) {
                LeatherArmorMeta leather = (LeatherArmorMeta) item.getItemMeta();
                leather.setColor(Color.fromRGB(Integer.parseInt(e[1].replace("#", ""), 16)));
                item.setItemMeta(leather);
                continue;
            }
            Enchantment enchantment = Enchantment.getByName(
                    ENCHANTS.getOrDefault(e[0].toLowerCase(Locale.ROOT), e[0].toUpperCase(Locale.ROOT)));
            if (enchantment == null) throw new IllegalArgumentException("unknown enchantment '" + e[0] + "'");
            item.addUnsafeEnchantment(enchantment, e.length > 1 ? Integer.parseInt(e[1]) : 1);
        }
        if (name != null) {
            ItemMeta meta = item.getItemMeta();
            meta.setDisplayName(CC.t(name));
            item.setItemMeta(meta);
        }
        return item;
    }

    /** The opposite of {@link #parse}, used by /soup kit create. */
    public static String format(ItemStack item) {
        StringBuilder sb = new StringBuilder(item.getType().name());
        // keep the data value for things like potions and dyes, but not tool damage
        if (item.getDurability() != 0 && item.getType().getMaxDurability() == 0) sb.append(':').append(item.getDurability());
        if (item.getAmount() != 1) sb.append(' ').append(item.getAmount());
        for (Map.Entry<Enchantment, Integer> e : item.getEnchantments().entrySet()) {
            String key = e.getKey().getName();
            for (Map.Entry<String, String> known : ENCHANTS.entrySet()) {
                if (known.getValue().equals(key)) key = known.getKey();
            }
            sb.append(' ').append(key).append(':').append(e.getValue());
        }
        if (item.getItemMeta() instanceof LeatherArmorMeta) {
            Color color = ((LeatherArmorMeta) item.getItemMeta()).getColor();
            if (!color.equals(org.bukkit.Bukkit.getItemFactory().getDefaultLeatherColor())) sb.append(String.format(" color:#%06X", color.asRGB()));
        }
        if (item.hasItemMeta() && item.getItemMeta().hasDisplayName()) {
            sb.append(" name:").append(item.getItemMeta().getDisplayName().replace('\u00a7', '&'));
        }
        return sb.toString();
    }
}
