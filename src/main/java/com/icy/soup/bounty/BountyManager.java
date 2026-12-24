package com.icy.soup.bounty;

import com.icy.soup.Soup;
import com.icy.soup.data.PlayerData;
import com.icy.soup.menu.Menu;
import com.icy.soup.util.CC;
import com.icy.soup.util.Items;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Bounties paid with credits. */
public final class BountyManager {

    private static final int PER_PAGE = 36;

    private static final class Bounty {
        final UUID uuid;
        String name;
        long amount;

        Bounty(UUID uuid, String name, long amount) {
            this.uuid = uuid;
            this.name = name;
            this.amount = amount;
        }
    }

    private final Soup plugin;
    private final Map<UUID, Bounty> bounties = new HashMap<>();

    public BountyManager(Soup plugin) {
        this.plugin = plugin;
    }

    public void load() {
        for (Map.Entry<UUID, Object[]> e : plugin.database().loadBounties().entrySet()) {
            bounties.put(e.getKey(), new Bounty(e.getKey(), (String) e.getValue()[0], (long) e.getValue()[1]));
        }
    }

    /** /bounty add: works for anyone who has joined before, online or not. */
    public void add(Player from, String targetName, String amountText) {
        long amount;
        try {
            amount = Long.parseLong(amountText.replace(",", ""));
        } catch (NumberFormatException e) {
            plugin.send(from, "Invalid-Amount");
            return;
        }
        long min = Math.max(1, plugin.config().getLong("bounty.minimum", 1));
        if (amount < min) {
            plugin.send(from, "Bounty-Minimum", "%amount%", CC.number(min));
            return;
        }
        if (targetName.equalsIgnoreCase(from.getName())) {
            plugin.send(from, "Bounty-Self");
            return;
        }
        if (plugin.data().get(from).credits < amount) {
            plugin.send(from, "Not-Enough-Credits");
            return;
        }
        plugin.findPlayer(targetName, target -> {
            if (target == null) plugin.send(from, "Player-Not-Found", "%player%", targetName);
            else if (from.isOnline()) place(from, target, amount);
        });
    }

    private void place(Player from, PlayerData target, long amount) {
        if (target.uuid.equals(from.getUniqueId())) {
            plugin.send(from, "Bounty-Self");
            return;
        }
        PlayerData payer = plugin.data().get(from);
        if (payer.credits < amount) { // may have been spent during an offline lookup
            plugin.send(from, "Not-Enough-Credits");
            return;
        }
        payer.credits -= amount;
        Bounty bounty = bounties.computeIfAbsent(target.uuid, k -> new Bounty(k, target.name, 0));
        bounty.name = target.name;
        bounty.amount += amount;
        plugin.database().saveBounty(bounty.uuid, bounty.name, bounty.amount);
        plugin.broadcast("Bounty", "%player%", target.name, "%amount%", CC.number(bounty.amount));
    }

    /** Pays the killer. */
    public void claim(Player killer, Player victim) {
        Bounty bounty = bounties.remove(victim.getUniqueId());
        if (bounty == null) return;
        plugin.data().get(killer).credits += bounty.amount;
        plugin.database().saveBounty(bounty.uuid, bounty.name, 0);
        plugin.broadcast("Bounty-Claimed", "%killer%", killer.getName(), "%player%", victim.getName(), "%amount%", CC.number(bounty.amount));
    }

    public long get(UUID uuid) {
        Bounty b = bounties.get(uuid);
        return b == null ? 0 : b.amount;
    }

    public void open(Player player, int page) {
        List<Bounty> sorted = new ArrayList<>(bounties.values());
        sorted.sort(Comparator.comparingLong((Bounty b) -> b.amount).reversed().thenComparing(b -> b.name));
        int pages = Math.max(1, (sorted.size() + PER_PAGE - 1) / PER_PAGE);
        int current = Math.max(0, Math.min(page, pages - 1));
        Menu menu = new Menu("&8Bounty List", 45);
        for (int i = 0; i < PER_PAGE && current * PER_PAGE + i < sorted.size(); i++) {
            Bounty b = sorted.get(current * PER_PAGE + i);
            menu.set(i, Items.head(b.name, "&6" + b.name, Arrays.asList("&8Bounty", "", "&fBounty: &6" + CC.number(b.amount), "",
                    "&eKill them for a reward.")), null);
        }
        ItemStack pane = Items.of(Material.STAINED_GLASS_PANE, 7, " ", null);
        for (int slot : new int[]{36, 37, 38, 42, 43, 44}) menu.set(slot, pane, null);
        menu.set(39, Items.of(Material.CARPET, 7, "&7Previous Page", null), e -> {
            if (current > 0) open(player, current - 1);
        });
        menu.set(40, Items.of(Material.INK_SACK, 1, "&cClose", null), e -> player.closeInventory());
        menu.set(41, Items.of(Material.CARPET, 7, "&7Next Page", null), e -> {
            if (current < pages - 1) open(player, current + 1);
        });
        menu.open(player);
    }

    /** Names for tab completion. */
    public static List<String> onlineNames(String prefix, Player except) {
        List<String> out = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!p.equals(except) && (except == null || except.canSee(p)) && p.getName().toLowerCase().startsWith(prefix.toLowerCase())) out.add(p.getName());
        }
        return out;
    }
}
