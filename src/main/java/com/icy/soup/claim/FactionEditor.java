package com.icy.soup.claim;

import com.icy.soup.Soup;
import com.icy.soup.menu.Menu;
import com.icy.soup.util.Items;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/** /f editor: menus for the system factions and their land. */
public final class FactionEditor implements Listener {

    private static final int PER_PAGE = 36;

    private final Soup plugin;
    /** Players whose next chat message is a faction name. */
    private final Map<UUID, Consumer<String>> prompts = new ConcurrentHashMap<>();

    public FactionEditor(Soup plugin) {
        this.plugin = plugin;
    }

    private ClaimManager claims() {
        return plugin.claims();
    }

    // ------------------------------------------------------------------ all factions

    public void open(Player player, int page) {
        prompts.remove(player.getUniqueId());
        List<String> names = new ArrayList<>(claims().factions().keySet());
        int current = page(page, names.size());
        Menu menu = new Menu("&8Faction Editor", 45);
        for (int i = 0; i < PER_PAGE && current * PER_PAGE + i < names.size(); i++) {
            String name = names.get(current * PER_PAGE + i);
            menu.set(i, icon(name, "", "&eClick to edit"), e -> edit(player, name));
        }
        bar(menu, names.size(), current, p -> open(player, p));
        menu.set(40, Items.of(Material.INK_SACK, 1, "&cClose", null), e -> player.closeInventory());
        menu.set(37, Items.of(Material.NETHER_STAR, 0, "&aCreate Faction", Arrays.asList("&7Type a name in chat,", "&7then pick its type.")),
                e -> askName(player, name -> chooseType(player, name), () -> open(player, current)));
        menu.set(43, Items.of(Material.MAP, 0, "&bShow / Hide Claims", Arrays.asList("&7Pillars on the corners", "&7of claims near you.")), e -> {
            player.closeInventory();
            plugin.factionMap().toggle(player);
        });
        menu.open(player);
    }

    private ItemStack icon(String faction, String... extra) {
        Claim.Type type = claims().factions().get(faction);
        List<String> lore = new ArrayList<>(Arrays.asList("&fType: " + typeName(type), "&fClaims: &b" + claims().of(faction).size()));
        lore.addAll(Arrays.asList(extra));
        return Items.of(Material.WOOL, type == Claim.Type.SAFEZONE ? 5 : 14, claims().display(faction), lore);
    }

    private static String typeName(Claim.Type type) {
        return type == Claim.Type.SAFEZONE ? "&aSAFEZONE" : "&cWARZONE";
    }

    private void chooseType(Player player, String name) {
        Menu menu = new Menu("&8Type of " + name, 27);
        menu.set(11, Items.of(Material.WOOL, 5, "&aSAFEZONE", Arrays.asList("&7No fighting, no building.", "&7Players get the spawn hotbar.")),
                e -> create(player, name, Claim.Type.SAFEZONE));
        menu.set(15, Items.of(Material.WOOL, 14, "&cWARZONE", Arrays.asList("&7Fighting, but no building.")),
                e -> create(player, name, Claim.Type.WARZONE));
        menu.set(22, back(), e -> open(player, 0));
        menu.open(player);
    }

    private void create(Player player, String name, Claim.Type type) {
        if (claims().find(name) != null) { // made by someone else in the meantime
            plugin.send(player, "Faction-Name-Taken", "%name%", name);
            open(player, 0);
            return;
        }
        claims().create(name, type);
        plugin.send(player, "Faction-Created", "%faction%", name, "%type%", type.name());
        edit(player, name);
    }

    // ------------------------------------------------------------------ one faction

    private boolean gone(Player player, String faction) {
        if (claims().factions().containsKey(faction)) return false;
        plugin.send(player, "Faction-Not-Found", "%faction%", faction);
        open(player, 0);
        return true;
    }

    private void edit(Player player, String faction) {
        if (gone(player, faction)) return;
        Claim.Type type = claims().factions().get(faction);
        Menu menu = new Menu("&8Editing " + faction, 27);
        menu.set(4, icon(faction), null);
        menu.set(10, Items.of(Material.NAME_TAG, 0, "&eRename", Arrays.asList("&7Type the new name in chat.")),
                e -> askName(player, name -> rename(player, faction, name), () -> edit(player, faction)));
        Claim.Type other = type == Claim.Type.SAFEZONE ? Claim.Type.WARZONE : Claim.Type.SAFEZONE;
        menu.set(11, Items.of(Material.WOOL, type == Claim.Type.SAFEZONE ? 5 : 14, "&eType",
                Arrays.asList("&fNow: " + typeName(type), "", "&eClick to change to " + typeName(other))), e -> {
            if (gone(player, faction)) return;
            claims().change(faction, faction, other);
            plugin.send(player, "Faction-Updated", "%faction%", faction);
            edit(player, faction);
        });
        Claim selected = claims().selection(player, faction);
        menu.set(13, Items.of(Material.GOLD_HOE, 0, "&aClaim Land", selected == null
                ? Arrays.asList("&7Gives you the claiming wand.", "&7Select two corners first.")
                : Arrays.asList("&fSelected: &b" + (selected.maxX - selected.minX + 1) + "x" + (selected.maxZ - selected.minZ + 1),
                "", "&eClick to claim it")), e -> claim(player, faction));
        menu.set(14, Items.of(Material.MAP, 0, "&bClaims", Arrays.asList("&fClaims: &b" + claims().of(faction).size(), "", "&eClick to manage")),
                e -> land(player, faction, 0));
        menu.set(16, Items.of(Material.TNT, 0, "&cDisband", Arrays.asList("&7Removes the faction", "&7and all of its land.")),
                e -> confirm(player, faction));
        menu.set(22, back(), e -> open(player, 0));
        menu.open(player);
    }

