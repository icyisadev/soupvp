package com.icy.soup.lunar;

import org.bukkit.inventory.ItemStack;

/** A running timer to show in Lunar's Cooldowns mod. */
public final class Timer {

    public final String id;
    public final long left;
    public final ItemStack icon;

    public Timer(String id, long left, ItemStack icon) {
        this.id = id;
        this.left = left;
        this.icon = icon;
    }
}
