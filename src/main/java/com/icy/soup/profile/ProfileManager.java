package com.icy.soup.profile;

import com.icy.soup.Soup;
import com.icy.soup.board.Nms;
import com.icy.soup.data.PlayerData;
import com.icy.soup.hook.BoltHook;
import com.icy.soup.hook.FlareHook;
import com.icy.soup.menu.Menu;
import com.icy.soup.util.CC;
import com.icy.soup.util.ClientVersion;
import com.icy.soup.util.Items;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.util.Vector;

import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.net.URL;
import java.net.URLConnection;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collection;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Level;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * "Your Profile": a clickable panel of maps floating in front of the player. It is only packets to
 * that one player: nothing exists on the server, so nobody else can see, click or walk into it.
 * 1.7 clients, and servers without the 1.8 packets, get the same information in a chest menu.
 */
public final class ProfileManager implements Listener {

    private static final Pattern SKIN = Pattern.compile("\"SKIN\"\\s*:\\s*\\{[^}]*?\"url\"\\s*:\\s*\"(https?://textures\\.minecraft\\.net/[^\"]+)\"");

    private static final class Panel {
        Location openedFrom;  // where the player stood
        Location corner;      // viewer's top-left frame block
        Vector right;         // one block to the viewer's right
        Vector toWall;        // from the frames towards the glowstone
        int facing;
        int[] frames;
        final List<Location> wall = new ArrayList<>();
        List<PanelRenderer.Tab> tabs;
        int[] face;
        int open;
        int hover = -1;
        long lastClick;
        /** Tiles the client has; only touched by the render thread. */
        List<byte[]> sent;
        volatile boolean closed;
    }

