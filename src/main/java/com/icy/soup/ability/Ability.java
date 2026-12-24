package com.icy.soup.ability;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.ItemStack;

/** One ability of a kit, as written in kits.yml. */
public final class Ability {

    /** The id is the key under "abilities:" in kits.yml. */
    public enum Type {
        WATER_GUN, DASH, SILVERFISH_SWARM, ECHO_TELEPORTATION, STIM_BEACON, ICE_DOME, FISHING_ROD, SMOKE, UPDRAFT,
        KANGAROO_BOOST, BACKSTAB, WEB_SHOOTER, STOMP_LAUNCH, STOMP_SLAM, FLAME_DUST, LIGHTNING_BOLT, GRAPPLER,
        ENDERPEARL, SWITCHEROO,
        // these have no timer
        THORNS, WATER_WEAKNESS, DOUBLE_CREDITS, RANGE, STOMP, TEXT;

        public static Type of(String id) {
            try {
                return valueOf(id.toUpperCase().replace('-', '_'));
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("unknown ability '" + id + "'");
            }
        }

        /** Used by sneaking instead of with an item. */
        public boolean isSneak() {
            return this == DASH || this == STOMP_SLAM;
        }

        public boolean isPassive() {
            return ordinal() >= THORNS.ordinal();
        }
    }

    public final Type type;
    public final String name;
    public final String text;
    /** Null for sneak abilities and passives. */
    public final ItemStack item;
    /** Stands for it in Lunar's Cooldowns mod. */
    public final ItemStack icon;
    public final long cooldown;
    private final ConfigurationSection settings;

    public Ability(Type type, String name, String text, ItemStack item, long cooldown, ConfigurationSection settings) {
        this.type = type;
        this.name = name;
        this.text = text;
        this.item = item;
        this.icon = item != null ? item : new ItemStack(type == Type.STOMP_SLAM ? Material.IRON_BOOTS : Material.BLAZE_POWDER);
        this.cooldown = cooldown;
        this.settings = settings;
    }

    /** Extra numbers such as damage or radius; the given one is used when kits.yml doesn't have it. */
    public double number(String key, double otherwise) {
        return settings.getDouble(key, otherwise);
    }

    public int ticks(String key, double seconds) {
        return (int) Math.round(number(key, seconds) * 20);
    }
}
