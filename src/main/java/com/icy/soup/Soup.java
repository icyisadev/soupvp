package com.icy.soup;

import com.icy.soup.ability.AbilityManager;
import com.icy.soup.board.BoardManager;
import com.icy.soup.board.ChatListener;
import com.icy.soup.board.TabManager;
import com.icy.soup.bounty.BountyManager;
import com.icy.soup.claim.BorderManager;
import com.icy.soup.claim.ClaimListener;
import com.icy.soup.claim.ClaimManager;
import com.icy.soup.claim.FactionEditor;
import com.icy.soup.claim.FactionMap;
import com.icy.soup.combat.CombatManager;
import com.icy.soup.combat.Levels;
import com.icy.soup.command.Commands;
import com.icy.soup.command.FactionCommand;
import com.icy.soup.data.DataManager;
import com.icy.soup.data.Database;
import com.icy.soup.data.PlayerData;
import com.icy.soup.hook.FlareHook;
import com.icy.soup.kit.KitManager;
import com.icy.soup.lunar.DirectHook;
import com.icy.soup.lunar.LunarHook;
import com.icy.soup.menu.MenuListener;
import com.icy.soup.perk.PerkManager;
import com.icy.soup.profile.ProfileManager;
import com.icy.soup.refill.RefillManager;
import com.icy.soup.spawn.SpawnManager;
import com.icy.soup.util.CC;
import com.icy.soup.util.ConfigFile;
import com.icy.soup.util.Reflect;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.SimpleCommandMap;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Future;
import java.util.function.Consumer;
import java.util.logging.Level;

/** SoupPvP core for PvPTown. */
public final class Soup extends JavaPlugin {

    private static final String[] BANNER = {
            "&b  _________________   ____ _____________ ",
            "&b /   _____/\\_____  \\ |    |   \\______   \\",
            "&b \\_____  \\  /   |   \\|    |   /|     ___/",
            "&b /        \\/    |    \\    |  / |    |    ",
            "&b/_______  /\\_______  /______/  |____|    ",
            "&b        \\/         \\/                    "};

    private ConfigFile config;
    private ConfigFile messages;
    private Database database;
    private DataManager data;
    private Levels levels;
    private ClaimManager claims;
    private BorderManager border;
    private FactionMap factionMap;
    private FactionEditor factionEditor;
    private SpawnManager spawn;
    private KitManager kits;
    private PerkManager perks;
    private AbilityManager abilities;
    private CombatManager combat;
    private RefillManager refill;
    private BountyManager bounties;
    private BoardManager boards;
    private TabManager tab;
    private ProfileManager profiles;
    private LunarHook lunar = LunarHook.NONE;
    /** player + message -> next time it may be sent, for messages a player can trigger every tick */
    private final Map<String, Long> quiet = new HashMap<>();

