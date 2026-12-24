package com.icy.soup.ability;

import com.icy.soup.Soup;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockFadeEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerInteractEvent;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/** Ice, webs, water and beacons made by abilities. They only ever replace air and always turn back into it. */
public final class TempBlocks implements Listener {

    private static final class Entry {
        final Material type;
        final long until;

        Entry(Material type, long until) {
            this.type = type;
            this.until = until;
        }
    }

    private final Soup plugin;
    private final Map<Location, Entry> blocks = new HashMap<>();

    TempBlocks(Soup plugin) {
        this.plugin = plugin;
    }

    @SuppressWarnings("deprecation")
    boolean place(Block block, Material type, int ticks) {
        if (block.getType() != Material.AIR || block.getY() < 1 || plugin.claims().isSpawn(block.getLocation())) return false;
        blocks.put(block.getLocation(), new Entry(type, System.currentTimeMillis() + ticks * 50L));
        block.setTypeIdAndData(type.getId(), (byte) 0, false);
        return true;
    }

    boolean isTemp(Block block) {
        return !blocks.isEmpty() && blocks.containsKey(block.getLocation());
    }

    void tick() {
        if (blocks.isEmpty()) return;
        long now = System.currentTimeMillis();
        for (Iterator<Map.Entry<Location, Entry>> it = blocks.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Location, Entry> e = it.next();
            if (e.getValue().until > now) continue;
            it.remove();
            clear(e.getKey().getBlock(), e.getValue().type);
        }
    }

    void clearAll() {
        for (Map.Entry<Location, Entry> e : blocks.entrySet()) clear(e.getKey().getBlock(), e.getValue().type);
        blocks.clear();
    }

    @SuppressWarnings("deprecation")
    private static void clear(Block block, Material type) {
        boolean water = type == Material.STATIONARY_WATER && block.getType() == Material.WATER;
        if (block.getType() == type || water) block.setTypeIdAndData(0, (byte) 0, false);
    }

    // ------------------------------------------------------------------ nobody can take them

    @EventHandler(priority = EventPriority.LOWEST)
    public void onBreak(BlockBreakEvent event) {
        if (isTemp(event.getBlock())) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onFlow(BlockFromToEvent event) {
        if (isTemp(event.getBlock()) || isTemp(event.getToBlock())) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onMelt(BlockFadeEvent event) {
        if (isTemp(event.getBlock())) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBucket(PlayerBucketFillEvent event) {
        if (isTemp(event.getBlockClicked())) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPiston(BlockPistonExtendEvent event) {
        for (Block b : event.getBlocks()) if (isTemp(b)) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent event) {
        event.blockList().removeIf(this::isTemp);
    }

    /** No opening the stim beacon. */
    @EventHandler(priority = EventPriority.LOW)
    public void onOpen(PlayerInteractEvent event) {
        if (event.getAction() == Action.RIGHT_CLICK_BLOCK && event.getClickedBlock().getType() == Material.BREWING_STAND
                && isTemp(event.getClickedBlock())) {
            event.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
        }
    }
}
