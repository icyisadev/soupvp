package com.icy.soup.util;

import org.bukkit.Bukkit;
import org.bukkit.Material;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.EnumMap;
import java.util.Map;

/** The client's item registry name for a Bukkit Material on this server ("INK_SACK" -> "dye"). Same as in Mage. */
public final class ItemNames {

    private static final Map<Material, String> CACHE = new EnumMap<>(Material.class);
    /** 1.8 Bukkit names whose registry name differs (used if the server can't be asked). */
    private static final Map<String, String> LEGACY = new java.util.HashMap<>();

    static {
        String[] pairs = {
                "INK_SACK", "dye", "MONSTER_EGG", "spawn_egg", "RAW_FISH", "fish", "COOKED_FISH", "cooked_fish",
                "FIREWORK", "fireworks", "FIREWORK_CHARGE", "firework_charge", "SNOW_BALL", "snowball",
                "NETHER_STALK", "nether_wart", "NETHER_BRICK_ITEM", "netherbrick", "SKULL_ITEM", "skull",
                "SULPHUR", "gunpowder", "SPECKLED_MELON", "speckled_melon", "EXP_BOTTLE", "experience_bottle",
                "BREWING_STAND_ITEM", "brewing_stand", "REDSTONE_TORCH_ON", "redstone_torch", "CAULDRON_ITEM", "cauldron", "WOOD_SWORD", "wooden_sword",
                "GOLD_SWORD", "golden_sword", "GOLD_AXE", "golden_axe", "GOLD_PICKAXE", "golden_pickaxe",
                "GOLD_SPADE", "golden_shovel", "DIAMOND_SPADE", "diamond_shovel", "IRON_SPADE", "iron_shovel",
                "GOLD_HELMET", "golden_helmet", "GOLD_CHESTPLATE", "golden_chestplate", "GOLD_LEGGINGS", "golden_leggings",
                "GOLD_BOOTS", "golden_boots", "GOLDEN_APPLE", "golden_apple", "GOLD_RECORD", "record_13",
                "WATCH", "clock", "CARROT_ITEM", "carrot", "POTATO_ITEM", "potato", "MUSHROOM_SOUP", "mushroom_stew",
                "PORK", "porkchop", "GRILLED_PORK", "cooked_porkchop", "RAW_BEEF", "beef", "RAW_CHICKEN", "chicken",
                "SEEDS", "wheat_seeds", "INK_SAC", "dye", "BOOK_AND_QUILL", "writable_book", "EMPTY_MAP", "map",
                "MAP", "filled_map", "CLAY_BRICK", "brick", "WOOD_DOOR", "wooden_door", "IRON_DOOR", "iron_door",
                "SIGN", "sign", "BED", "bed", "DIODE", "repeater", "REDSTONE_COMPARATOR", "comparator",
                "CARROT_STICK", "carrot_on_a_stick", "LEASH", "lead", "COMMAND_MINECART", "command_block_minecart",
                "STORAGE_MINECART", "chest_minecart", "POWERED_MINECART", "furnace_minecart", "EXPLOSIVE_MINECART", "tnt_minecart",
                "HOPPER_MINECART", "hopper_minecart", "SUGAR_CANE", "reeds", "FLOWER_POT_ITEM", "flower_pot",
                "WORKBENCH", "crafting_table", "PISTON_BASE", "piston", "PISTON_STICKY_BASE", "sticky_piston",
                "TRAP_DOOR", "trapdoor", "STONE_BUTTON", "stone_button", "LOG", "log", "WOOD", "planks"};
        for (int i = 0; i < pairs.length; i += 2) LEGACY.put(pairs[i], pairs[i + 1]);
    }
    private static boolean tried;
    private static Method getItem;
    private static Object registry;
    private static Method keyOf;

    private ItemNames() {
    }

    public static String registryName(Material material) {
        String cached = CACHE.get(material);
        if (cached != null) return cached;
        String name = fromServer(material);
        if (name == null) name = LEGACY.get(material.name());
        if (name == null) name = material.name().toLowerCase();
        CACHE.put(material, name);
        return name;
    }

    /** Asks the server: CraftMagicNumbers.getItem(material) -> Item.REGISTRY key. */
    private static String fromServer(Material material) {
        try {
            if (!tried) {
                tried = true;
                String pkg = Bukkit.getServer().getClass().getPackage().getName();
                Class<?> magic = Class.forName(pkg + ".util.CraftMagicNumbers");
                getItem = magic.getMethod("getItem", Material.class);
                Class<?> itemClass = getItem.getReturnType();
                Field reg = itemClass.getField("REGISTRY");
                registry = reg.get(null);
                for (Method m : registry.getClass().getMethods()) {
                    // RegistryMaterials.c(value) returns the key for a value
                    if (m.getParameterCount() == 1 && m.getParameterTypes()[0] == Object.class
                            && m.getReturnType() == Object.class && m.getName().equals("c")) {
                        keyOf = m;
                    }
                }
            }
            if (getItem == null || keyOf == null) return null;
            Object item = getItem.invoke(null, material);
            if (item == null) return null;
            Object key = keyOf.invoke(registry, item);
            if (key == null) return null;
            String s = key.toString();
            return s.startsWith("minecraft:") ? s.substring(10) : s;
        } catch (Throwable t) {
            return null;
        }
    }
}
