package com.icy.soup.claim;

import org.bukkit.Location;

/** A full-height rectangle of land, same as in Mage, that belongs to Spawn or Warzone. */
public final class Claim {

    public enum Type {
        SPAWN, WARZONE
    }

    public final Type type;
    public final String world;
    public final int minX;
    public final int minZ;
    public final int maxX;
    public final int maxZ;

    public Claim(Type type, String world, int x1, int z1, int x2, int z2) {
        this.type = type;
        this.world = world;
        this.minX = Math.min(x1, x2);
        this.minZ = Math.min(z1, z2);
        this.maxX = Math.max(x1, x2);
        this.maxZ = Math.max(z1, z2);
    }

    public boolean contains(Location loc) {
        int x = loc.getBlockX();
        int z = loc.getBlockZ();
        return x >= minX && x <= maxX && z >= minZ && z <= maxZ && loc.getWorld() != null && world.equals(loc.getWorld().getName());
    }

    public String id() {
        return "soup-" + world + "-" + minX + "-" + minZ + "-" + maxX + "-" + maxZ;
    }

    public String pretty() {
        return world + " (" + minX + ", " + minZ + ") -> (" + maxX + ", " + maxZ + ")";
    }
}