    private void rename(Player player, String faction, String name) {
        if (gone(player, faction)) return;
        claims().change(faction, name, claims().factions().get(faction));
        plugin.send(player, "Faction-Updated", "%faction%", name);
        edit(player, name);
    }

    private void claim(Player player, String faction) {
        if (gone(player, faction)) return;
        Claim claim = claims().selection(player, faction);
        if (claim == null) {
            player.closeInventory();
            boolean has = false;
            for (ItemStack item : player.getInventory().getContents()) has |= claims().isWand(item);
            if (!has) player.getInventory().addItem(claims().wand());
            plugin.send(player, "Faction-Select-First", "%faction%", faction);
            return;
        }
        claims().add(claim);
        claims().clearSelection(player);
        plugin.send(player, "Faction-Claimed", "%faction%", faction, "%blocks%", String.valueOf(claim.area()));
        edit(player, faction);
    }

    private void confirm(Player player, String faction) {
        if (gone(player, faction)) return;
        Menu menu = new Menu("&8Disband " + faction + "?", 27);
        menu.set(11, Items.of(Material.WOOL, 5, "&aYes, disband it", Arrays.asList("&fClaims lost: &c" + claims().of(faction).size())), e -> {
            if (gone(player, faction)) return;
            claims().disband(faction);
            plugin.broadcast("Faction-Disbanded", "%faction%", faction, "%player%", player.getName());
            open(player, 0);
        });
        menu.set(15, Items.of(Material.WOOL, 14, "&cNo, go back", null), e -> edit(player, faction));
        menu.open(player);
    }

    // ------------------------------------------------------------------ land of one faction

    private void land(Player player, String faction, int page) {
        if (gone(player, faction)) return;
        List<Claim> land = claims().of(faction);
        int current = page(page, land.size());
        Menu menu = new Menu("&8Claims of " + faction, 45);
        for (int i = 0; i < PER_PAGE && current * PER_PAGE + i < land.size(); i++) {
            Claim c = land.get(current * PER_PAGE + i);
            menu.set(i, Items.of(Material.GRASS, 0, "&bClaim " + (current * PER_PAGE + i + 1), Arrays.asList(
                    "&fWorld: &b" + c.world, "&fFrom: &b" + c.minX + ", " + c.minZ, "&fTo: &b" + c.maxX + ", " + c.maxZ,
                    "&fSize: &b" + (c.maxX - c.minX + 1) + "x" + (c.maxZ - c.minZ + 1), "",
                    "&eLeft-Click to teleport", "&cRight-Click to delete")), e -> {
                if (e.isRightClick()) {
                    if (claims().all().contains(c)) {
                        claims().remove(c);
                        plugin.send(player, "Faction-Updated", "%faction%", faction);
                    }
                    land(player, faction, current);
                } else if (e.isLeftClick()) {
                    teleport(player, c);
                }
            });
        }
        bar(menu, land.size(), current, p -> land(player, faction, p));
        menu.set(40, back(), e -> edit(player, faction));
        menu.open(player);
    }

    private void teleport(Player player, Claim c) {
        World world = Bukkit.getWorld(c.world);
        if (world == null) return;
        int x = c.minX + (c.maxX - c.minX) / 2;
        int z = c.minZ + (c.maxZ - c.minZ) / 2;
        player.closeInventory();
        player.teleport(new Location(world, x + 0.5, world.getHighestBlockYAt(x, z) + 1, z + 0.5,
                player.getLocation().getYaw(), player.getLocation().getPitch()));
        plugin.send(player, "Faction-Teleported", "%faction%", claims().display(c));
    }

    // ------------------------------------------------------------------ shared buttons

    private static int page(int wanted, int entries) {
        return Math.max(0, Math.min(wanted, Math.max(1, (entries + PER_PAGE - 1) / PER_PAGE) - 1));
    }

    private static ItemStack back() {
        return Items.of(Material.INK_SACK, 1, "&cBack", null);
    }

    /** Same bottom row as the bounty list. */
    private static void bar(Menu menu, int entries, int page, Consumer<Integer> open) {
        ItemStack pane = Items.of(Material.STAINED_GLASS_PANE, 7, " ", null);
        for (int slot = 36; slot < 45; slot++) menu.set(slot, pane, null);
        menu.set(39, Items.of(Material.CARPET, 7, "&7Previous Page", null), e -> {
            if (page > 0) open.accept(page - 1);
        });
        menu.set(41, Items.of(Material.CARPET, 7, "&7Next Page", null), e -> {
            if ((page + 1) * PER_PAGE < entries) open.accept(page + 1);
        });
    }

    // ------------------------------------------------------------------ typing a name

    private void askName(Player player, Consumer<String> then, Runnable cancelled) {
        player.closeInventory();
        plugin.send(player, "Faction-Type-Name");
        prompts.put(player.getUniqueId(), text -> {
            if (text.equalsIgnoreCase("cancel")) {
                plugin.send(player, "Faction-Name-Cancelled");
                cancelled.run();
            } else if (!ClaimManager.isValidName(text)) {
                plugin.send(player, "Faction-Name-Invalid");
                askName(player, then, cancelled);
            } else if (claims().find(text) != null) {
                plugin.send(player, "Faction-Name-Taken", "%name%", text);
                askName(player, then, cancelled);
            } else {
                then.accept(text);
            }
        });
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncPlayerChatEvent event) {
        Consumer<String> prompt = prompts.remove(event.getPlayer().getUniqueId());
        if (prompt == null) return;
        event.setCancelled(true);
        String text = event.getMessage().trim();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (event.getPlayer().isOnline()) prompt.accept(text);
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        prompts.remove(event.getPlayer().getUniqueId());
    }
}
