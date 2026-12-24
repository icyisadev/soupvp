package com.icy.soup.combat;

import com.icy.soup.Soup;
import com.icy.soup.ability.Ability;
import com.icy.soup.claim.ClaimListener;
import com.icy.soup.data.PlayerData;
import com.icy.soup.util.CC;
import com.icy.soup.util.Items;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Combat timer, soup healing, kills / deaths / streaks and their rewards. */
public final class CombatManager implements Listener {

    private final Soup plugin;
    private final Map<UUID, Long> tagged = new HashMap<>();
    private final Map<UUID, UUID> lastHitBy = new HashMap<>();

    public CombatManager(Soup plugin) {
        this.plugin = plugin;
    }

    /** Milliseconds left on the combat timer, 0 when not in combat. */
    public long left(Player player) {
        Long until = tagged.get(player.getUniqueId());
        if (until == null) return 0;
        long left = until - System.currentTimeMillis();
        if (left > 0) return left;
        tagged.remove(player.getUniqueId());
        lastHitBy.remove(player.getUniqueId());
        return 0;
    }

    public boolean isTagged(Player player) {
        return left(player) > 0;
    }

    private void tag(Player player) {
        long seconds = plugin.config().getLong("combat.seconds", 15);
        if (seconds <= 0) return;
        tagged.put(player.getUniqueId(), System.currentTimeMillis() + seconds * 1000);
        plugin.spawn().cancelWarmup(player, "Spawn-Cancelled-Combat");
    }

    /** Puts both in combat; the attacker gets the kill if the victim dies of something else. */
    public void hit(Player victim, Player attacker) {
        left(victim); // drops an expired tag first
        tag(victim);
        tag(attacker);
        lastHitBy.put(victim.getUniqueId(), attacker.getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player)) return;
        Player victim = (Player) event.getEntity();
        Player attacker = ClaimListener.source(event.getDamager());
        if (attacker == null || attacker.equals(victim)) return;
        hit(victim, attacker);
        if (plugin.config().getBoolean("kits-never-break", true)) {
            Bukkit.getScheduler().runTask(plugin, () -> {
                repair(victim);
                repair(attacker);
            });
        }
    }

    private void repair(Player player) {
        if (!player.isOnline() || plugin.spawn().isExempt(player)) return;
        for (ItemStack item : player.getInventory().getArmorContents()) repair(item);
        repair(player.getItemInHand());
    }

    private static void repair(ItemStack item) {
        if (!Items.isEmpty(item) && item.getType().getMaxDurability() > 0 && item.getDurability() > 0) item.setDurability((short) 0);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        if (!isTagged(event.getPlayer())) return;
        String label = event.getMessage().substring(1).split(" ")[0].toLowerCase();
        for (String allowed : plugin.config().getStringList("combat.allowed-commands")) if (allowed.equalsIgnoreCase(label)) return;
        event.setCancelled(true);
        plugin.send(event.getPlayer(), "Combat");
    }

    // ------------------------------------------------------------------ soup

    @EventHandler(priority = EventPriority.HIGH)
    public void onSoup(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Player player = event.getPlayer();
        ItemStack item = event.getItem();
        double heal = plugin.config().getDouble("soup.heal", 7);
        if (heal <= 0 || Items.isEmpty(item) || item.getType() != Material.MUSHROOM_SOUP || player.isDead()) return;
        if (event.getAction() == Action.RIGHT_CLICK_BLOCK && event.isCancelled()) return;
        if (com.icy.soup.hook.BoltHook.isFrozen(player)) return;
        event.setCancelled(true);
        if (player.getHealth() >= player.getMaxHealth()) return;
        player.setHealth(Math.min(player.getMaxHealth(), player.getHealth() + heal));
        player.setItemInHand(plugin.perks().has(player, "automatic-soup") ? null : new ItemStack(Material.BOWL));
        player.updateInventory();
    }

    /** Bowls vanish out of the hand. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDropBowl(PlayerDropItemEvent event) {
        if (isUnwanted(event.getItemDrop())) event.getItemDrop().remove();
    }

    /** The dropped item is spawned after the event above, so stop that too: nobody sees it even for a tick. */
    @EventHandler(ignoreCancelled = true)
    public void onSpawnBowl(ItemSpawnEvent event) {
        if (isUnwanted(event.getEntity())) event.setCancelled(true);
    }

    private boolean isUnwanted(Item item) {
        return item.getItemStack().getType() == Material.BOWL && plugin.config().getBoolean("soup.delete-dropped-bowls", true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onHunger(FoodLevelChangeEvent event) {
        if (!plugin.config().getBoolean("disable-hunger", true) || !(event.getEntity() instanceof Player)) return;
        event.setCancelled(true);
        Player player = (Player) event.getEntity();
        if (player.getFoodLevel() < 20) player.setFoodLevel(20);
    }

    // ------------------------------------------------------------------ deaths

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        Player killer = victim.getKiller();
        if (killer == null && isTagged(victim) && lastHitBy.containsKey(victim.getUniqueId())) {
            killer = Bukkit.getPlayer(lastHitBy.get(victim.getUniqueId())); // knocked into the void, burned ...
        }
        tagged.remove(victim.getUniqueId());
        lastHitBy.remove(victim.getUniqueId());
        plugin.spawn().cancelWarmup(victim, null);
        plugin.profiles().close(victim);

        event.setDroppedExp(0);
        boolean dropSoup = plugin.config().getBoolean("soup.drop-on-death", true);
        event.getDrops().removeIf(item -> !dropSoup || Items.isEmpty(item) || item.getType() != Material.MUSHROOM_SOUP);

        PlayerData dead = plugin.data().get(victim);
        dead.deaths++;
        if (!plugin.perks().saveStreak(victim)) dead.killstreak = 0;
        if (killer == null || killer.equals(victim)) return;
        plugin.perks().onKilledBy(victim, killer);

        PlayerData data = plugin.data().get(killer);
        int levelBefore = plugin.levels().of(data);
        data.kills++;
        data.killstreak++;
        data.bestStreak = Math.max(data.bestStreak, data.killstreak);
        long credits = plugin.perks().killCredits(killer, plugin.config().getLong("credits.per-kill", 10));
        if (plugin.abilities().has(killer, Ability.Type.DOUBLE_CREDITS)) credits *= 2;
        data.credits += credits;
        plugin.send(killer, "Kill", "%player%", victim.getName(), "%credits%", CC.number(credits));
        plugin.perks().onKill(killer);
        plugin.bounties().claim(killer, victim);
        int level = plugin.levels().of(data);
        if (level > levelBefore) plugin.send(killer, "Level-Up", "%level%", plugin.levels().display(level),
                "%kills_to_next%", CC.number(plugin.levels().left(data)));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        if (isTagged(player) && plugin.config().getBoolean("combat.kill-on-logout", false) && !player.isDead()) player.setHealth(0);
        tagged.remove(player.getUniqueId());
        lastHitBy.remove(player.getUniqueId());
    }
}
