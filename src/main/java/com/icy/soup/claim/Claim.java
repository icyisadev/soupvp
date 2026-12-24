package com.icy.soup.claim;

import org.bukkit.Location;

/** A full-height rectangle of land, same as in Mage, owned by a system faction such as Spawn or Warzone. */
public final class Claim {

    public enum Type {
        /** Nobody is hurt, nobody builds. */
        SAFEZONE,
        /** Fighting, nobody builds. */
        WARZONE
    }

    public final String faction;
    public final Type type;
    public final String world;
    public final int minX;
    public final int minZ;
    public final int maxX;
    public final int maxZ;

    public Claim(String faction, Type type, String world, int x1, int z1, int x2, int z2) {
        this.faction = faction;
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

    public int area() {
        return (maxX - minX + 1) * (maxZ - minZ + 1);
    }

    /** Do the two rectangles share at least one column? */
    public boolean overlaps(String otherWorld, int x1, int z1, int x2, int z2) {
        return world.equals(otherWorld) && minX <= x2 && maxX >= x1 && minZ <= z2 && maxZ >= z1;
    }

    public String id() {
        return "soup-" + world + "-" + minX + "-" + minZ + "-" + maxX + "-" + maxZ;
    }

    public String pretty() {
        return world + " (" + minX + ", " + minZ + ") -> (" + maxX + ", " + maxZ + ")";
    }
}
