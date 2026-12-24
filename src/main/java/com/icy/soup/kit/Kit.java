package com.icy.soup.kit;

import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;

import java.util.List;

public final class Kit {

    public final String id;
    public String name;
    public String permission;
    public ItemStack icon;
    public ItemStack helmet;
    public ItemStack chestplate;
    public ItemStack leggings;
    public ItemStack boots;
    public List<ItemStack> items;
    public List<PotionEffect> effects;
    public boolean fillSoup;

    public Kit(String id) {
        this.id = id;
    }
}
