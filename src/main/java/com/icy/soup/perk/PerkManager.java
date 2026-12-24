package com.icy.soup.perk;

import com.icy.soup.Soup;
import com.icy.soup.data.PlayerData;
import com.icy.soup.menu.Menu;
import com.icy.soup.util.CC;
import com.icy.soup.util.ConfigFile;
import com.icy.soup.util.Items;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.ArrayList;
import java.util.List;

/** perks.yml: bought once with credits, then turned on and off in the Perks menu. */
public final class PerkManager implements Listener {

    private final Soup plugin;
    private final ConfigFile file;

    public PerkManager(Soup plugin) {
        this.plugin = plugin;
        this.file = new ConfigFile(plugin, "perks.yml");
    }

    public void load() {
        file.reload();
    }

    private ConfigurationSection perk(String id) {
        return file.get().getConfigurationSection("perks." + id);
    }

    public boolean has(Player player, String id) {
        ConfigurationSection c = perk(id);
        return c != null && file.get().isSet("perks." + id) && c.getBoolean("enabled", true) && plugin.data().get(player).activePerks.contains(id);
    }

    public void openMenu(Player player) {
        Menu menu = new Menu(plugin.config().getString("spawn-items.perks.menu-title", "&8Perks"), 27);
        fill(menu, player);
        menu.open(player);
    }

    private void fill(Menu menu, Player player) {
        PlayerData data = plugin.data().get(player);
        ConfigurationSection root = file.get().getConfigurationSection("perks");
        if (root == null) return;
        for (String id : root.getKeys(false)) {
            ConfigurationSection c = perk(id);
            if (c == null || !root.isSet(id) || !c.getBoolean("enabled", true)) continue;
            boolean owned = data.ownedPerks.contains(id) || c.getLong("price") <= 0;
            boolean active = data.activePerks.contains(id);
            List<String> lore = new ArrayList<>(c.getStringList("lore"));
            lore.replaceAll(l -> l.replace("%value%", c.getString("value", "")));
            lore.add("");
            if (active) lore.add("&aEnabled &7(click to disable)");
            else if (owned) lore.add("&eClick to enable");
            else {
                lore.add("&fPrice: &b" + CC.number(c.getLong("price")) + " credits");
                lore.add(data.credits >= c.getLong("price") ? "&eClick to buy" : "&cYou can't afford this");
            }
            Material type = Material.matchMaterial(c.getString("icon", "PAPER"));
            ItemStack icon = Items.of(type == null ? Material.PAPER : type, 0, c.getString("name", id), lore);
            if (active) Items.glow(icon);
            int slot = c.getInt("slot", -1);
            if (slot < 0 || slot >= 27) continue;
            menu.set(slot, icon, e -> {
                click(player, id, c);
                fill(menu, player);
            });
        }
    }

    private void click(Player player, String id, ConfigurationSection c) {
        PlayerData data = plugin.data().get(player);
        String name = c.getString("name", id);
        long price = c.getLong("price");
        if (data.activePerks.remove(id)) {
            plugin.send(player, "Perk-Disabled", "%perk%", name);
            return;
        }
        if (price > 0 && !data.ownedPerks.contains(id)) {
            if (data.credits < price) {
                plugin.send(player, "Not-Enough-Credits");
                return;
            }
            data.credits -= price;
            data.ownedPerks.add(id);
            plugin.send(player, "Perk-Bought", "%perk%", name, "%price%", CC.number(price));
        }
        int max = Math.max(1, file.get().getInt("max-active", 2));
        long activeNow = data.activePerks.stream().filter(p -> perk(p) != null).count();
        if (activeNow >= max) {
            plugin.send(player, "Perk-Limit", "%max%", String.valueOf(max));
            return;
        }
        data.activePerks.add(id);
        plugin.send(player, "Perk-Enabled", "%perk%", name);
    }

    // ------------------------------------------------------------------ effects

    /** Credits for a kill after the greed perk. */
    public long killCredits(Player killer, long base) {
        return has(killer, "greed") ? base + Math.round(base * perk("greed").getDouble("value", 50) / 100.0) : base;
    }

    public void onKill(Player killer) {
        if (killer.isDead()) return;
        if (has(killer, "vampire")) {
            killer.setHealth(Math.min(killer.getMaxHealth(), killer.getHealth() + perk("vampire").getDouble("value", 8)));
        }
        if (has(killer, "rush")) {
            killer.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, perk("rush").getInt("value", 8) * 20, 1), true);
        }
        if (has(killer, "rage")) {
            killer.addPotionEffect(new PotionEffect(PotionEffectType.INCREASE_DAMAGE, perk("rage").getInt("value", 4) * 20, 0), true);
        }
        if (has(killer, "scavenger")) {
            // full bowls first, then empty slots
            int left = perk("scavenger").getInt("value", 6);
            for (int i = 0; i < 36 && left > 0; i++) {
                ItemStack item = killer.getInventory().getItem(i);
                if (Items.isEmpty(item) || (item.getType() == Material.BOWL && item.getAmount() == 1)) {
                    killer.getInventory().setItem(i, new ItemStack(Material.MUSHROOM_SOUP));
                    left--;
                }
            }
            killer.updateInventory();
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onFall(EntityDamageEvent event) {
        if (event.getCause() == EntityDamageEvent.DamageCause.FALL && event.getEntity() instanceof Player
                && has((Player) event.getEntity(), "featherweight")) {
            event.setDamage(event.getDamage() * (1 - Math.min(100, perk("featherweight").getDouble("value", 75)) / 100.0));
        }
    }
}