    private final Soup plugin;
    private final Map<UUID, Panel> panels = new HashMap<>();
    private final Map<UUID, Location> lastSeenAt = new HashMap<>();
    private final Map<UUID, Integer> stillTicks = new HashMap<>();
    private final ExecutorService renderThread = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Soup-Profile");
        t.setDaemon(true);
        return t;
    });
    private PanelNms nms;
    private ClickReader clicks;
    private PanelRenderer renderer;
    private int ticks;

    public ProfileManager(Soup plugin) {
        this.plugin = plugin;
        try (InputStream in = plugin.getResource("panel.font")) {
            nms = new PanelNms();
            clicks = new ClickReader();
            renderer = new PanelRenderer(new PanelFont(in));
        } catch (Throwable t) {
            nms = null;
            plugin.getLogger().warning("The floating profile panel needs a 1.8 server, using a menu instead (" + t + ")");
        }
    }

    public void start() {
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 2L, 2L);
    }

    public void stop() {
        for (UUID uuid : new ArrayList<>(panels.keySet())) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) close(p);
        }
        renderThread.shutdown();
    }

    // ------------------------------------------------------------------ opening

    /** The head in the hotbar was right-clicked. */
    public void use(Player player) {
        if (panels.containsKey(player.getUniqueId())) {
            click(player); // clicking the panel with the head in hand
            return;
        }
        if (nms == null || !plugin.config().getBoolean("profile.panel", true) || ClientVersion.isLegacy(player)) {
            openMenu(player);
            return;
        }
        if (!isStill(player)) {
            plugin.send(player, "Profile-Stand-Still");
            return;
        }
        Panel panel = place(player);
        if (panel == null) {
            plugin.send(player, "Profile-No-Space");
            return;
        }
        panel.tabs = tabs(player);
        panel.openedFrom = player.getLocation();
        panels.put(player.getUniqueId(), panel);
        String skin = skinUrl(player);
        renderThread.execute(() -> {
            panel.face = face(skin);
            draw(player, panel, panel.open, panel.hover, true);
        });
        try {
            clicks.attach(player, panel.frames, () -> Bukkit.getScheduler().runTask(plugin, () -> click(player)));
        } catch (Exception e) {
            plugin.getLogger().log(Level.WARNING, "Profile panel: right-clicks are off for " + player.getName(), e);
        }
        plugin.send(player, "Profile-Opened");
    }

    private boolean isStill(Player player) {
        return stillTicks.getOrDefault(player.getUniqueId(), 0) >= 4 && ((org.bukkit.entity.Entity) player).isOnGround();
    }

    /** Finds a free 5 x 3 spot straight ahead. */
    private Panel place(Player player) {
        Location feet = player.getLocation();
        int facing = Math.floorMod(Math.round(feet.getYaw() / 90f), 4); // looking: 0 south, 1 west, 2 north, 3 east
        Vector ahead = new Vector[]{new Vector(0, 0, 1), new Vector(-1, 0, 0), new Vector(0, 0, -1), new Vector(1, 0, 0)}[facing];
        Vector right = new Vector[]{new Vector(-1, 0, 0), new Vector(0, 0, -1), new Vector(1, 0, 0), new Vector(0, 0, 1)}[facing];
        for (int distance : new int[]{3, 4, 2}) {
            for (int up = 0; up <= 1; up++) {
                Location corner = feet.getBlock().getLocation().add(ahead.clone().multiply(distance))
                        .add(right.clone().multiply(-(PanelRenderer.COLS / 2))).add(0, PanelRenderer.ROWS - 1 + up, 0);
                Panel panel = new Panel();
                panel.corner = corner;
                panel.right = right;
                panel.toWall = ahead;
                panel.facing = (facing + 2) % 4; // the frames look back at the player
                if (!free(panel)) continue;
                panel.frames = new int[PanelRenderer.COLS * PanelRenderer.ROWS];
                for (int i = 0; i < panel.frames.length; i++) panel.frames[i] = PanelNms.nextId();
                return panel;
            }
        }
        return null;
    }

    private static Location tile(Panel panel, int index) {
        return panel.corner.clone().add(panel.right.clone().multiply(index % PanelRenderer.COLS)).subtract(0, index / PanelRenderer.COLS, 0);
    }

    private static boolean free(Panel panel) {
        panel.wall.clear();
        for (int i = 0; i < PanelRenderer.COLS * PanelRenderer.ROWS; i++) {
            Location frame = tile(panel, i);
            Location wall = frame.clone().add(panel.toWall);
            if (frame.getBlockY() > 255 || !isOpen(frame) || !isOpen(wall)) return false;
            panel.wall.add(wall);
        }
        return true;
    }

    private static boolean isOpen(Location l) {
        Material m = l.getBlock().getType();
        return !m.isSolid() && !m.isOccluding();
    }

    // ------------------------------------------------------------------ drawing

    /** Runs on the render thread: draws, then sends only the maps that changed. */
    private void draw(Player player, Panel panel, int open, int hover, boolean first) {
        if (panel.closed) return;
        try {
            List<byte[]> tiles = nms.tiles(renderer.render(theme(), plugin.config().getString("profile.title", "PLAYER"),
                    plugin.config().getString("profile.title-accent", "STATS"), player.getName(), panel.face, panel.tabs, open, hover));
            List<byte[]> before = panel.sent;
            panel.sent = tiles;
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (panel.closed || !player.isOnline()) return;
                try {
                    if (first) showWall(player, panel);
                    for (int i = 0; i < tiles.size(); i++) {
                        if (before == null || !Arrays.equals(before.get(i), tiles.get(i))) nms.sendMap(player, i, tiles.get(i));
                    }
                    if (first) {
                        for (int i = 0; i < panel.frames.length; i++) {
                            Location l = tile(panel, i);
                            nms.spawnFrame(player, panel.frames[i], l.getBlockX(), l.getBlockY(), l.getBlockZ(), panel.facing, i);
                        }
                    }
                } catch (Exception e) {
                    failed(player, e);
                }
            });
        } catch (Throwable t) {
            Bukkit.getScheduler().runTask(plugin, () -> failed(player, t));
        }
    }

    private void failed(Player player, Throwable t) {
        plugin.getLogger().log(Level.WARNING, "The profile panel does not work on this server, using the menu from now on", t);
        close(player);
        nms = null;
        if (player.isOnline()) openMenu(player);
    }

    @SuppressWarnings("deprecation")
    private void showWall(Player player, Panel panel) {
        for (Location l : panel.wall) player.sendBlockChange(l, Material.GLOWSTONE, (byte) 0);
    }

    private PanelRenderer.Theme theme() {
        PanelRenderer.Theme t = new PanelRenderer.Theme();
        t.header = hex("header", t.header);
        t.accent = hex("accent", t.accent);
        t.hover = hex("hover", t.hover);
        return t;
    }

    private int hex(String key, int def) {
        try {
            return Integer.parseInt(plugin.config().getString("profile.colors." + key, "").replace("#", ""), 16) & 0xFFFFFF;
        } catch (NumberFormatException e) {
            return def;
        }
    }

    // ------------------------------------------------------------------ looking and clicking

    private void tick() {
        ticks += 2;
        for (Player p : Bukkit.getOnlinePlayers()) {
            Location now = p.getLocation();
            Location old = lastSeenAt.put(p.getUniqueId(), now);
            boolean same = old != null && old.getWorld().equals(now.getWorld()) && old.distanceSquared(now) < 0.0004;
            stillTicks.put(p.getUniqueId(), same ? Math.min(100, stillTicks.getOrDefault(p.getUniqueId(), 0) + 2) : 0);
        }
        for (UUID uuid : new ArrayList<>(panels.keySet())) {
            Player player = Bukkit.getPlayer(uuid);
            Panel panel = panels.get(uuid);
            if (player == null) {
                forget(uuid);
                continue;
            }
            double max = Math.max(0.5, plugin.config().getDouble("profile.close-after-walking", 2.5));
            if (player.isDead() || !player.getWorld().equals(panel.corner.getWorld())
                    || player.getLocation().distanceSquared(panel.openedFrom) > max * max) {
                close(player);
                continue;
            }
            int hover = target(player, panel);
            if (hover != panel.hover) {
                panel.hover = hover;
                redraw(player, panel);
            }
            if (ticks % 10 == 0) showWall(player, panel); // clicking a fake block makes the server erase it
        }
    }

    private void redraw(Player player, Panel panel) {
        int open = panel.open;
        int hover = panel.hover;
        renderThread.execute(() -> draw(player, panel, open, hover, false));
    }

    /** Where the crosshair meets the panel. */
    private static int target(Player player, Panel panel) {
        Location eye = player.getEyeLocation();
        double[] uv = project(eye.toVector(), eye.getDirection(), panel.corner.toVector(), panel.right, panel.toWall);
        return uv == null ? -1 : PanelRenderer.hit(uv[0], uv[1], panel.tabs.size());
    }

    /** Eye ray -> panel pixels, or null when it misses. corner is the block of the top-left frame. */
    static double[] project(Vector eye, Vector direction, Vector corner, Vector right, Vector toWall) {
        // point on the face of the maps: the far side of the frame's block, one pixel in front of the wall
        Vector centre = corner.clone().add(new Vector(0.5, 0.5, 0.5));
        Vector topLeft = centre.clone().add(toWall.clone().multiply(0.5 - 1 / 16.0)).subtract(right.clone().multiply(0.5)).add(new Vector(0, 0.5, 0));
        double towards = direction.dot(toWall);
        if (towards < 1e-4) return null;
        double distance = topLeft.clone().subtract(eye).dot(toWall) / towards;
        if (distance <= 0 || distance > 12) return null;
        Vector hit = eye.clone().add(direction.clone().multiply(distance)).subtract(topLeft);
        double x = hit.dot(right) * 128;
        double y = -hit.getY() * 128;
        return x < 0 || y < 0 || x >= PanelRenderer.W || y >= PanelRenderer.H ? null : new double[]{x, y};
    }

    private void click(Player player) {
        Panel panel = panels.get(player.getUniqueId());
        if (panel == null) return;
        long now = System.currentTimeMillis();
        if (now - panel.lastClick < 150) return; // one click can arrive as two packets
        panel.lastClick = now;
        int at = target(player, panel);
        if (at == PanelRenderer.CLOSE) {
            close(player);
        } else if (at >= 0 && at != panel.open) {
            panel.open = at;
            panel.hover = at;
            redraw(player, panel);
        }
    }

    @EventHandler
    public void onSwing(PlayerAnimationEvent event) {
        if (panels.containsKey(event.getPlayer().getUniqueId())) click(event.getPlayer());
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() == Action.PHYSICAL || !panels.containsKey(event.getPlayer().getUniqueId())) return;
        Player player = event.getPlayer();
        if (System.currentTimeMillis() - panels.get(player.getUniqueId()).lastClick >= 150) click(player);
    }

    public void close(Player player) {
        Panel panel = panels.get(player.getUniqueId());
        if (panel == null) return;
        forget(player.getUniqueId());
        clicks.detach(player);
        if (!player.isOnline()) return;
        try {
            nms.destroy(player, panel.frames);
        } catch (Exception ignored) {
        }
        World world = player.getWorld();
        for (Location l : panel.wall) {
            if (l.getWorld().equals(world)) restore(player, l);
        }
    }

    @SuppressWarnings("deprecation")
    private static void restore(Player player, Location l) {
        player.sendBlockChange(l, l.getBlock().getType(), l.getBlock().getData());
    }

    private void forget(UUID uuid) {
        Panel panel = panels.remove(uuid);
        if (panel == null) return;
        panel.closed = true;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        forget(uuid);
        lastSeenAt.remove(uuid);
        stillTicks.remove(uuid);
    }

    // ------------------------------------------------------------------ content

    private List<PanelRenderer.Tab> tabs(Player player) {
        PlayerData d = plugin.data().get(player);
        List<PanelRenderer.Tab> out = new ArrayList<>();
        out.add(new PanelRenderer.Tab("star", "FIRST LOGIN", "FIRST LOGIN", date(d.firstLogin), time(d.firstLogin)));
        out.add(new PanelRenderer.Tab("clock", "LAST LOGIN", "LAST LOGIN",
                d.previousLogin <= 0 ? "TODAY" : date(d.previousLogin), d.previousLogin <= 0 ? "This is your first visit" : time(d.previousLogin)));
        long minutes = d.totalPlaytime() / 60_000;
        out.add(new PanelRenderer.Tab("hourglass", "PLAYTIME", "SOUP PLAYTIME",
                minutes / 1440 + "D " + minutes / 60 % 24 + "H " + minutes % 60 + "M", "On SoupPvP"));
        out.add(new PanelRenderer.Tab("sword", "COMBAT", "COMBAT", CC.number(d.kills) + (d.kills == 1 ? " KILL" : " KILLS"),
                CC.number(d.deaths) + " deaths - " + String.format(Locale.US, "%.2f", d.kills / (double) Math.max(1, d.deaths))
                        + " K/D - best streak " + CC.number(d.bestStreak)));
        Object[] p = BoltHook.lastPunishment(player.getUniqueId());
        out.add(new PanelRenderer.Tab("gavel", "PUNISHMENT", "LAST PUNISHMENT", p == null ? "NEVER" : (String) p[0],
                p == null ? "Clean record" : CC.strip((String) p[1]) + " - " + longDate((long) p[2])));
        Object[] rank = FlareHook.lastRank(player);
        out.add(new PanelRenderer.Tab("crown", "LAST RANK", "LAST RANK", rank == null ? "DEFAULT" : CC.strip((String) rank[0]).toUpperCase(Locale.ROOT),
                rank == null || (long) rank[1] <= 0 ? "" : "Received on " + longDate((long) rank[1])));
        return out;
    }

    private void openMenu(Player player) {
        Menu menu = new Menu("&8Your Profile", 27);
        Material[] icons = {Material.NETHER_STAR, Material.WATCH, Material.BED, Material.DIAMOND_SWORD, Material.ANVIL, Material.GOLD_HELMET};
        int[] slots = {10, 11, 12, 14, 15, 16};
        List<PanelRenderer.Tab> tabs = tabs(player);
        for (int i = 0; i < tabs.size(); i++) {
            PanelRenderer.Tab t = tabs.get(i);
            menu.set(slots[i], Items.of(icons[i], 0, "&b&l" + t.title, Arrays.asList("&f" + t.value, "&7" + t.detail)), null);
        }
        menu.open(player);
    }

    private static String format(String pattern, long at) {
        SimpleDateFormat f = new SimpleDateFormat(pattern, Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f.format(new Date(at));
    }

    private static String date(long at) {
        return format("MMM d, yyyy", at).toUpperCase(Locale.ROOT);
    }

    private static String time(long at) {
        return format("HH:mm", at) + " UTC";
    }

    private static String longDate(long at) {
        return format("MMMM d, yyyy", at);
    }

    // ------------------------------------------------------------------ face

    private static String skinUrl(Player player) {
        try {
            Object profile = Nms.handle(player).getClass().getMethod("getProfile").invoke(Nms.handle(player));
            Object properties = profile.getClass().getMethod("getProperties").invoke(profile);
            Collection<?> textures = (Collection<?>) properties.getClass().getMethod("get", Object.class).invoke(properties, "textures");
            for (Object texture : textures) {
                String json = new String(Base64.getDecoder().decode((String) texture.getClass().getMethod("getValue").invoke(texture)), "UTF-8");
                Matcher m = SKIN.matcher(json);
                if (m.find()) return m.group(1).replace("http://", "https://");
            }
        } catch (Throwable ignored) {
            // no skin: the box stays dark
        }
        return null;
    }

    /** 8 x 8 face with the hat layer on top, or null. */
    private static int[] face(String url) {
        if (url == null) return null;
        try {
            URLConnection c = new URL(url).openConnection();
            c.setConnectTimeout(1500);
            c.setReadTimeout(1500);
            BufferedImage skin;
            try (InputStream in = c.getInputStream()) {
                skin = javax.imageio.ImageIO.read(in);
            }
            int[] out = new int[64];
            for (int i = 0; i < 64; i++) {
                int hat = skin.getRGB(40 + i % 8, 8 + i / 8);
                out[i] = ((hat >>> 24) > 127 ? hat : skin.getRGB(8 + i % 8, 8 + i / 8)) & 0xFFFFFF;
            }
            return out;
        } catch (Throwable t) {
            return null;
        }
    }
}
