package com.icy.soup.command;

import com.icy.soup.Soup;
import com.icy.soup.bounty.BountyManager;
import com.icy.soup.claim.Claim;
import com.icy.soup.data.PlayerData;
import com.icy.soup.kit.Kit;
import com.icy.soup.util.CC;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** /spawn /setspawn /bounty /claim /soup */
public final class Commands implements TabExecutor {

    private final Soup plugin;

    public Commands(Soup plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String name = command.getName().toLowerCase(Locale.ROOT);
        if (name.equals("soup")) {
            soup(sender, args);
            return true;
        }
        if (!(sender instanceof Player)) {
            plugin.send(sender, "Players-Only");
            return true;
        }
        Player player = (Player) sender;
        switch (name) {
            case "spawn":
                plugin.spawn().startWarmup(player);
                break;
            case "setspawn":
                if (denied(player, "soup.setspawn")) break;
                plugin.spawn().setLocation(player.getLocation());
                plugin.send(player, "Spawn-Set");
                break;
            case "bounty":
                if (args.length == 0) plugin.bounties().open(player, 0);
                else if (args.length == 3 && args[0].equalsIgnoreCase("add")) plugin.bounties().add(player, args[1], args[2]);
                else plugin.send(player, "Bounty-Usage");
                break;
            case "claim":
                if (!denied(player, "soup.claim")) claim(player, args);
                break;
            default:
                break;
        }
        return true;
    }

    private boolean denied(CommandSender sender, String permission) {
        if (sender.hasPermission(permission)) return false;
        plugin.send(sender, "No-Permission");
        return true;
    }

    // ------------------------------------------------------------------ /claim

    private void claim(Player player, String[] args) {
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "wand":
                player.getInventory().addItem(plugin.claims().wand());
                plugin.send(player, "Claim-Wand");
                break;
            case "spawn":
            case "warzone": {
                String faction = sub.equals("spawn") ? "Spawn" : "Warzone";
                if (plugin.claims().find(faction) == null) {
                    plugin.claims().create(faction, sub.equals("spawn") ? Claim.Type.SAFEZONE : Claim.Type.WARZONE);
                }
                Claim claim = plugin.claims().selection(player, plugin.claims().find(faction));
                if (claim == null) {
                    plugin.send(player, "Claim-No-Selection");
                    break;
                }
                plugin.claims().add(claim);
                plugin.claims().clearSelection(player);
                plugin.send(player, "Claim-Created", "%claim%", plugin.claims().display(claim));
                break;
            }
            case "remove": {
                Claim here = plugin.claims().at(player.getLocation());
                if (here == null) {
                    plugin.send(player, "Claim-None-Here");
                    break;
                }
                plugin.claims().remove(here);
                plugin.send(player, "Claim-Removed", "%claim%", plugin.claims().display(here));
                break;
            }
            case "list":
                if (plugin.claims().all().isEmpty()) plugin.send(player, "Claim-List-Empty");
                for (Claim c : plugin.claims().all()) CC.send(player, plugin.claims().display(c) + " &7" + c.pretty());
                break;
            default:
                plugin.send(player, "Claim-Usage");
                break;
        }
    }

    // ------------------------------------------------------------------ /soup

    private void soup(CommandSender sender, String[] args) {
        if (denied(sender, "soup.admin")) return;
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("reload")) {
            plugin.reloadFiles();
            plugin.send(sender, "Reloaded");
        } else if (sub.equals("kit") && args.length == 3 && args[1].equalsIgnoreCase("create")) {
            if (!(sender instanceof Player)) {
                plugin.send(sender, "Players-Only");
            } else if (!args[2].matches("[A-Za-z0-9_-]{1,32}")) {
                plugin.send(sender, "Kit-Bad-Name");
            } else {
                plugin.kits().create((Player) sender, args[2]);
                plugin.send(sender, "Kit-Created", "%kit%", args[2]);
            }
        } else if (sub.equals("kit") && args.length == 3 && args[1].equalsIgnoreCase("delete")) {
            plugin.send(sender, plugin.kits().delete(args[2]) ? "Kit-Deleted" : "Kit-Not-Found", "%kit%", args[2]);
        } else if (sub.equals("credits") && args.length == 4 && Arrays.asList("give", "take", "set").contains(args[1].toLowerCase(Locale.ROOT))) {
            credits(sender, args[1].toLowerCase(Locale.ROOT), args[2], args[3]);
        } else {
            plugin.send(sender, "Soup-Usage");
        }
    }

    private void credits(CommandSender sender, String action, String name, String amountText) {
        long amount;
        try {
            amount = Long.parseLong(amountText.replace(",", ""));
            if (amount < 0) throw new NumberFormatException();
        } catch (NumberFormatException e) {
            plugin.send(sender, "Invalid-Amount");
            return;
        }
        plugin.findPlayer(name, target -> {
            if (target == null) {
                plugin.send(sender, "Player-Not-Found", "%player%", name);
                return;
            }
            // they may have joined during an offline lookup
            PlayerData live = plugin.data().getOnline(target.uuid);
            PlayerData data = live == null ? target : live;
            data.credits = action.equals("set") ? amount : Math.max(0, data.credits + (action.equals("give") ? amount : -amount));
            if (live == null) plugin.database().setCreditsOffline(data.uuid, data.credits);
            plugin.send(sender, "Credits-Changed", "%player%", data.name, "%credits%", CC.number(data.credits));
        });
    }

    // ------------------------------------------------------------------ tab completion

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> options = new ArrayList<>();
        String last = args[args.length - 1];
        switch (command.getName().toLowerCase(Locale.ROOT)) {
            case "bounty":
                if (args.length == 1) options.add("add");
                else if (args.length == 2) return BountyManager.onlineNames(last, sender instanceof Player ? (Player) sender : null);
                break;
            case "claim":
                if (args.length == 1 && sender.hasPermission("soup.claim")) options.addAll(Arrays.asList("wand", "spawn", "warzone", "remove", "list"));
                break;
            case "soup":
                if (!sender.hasPermission("soup.admin")) break;
                if (args.length == 1) options.addAll(Arrays.asList("reload", "kit", "credits"));
                else if (args.length == 2 && args[0].equalsIgnoreCase("kit")) options.addAll(Arrays.asList("create", "delete"));
                else if (args.length == 2 && args[0].equalsIgnoreCase("credits")) options.addAll(Arrays.asList("give", "take", "set"));
                else if (args.length == 3 && args[0].equalsIgnoreCase("credits")) return BountyManager.onlineNames(last, null);
                else if (args.length == 3 && args[0].equalsIgnoreCase("kit")) for (Kit k : plugin.kits().all()) options.add(k.id);
                break;
            default:
                return Collections.emptyList();
        }
        options.removeIf(o -> !o.toLowerCase(Locale.ROOT).startsWith(last.toLowerCase(Locale.ROOT)));
        return options;
    }
}
