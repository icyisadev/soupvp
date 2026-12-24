package com.icy.soup.command;

import com.icy.soup.Soup;
import com.icy.soup.claim.Claim;
import com.icy.soup.claim.ClaimManager;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** /f - Mage's system-faction tools, without the player factions. */
public final class FactionCommand implements TabExecutor {

    private static final List<String> SUBS = Arrays.asList("help", "show", "list", "map");
    private static final List<String> ADMIN_SUBS = Arrays.asList("editor", "wand", "createsystem", "claimfor", "unclaim", "forcedisband");
    private static final String CREATE_USAGE = "/f createsystem <name> <SAFEZONE|WARZONE>";

    private final Soup plugin;

    public FactionCommand(Soup plugin) {
        this.plugin = plugin;
    }

    private ClaimManager claims() {
        return plugin.claims();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "help" : args[0].toLowerCase(Locale.ROOT);
        if (ADMIN_SUBS.contains(sub) && !sender.hasPermission("soup.claim")) {
            plugin.send(sender, "No-Permission");
            return true;
        }
        boolean needsPlayer = Arrays.asList("editor", "map", "wand", "claimfor", "unclaim").contains(sub);
        if (needsPlayer && !(sender instanceof Player)) {
            plugin.send(sender, "Players-Only");
            return true;
        }
        switch (sub) {
            case "help":
                plugin.send(sender, "Faction-Help");
                if (sender.hasPermission("soup.claim")) plugin.send(sender, "Faction-Help-Admin");
                break;
            case "show": case "who": case "info": case "i": show(sender, args); break;
            case "list": list(sender); break;
            case "map": plugin.factionMap().toggle((Player) sender); break;
            case "editor": plugin.factionEditor().open((Player) sender, 0); break;
            case "wand":
                ((Player) sender).getInventory().addItem(claims().wand());
                plugin.send(sender, "Faction-Wand");
                break;
            case "createsystem": create(sender, args); break;
            case "claimfor": claimFor((Player) sender, args); break;
            case "unclaim": unclaim((Player) sender); break;
            case "forcedisband": disband(sender, args); break;
            default: plugin.send(sender, "Faction-Unknown-Subcommand"); break;
        }
        return true;
    }

    /** args[1] as an existing faction; sends the usage or not-found message and returns null otherwise. */
    private String faction(CommandSender sender, String[] args, String usage) {
        if (args.length < 2) {
            plugin.send(sender, "Faction-Usage", "%usage%", usage);
            return null;
        }
        String name = claims().find(args[1]);
        if (name == null) plugin.send(sender, "Faction-Not-Found", "%faction%", args[1]);
        return name;
    }

    private void show(CommandSender sender, String[] args) {
        String name = faction(sender, args, "/f show <faction>");
        if (name == null) return;
        plugin.send(sender, "Faction-Show", "%faction%", claims().display(name), "%type%", claims().factions().get(name).name(),
                "%claims%", String.valueOf(claims().of(name).size()));
    }

    private void list(CommandSender sender) {
        plugin.send(sender, "Faction-List-Header");
        int position = 1;
        for (Map.Entry<String, Claim.Type> f : claims().factions().entrySet()) {
            plugin.send(sender, "Faction-List-Entry", "%position%", String.valueOf(position++), "%faction%", claims().display(f.getKey()),
                    "%type%", f.getValue().name(), "%claims%", String.valueOf(claims().of(f.getKey()).size()));
        }
    }

    private void create(CommandSender sender, String[] args) {
        Claim.Type type = args.length < 3 ? null : ClaimManager.type(args[2]);
        if (type == null) {
            plugin.send(sender, "Faction-Usage", "%usage%", CREATE_USAGE);
        } else if (!ClaimManager.isValidName(args[1])) {
            plugin.send(sender, "Faction-Name-Invalid");
        } else if (claims().find(args[1]) != null) {
            plugin.send(sender, "Faction-Name-Taken", "%name%", args[1]);
        } else {
            claims().create(args[1], type);
            plugin.send(sender, "Faction-Created", "%faction%", args[1], "%type%", type.name());
        }
    }

    private void claimFor(Player player, String[] args) {
        String name = faction(player, args, "/f claimfor <faction>");
        if (name == null) return;
        Claim claim = claims().selection(player, name);
        if (claim == null) {
            plugin.send(player, "Claim-No-Selection");
            return;
        }
        claims().add(claim);
        claims().clearSelection(player);
        plugin.send(player, "Faction-Claimed", "%faction%", name, "%blocks%", String.valueOf(claim.area()));
    }

    private void unclaim(Player player) {
        Claim here = claims().at(player.getLocation());
        if (here == null) {
            plugin.send(player, "Claim-None-Here");
            return;
        }
        claims().remove(here);
        plugin.send(player, "Claim-Removed", "%claim%", claims().display(here));
    }

    private void disband(CommandSender sender, String[] args) {
        String name = faction(sender, args, "/f forcedisband <faction>");
        if (name == null) return;
        claims().disband(name);
        plugin.broadcast("Faction-Disbanded", "%faction%", name, "%player%", sender.getName());
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> options = new ArrayList<>();
        boolean admin = sender.hasPermission("soup.claim");
        if (args.length == 1) {
            options.addAll(SUBS);
            if (admin) options.addAll(ADMIN_SUBS);
        } else if (args.length == 2 && (args[0].equalsIgnoreCase("show")
                || admin && (args[0].equalsIgnoreCase("claimfor") || args[0].equalsIgnoreCase("forcedisband")))) {
            options.addAll(claims().factions().keySet());
        } else if (args.length == 3 && admin && args[0].equalsIgnoreCase("createsystem")) {
            for (Claim.Type t : Claim.Type.values()) options.add(t.name());
        }
        String last = args[args.length - 1].toLowerCase(Locale.ROOT);
        options.removeIf(o -> !o.toLowerCase(Locale.ROOT).startsWith(last));
        return options;
    }
}
