package com.icy.soup.claim;

import com.icy.soup.Soup;
import com.icy.soup.ability.AbilityManager;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.PotionSplashEvent;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.hanging.HangingPlaceEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/** Nobody builds in Spawn or Warzone, and nobody is hurt in Spawn. */
public final class ClaimListener implements Listener {

    private final Soup plugin;

    public ClaimListener(Soup plugin) {
        this.plugin = plugin;
    }

    /** Same rule as Mage: the bypass only counts in creative mode. */
    private boolean denied(Player player, Location loc) {
        if (player != null && player.getGameMode() == GameMode.CREATIVE && player.hasPermission("soup.claim.bypass")) return false;
        return plugin.claims().at(loc) != null;
    }

    private boolean deny(Player player, Location loc) {
        if (!denied(player, loc)) return false;
        plugin.send(player, "Cannot-Build", "%claim%", plugin.claims().display(plugin.claims().at(loc)));
        return true;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        if (deny(event.getPlayer(), event.getBlock().getLocation())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (deny(event.getPlayer(), event.getBlock().getLocation())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEmpty(PlayerBucketEmptyEvent event) {
        if (deny(event.getPlayer(), event.getBlockClicked().getRelative(event.getBlockFace()).getLocation())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFill(PlayerBucketFillEvent event) {
        if (deny(event.getPlayer(), event.getBlockClicked().getLocation())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHangingPlace(HangingPlaceEvent event) {
        if (deny(event.getPlayer(), event.getEntity().getLocation())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHangingBreak(HangingBreakByEntityEvent event) {
        if (denied(source(event.getRemover()), event.getEntity().getLocation())) event.setCancelled(true);
    }

    /** Taking items out of / rotating item frames. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityInteract(PlayerInteractEntityEvent event) {
        if (event.getRightClicked() instanceof org.bukkit.entity.Hanging && denied(event.getPlayer(), event.getRightClicked().getLocation())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent event) {
        event.blockList().removeIf(b -> plugin.claims().at(b.getLocation()) != null);
    }

    @EventHandler(ignoreCancelled = true)
    public void onIgnite(BlockIgniteEvent event) {
        if (denied(event.getPlayer(), event.getBlock().getLocation())) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBurn(BlockBurnEvent event) {
        if (plugin.claims().at(event.getBlock().getLocation()) != null) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onFlow(BlockFromToEvent event) {
        if (plugin.claims().at(event.getToBlock().getLocation()) != plugin.claims().at(event.getBlock().getLocation())) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPiston(BlockPistonExtendEvent event) {
        Claim from = plugin.claims().at(event.getBlock().getLocation());
        for (Block b : event.getBlocks()) {
            if (plugin.claims().at(b.getRelative(event.getDirection()).getLocation()) != from) event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onEntityChange(EntityChangeBlockEvent event) {
        if (event.getEntity() instanceof Player || plugin.claims().at(event.getBlock().getLocation()) == null) return;
        if (event.getEntity() instanceof org.bukkit.entity.FallingBlock) return;
        event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent event) {
        CreatureSpawnEvent.SpawnReason r = event.getSpawnReason();
        if ((r == CreatureSpawnEvent.SpawnReason.NATURAL || r == CreatureSpawnEvent.SpawnReason.CHUNK_GEN)
                && plugin.claims().at(event.getLocation()) != null) event.setCancelled(true);
    }

    // ------------------------------------------------------------------ safe spawn

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player)) return;
        if (event.getCause() != EntityDamageEvent.DamageCause.VOID && plugin.claims().isSpawn(event.getEntity().getLocation())) {
            event.setCancelled(true);
        } else if (event instanceof EntityDamageByEntityEvent) {
            // no hitting out of spawn either
            Player attacker = source(((EntityDamageByEntityEvent) event).getDamager());
            if (attacker != null && attacker != event.getEntity() && plugin.claims().isSpawn(attacker.getLocation())) event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onSplash(PotionSplashEvent event) {
        for (org.bukkit.entity.LivingEntity e : event.getAffectedEntities()) {
            if (e instanceof Player && plugin.claims().isSpawn(e.getLocation())) event.setIntensity(e, 0);
        }
    }

    /** The player behind a hit: the attacker, whoever shot the projectile or whose ability made the mob. */
    public static Player source(Entity damager) {
        if (damager instanceof Player) return (Player) damager;
        if (damager instanceof Projectile && ((Projectile) damager).getShooter() instanceof Player) {
            return (Player) ((Projectile) damager).getShooter();
        }
        if (damager != null && damager.hasMetadata(AbilityManager.OWNER)) {
            return org.bukkit.Bukkit.getPlayer((java.util.UUID) damager.getMetadata(AbilityManager.OWNER).get(0).value());
        }
        return null;
    }

    // ------------------------------------------------------------------ wand

    @EventHandler(priority = EventPriority.LOWEST)
    public void onWand(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        if (!plugin.claims().isWand(event.getItem())) return;
        event.setCancelled(true);
        if (!player.hasPermission("soup.claim")) return;
        Action action = event.getAction();
        if (action == Action.RIGHT_CLICK_AIR && player.isSneaking()) {
            plugin.claims().clearSelection(player);
            plugin.send(player, "Claim-Cleared");
            return;
        }
        Block block = event.getClickedBlock();
        if (block == null || block.getType() == Material.AIR || (action != Action.LEFT_CLICK_BLOCK && action != Action.RIGHT_CLICK_BLOCK)) return;
        int index = action == Action.LEFT_CLICK_BLOCK ? 0 : 1;
        plugin.claims().select(player, index, block.getLocation());
        plugin.send(player, "Claim-Position", "%position%", String.valueOf(index + 1), "%location%", block.getX() + ", " + block.getZ());
        Claim selected = plugin.claims().selection(player, "");
        if (selected != null) {
            plugin.send(player, "Claim-Selected", "%width%", String.valueOf(selected.maxX - selected.minX + 1),
                    "%length%", String.valueOf(selected.maxZ - selected.minZ + 1), "%blocks%", String.valueOf(selected.area()));
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent event) {
        if (!plugin.claims().isWand(event.getItemDrop().getItemStack())) return;
        event.getItemDrop().remove();
        plugin.claims().clearSelection(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        plugin.claims().forget(event.getPlayer());
    }
}