    @Override
    public void onEnable() {
        config = new ConfigFile(this, "config.yml", true);
        messages = new ConfigFile(this, "messages.yml", true);
        database = new Database(this);
        boolean connected = database.connect();
        for (String line : BANNER) Bukkit.getConsoleSender().sendMessage(CC.t(line));
        Bukkit.getConsoleSender().sendMessage(CC.t("&fAuthor: &bIcy &8| &fDatabase: " + (connected ? "&aenabled" : "&cdisabled")
                + " &8(" + database.typeName() + ")"));

        Reflect.clear();
        getLogger().info(FlareHook.init() ? "Hooked into Flare." : "Flare not found: rank colours, chat colours and rank info are off.");

        data = new DataManager(this);
        levels = new Levels(this);
        claims = new ClaimManager(this);
        spawn = new SpawnManager(this);
        kits = new KitManager(this);
        perks = new PerkManager(this);
        abilities = new AbilityManager(this);
        combat = new CombatManager(this);
        refill = new RefillManager(this);
        bounties = new BountyManager(this);
        boards = new BoardManager(this);
        tab = new TabManager(this);
        profiles = new ProfileManager(this);
        border = new BorderManager(this);
        factionMap = new FactionMap(this);
        factionEditor = new FactionEditor(this);
        bounties.load();

        for (Listener l : new Listener[]{data, spawn, perks, abilities, combat, boards, tab, profiles, border, factionMap, factionEditor, new ClaimListener(this),
                refill, new ChatListener(this), new MenuListener(this)}) {
            Bukkit.getPluginManager().registerEvents(l, this);
        }
        data.start();
        spawn.start();
        perks.start();
        abilities.start();
        boards.start();
        tab.start();
        profiles.start();
        border.start();
        hookLunar();

        Commands commands = new Commands(this);
        for (String name : getDescription().getCommands().keySet()) {
            PluginCommand c = getCommand(name);
            if (c == null) continue;
            c.setExecutor(commands);
            c.setTabCompleter(commands);
        }
        FactionCommand faction = new FactionCommand(this);
        getCommand("faction").setExecutor(faction);
        getCommand("faction").setTabCompleter(faction);
        Bukkit.getScheduler().runTask(this, this::takeCommands);
        Bukkit.getScheduler().runTaskLater(this, this::takeCommands, 100L); // plugins that register late
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            long now = System.currentTimeMillis();
            quiet.values().removeIf(t -> t < now);
        }, 1200L, 1200L);
    }

    @Override
    public void onDisable() {
        if (profiles != null) profiles.stop();
        if (abilities != null) abilities.stop();
        if (border != null) border.clearAll();
        if (factionMap != null) factionMap.hideAll();
        if (boards != null) boards.stop();
        try {
            lunar.stop();
        } catch (Throwable ignored) {
            // Apollo went first
        }
        if (data != null) data.saveAll();
        if (database != null) database.close();
    }

    private void hookLunar() {
        if (Bukkit.getPluginManager().isPluginEnabled("Apollo-Bukkit")) {
            try {
                // by name, so its classes are only needed when Apollo-Bukkit is there
                LunarHook hook = (LunarHook) Class.forName("com.icy.soup.lunar.ApolloHook").getConstructor(Soup.class).newInstance(this);
                hook.start();
                lunar = hook;
                getLogger().info("Lunar Client support is on, through Apollo-Bukkit.");
                return;
            } catch (Throwable t) {
                getLogger().log(Level.WARNING, "Could not hook into Apollo-Bukkit, talking to Lunar Client directly instead.", t);
            }
        }
        lunar = new DirectHook(this);
        lunar.start();
        getLogger().info("Lunar Client support is on.");
    }

    /**
     * Flare's essentials module also has /spawn and /setspawn and loads first, so the plain names are taken
     * back here. Same for /f, which Flare uses for friends (/friend still works): Mage does this too.
     */
    @SuppressWarnings("unchecked")
    private void takeCommands() {
        try {
            Object map = Bukkit.getServer().getClass().getMethod("getCommandMap").invoke(Bukkit.getServer());
            Field field = SimpleCommandMap.class.getDeclaredField("knownCommands");
            field.setAccessible(true);
            Map<String, Command> known = (Map<String, Command>) field.get(map);
            for (String name : getDescription().getCommands().keySet()) {
                Command ours = known.get("soup:" + name);
                if (ours == null) continue;
                known.put(name, ours);
                if (!name.equals("faction")) continue;
                // from plugin.yml: Bukkit forgets aliases that another plugin already had
                for (Object alias : (List<?>) getDescription().getCommands().get(name).get("aliases")) known.put((String) alias, ours);
            }
        } catch (Throwable t) {
            getLogger().warning("Could not take over /spawn and /setspawn: " + t);
        }
    }

    public void reloadFiles() {
        config.reload();
        messages.reload();
        claims.load();
        kits.load();
        perks.load();
        boards.load();
        tab.load();
    }

    // ------------------------------------------------------------------ messages

    /** Pairs of placeholder, value. */
    public String msg(String key, String... replace) {
        String s = messages.get().getString(key, "");
        for (int i = 0; i + 1 < replace.length; i += 2) s = s.replace(replace[i], replace[i + 1]);
        return s;
    }

    public void send(CommandSender to, String key, String... replace) {
        if (key == null) return;
        for (String line : msg(key, replace).split("\n")) CC.send(to, line);
    }

    /** At most once per that many milliseconds for each player. */
    public void send(Player to, String key, long every) {
        long now = System.currentTimeMillis();
        String id = to.getUniqueId() + key;
        if (quiet.getOrDefault(id, 0L) > now) return;
        quiet.put(id, now + every);
        send(to, key);
    }

    public void broadcast(String key, String... replace) {
        String s = msg(key, replace);
        if (s.isEmpty()) return;
        for (Player p : Bukkit.getOnlinePlayers()) CC.send(p, s);
        CC.send(Bukkit.getConsoleSender(), s);
    }

    /** Online players first, then the database. The callback runs on the main thread, with null for unknown names. */
    public void findPlayer(String name, Consumer<PlayerData> then) {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getName().equalsIgnoreCase(name)) {
                then.accept(data.get(p));
                return;
            }
        }
        if (!database.isEnabled()) {
            then.accept(null);
            return;
        }
        Future<PlayerData> future = database.findByName(name);
        Bukkit.getScheduler().runTaskAsynchronously(this, () -> {
            PlayerData found = null;
            try {
                found = future.get();
            } catch (Exception e) {
                getLogger().log(Level.WARNING, "Could not look up " + name, e);
            }
            PlayerData result = found;
            Bukkit.getScheduler().runTask(this, () -> then.accept(result));
        });
    }

    // ------------------------------------------------------------------ parts

    public YamlConfiguration config() {
        return config.get();
    }

    public Database database() {
        return database;
    }

    public DataManager data() {
        return data;
    }

    public Levels levels() {
        return levels;
    }

    public ClaimManager claims() {
        return claims;
    }

    public BorderManager border() {
        return border;
    }

    public FactionMap factionMap() {
        return factionMap;
    }

    public FactionEditor factionEditor() {
        return factionEditor;
    }

    public SpawnManager spawn() {
        return spawn;
    }

    public KitManager kits() {
        return kits;
    }

    public PerkManager perks() {
        return perks;
    }

    public AbilityManager abilities() {
        return abilities;
    }

    public CombatManager combat() {
        return combat;
    }

    public RefillManager refill() {
        return refill;
    }

    public BountyManager bounties() {
        return bounties;
    }

    public ProfileManager profiles() {
        return profiles;
    }

    public LunarHook lunar() {
        return lunar;
    }
}
