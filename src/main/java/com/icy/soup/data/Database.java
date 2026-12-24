package com.icy.soup.data;

import com.icy.soup.Soup;
import org.bukkit.configuration.ConfigurationSection;

import java.io.File;
import java.sql.Connection;
import java.sql.Driver;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;

/**
 * MySQL or SQLite. All queries run in order on one thread, so a player's save on quit always
 * finishes before the load when they rejoin.
 */
public final class Database {

    private static final String COLUMNS = "uuid,name,kills,deaths,killstreak,best_streak,credits,kit,previous_kit,"
            + "owned_perks,active_perks,first_login,last_login,playtime,owned_kits";

    private final Soup plugin;
    private final boolean mysql;
    private final String prefix;
    private final ExecutorService thread = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Soup-Database");
        t.setDaemon(true);
        return t;
    });
    private Connection connection;
    private volatile boolean enabled;

    public Database(Soup plugin) {
        this.plugin = plugin;
        this.mysql = plugin.config().getString("database.type", "SQLITE").trim().toUpperCase(Locale.ROOT).startsWith("MY");
        this.prefix = plugin.config().getString("database.mysql.table-prefix", "soup_").replaceAll("[^A-Za-z0-9_]", "");
    }

    public String typeName() {
        return mysql ? "MySQL" : "SQLite";
    }

    public boolean isEnabled() {
        return enabled;
    }

    /** Connects and creates the tables. */
    public boolean connect() {
        try {
            thread.submit((Callable<Void>) () -> {
                Connection c = connection();
                String text = mysql ? " CHARACTER SET utf8mb4" : "";
                try (Statement s = c.createStatement()) {
                    s.executeUpdate("CREATE TABLE IF NOT EXISTS " + prefix + "players (uuid VARCHAR(36) NOT NULL PRIMARY KEY, "
                            + "name VARCHAR(16) NOT NULL, kills INT NOT NULL, deaths INT NOT NULL, killstreak INT NOT NULL, "
                            + "best_streak INT NOT NULL, credits BIGINT NOT NULL, kit VARCHAR(64) NOT NULL, "
                            + "previous_kit VARCHAR(64) NOT NULL, owned_perks TEXT NOT NULL, active_perks TEXT NOT NULL, "
                            + "first_login BIGINT NOT NULL, last_login BIGINT NOT NULL, playtime BIGINT NOT NULL, owned_kits TEXT)" + text);
                    s.executeUpdate("CREATE TABLE IF NOT EXISTS " + prefix + "bounties (uuid VARCHAR(36) NOT NULL PRIMARY KEY, "
                            + "name VARCHAR(16) NOT NULL, amount BIGINT NOT NULL)" + text);
                    // tables made before kits could be bought
                    try (ResultSet rs = s.executeQuery("SELECT owned_kits FROM " + prefix + "players LIMIT 1")) {
                        rs.next();
                    } catch (SQLException missing) {
                        s.executeUpdate("ALTER TABLE " + prefix + "players ADD COLUMN owned_kits TEXT");
                    }
                }
                return null;
            }).get(20, TimeUnit.SECONDS);
            enabled = true;
        } catch (Exception e) {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            plugin.getLogger().severe("Could not connect to " + typeName() + ": " + cause);
            plugin.getLogger().severe("Stats, credits and bounties will NOT be saved until this is fixed (config.yml -> database).");
        }
        return enabled;
    }

    private Connection connection() throws Exception {
        if (connection != null) {
            if (!mysql) return connection;
            try {
                if (connection.isValid(3)) return connection;
            } catch (SQLException ignored) {
            }
            closeQuietly();
        }
        Properties props = new Properties();
        String url;
        Driver driver;
        if (mysql) {
            ConfigurationSection c = plugin.config().getConfigurationSection("database.mysql");
            props.setProperty("user", c.getString("username", "root"));
            props.setProperty("password", c.getString("password", ""));
            props.setProperty("useSSL", String.valueOf(c.getBoolean("use-ssl", false)));
            props.setProperty("allowPublicKeyRetrieval", "true");
            props.setProperty("characterEncoding", "UTF-8");
            props.setProperty("connectionTimeZone", "UTC");
            props.setProperty("connectTimeout", "8000");
            props.setProperty("socketTimeout", "15000");
            url = "jdbc:mysql://" + c.getString("host", "localhost") + ":" + c.getInt("port", 3306) + "/" + c.getString("database", "soup");
            driver = (Driver) Class.forName("com.mysql.cj.jdbc.Driver").getDeclaredConstructor().newInstance();
        } else {
            File file = new File(plugin.getDataFolder(), "soup.db");
            plugin.getDataFolder().mkdirs();
            url = "jdbc:sqlite:" + file.getPath();
            // part of every 1.7 / 1.8 CraftBukkit, Spigot and Paper jar
            driver = (Driver) Class.forName("org.sqlite.JDBC").getDeclaredConstructor().newInstance();
        }
        connection = driver.connect(url, props);
        if (connection == null) throw new SQLException("driver refused " + url);
        return connection;
    }

    private void closeQuietly() {
        try {
            if (connection != null) connection.close();
        } catch (Exception ignored) {
        }
        connection = null;
    }

    // ------------------------------------------------------------------ players

    /** Waits for the row. A new player gets null. Throws when the database can't answer. */
    public PlayerData loadBlocking(UUID uuid) throws Exception {
        return thread.submit(() -> query("SELECT " + COLUMNS + " FROM " + prefix + "players WHERE uuid=?", uuid.toString()))
                .get(10, TimeUnit.SECONDS);
    }

    /** Case-insensitive lookup by name, used for offline bounties and /soup credits. */
    public Future<PlayerData> findByName(String name) {
        return thread.submit(() -> query("SELECT " + COLUMNS + " FROM " + prefix
                + "players WHERE LOWER(name)=? ORDER BY last_login DESC", name.toLowerCase(Locale.ROOT)));
    }

    private PlayerData query(String sql, String arg) throws Exception {
        try (PreparedStatement ps = connection().prepareStatement(sql)) {
            ps.setString(1, arg);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                PlayerData d = new PlayerData(UUID.fromString(rs.getString("uuid")), rs.getString("name"));
                d.kills = rs.getInt("kills");
                d.deaths = rs.getInt("deaths");
                d.killstreak = rs.getInt("killstreak");
                d.bestStreak = rs.getInt("best_streak");
                d.credits = rs.getLong("credits");
                d.kit = rs.getString("kit");
                d.previousKit = rs.getString("previous_kit");
                split(rs.getString("owned_perks"), d.ownedPerks);
                split(rs.getString("active_perks"), d.activePerks);
                split(rs.getString("owned_kits"), d.ownedKits);
                d.firstLogin = rs.getLong("first_login");
                d.lastLogin = rs.getLong("last_login");
                d.playtime = rs.getLong("playtime");
                return d;
            }
        }
    }

    private static void split(String s, Set<String> into) {
        if (s != null && !s.isEmpty()) into.addAll(Arrays.asList(s.split(",")));
    }

    public void save(List<PlayerData> copies) {
        if (!enabled || copies.isEmpty()) return;
        run("save players", () -> {
            Connection c = connection();
            c.setAutoCommit(false);
            // REPLACE works on both MySQL and the old SQLite that ships with 1.8
            try (PreparedStatement ps = c.prepareStatement("REPLACE INTO " + prefix + "players (" + COLUMNS
                    + ") VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)")) {
                for (PlayerData d : copies) {
                    ps.setString(1, d.uuid.toString());
                    ps.setString(2, d.name);
                    ps.setInt(3, d.kills);
                    ps.setInt(4, d.deaths);
                    ps.setInt(5, d.killstreak);
                    ps.setInt(6, d.bestStreak);
                    ps.setLong(7, d.credits);
                    ps.setString(8, d.kit);
                    ps.setString(9, d.previousKit);
                    ps.setString(10, String.join(",", d.ownedPerks));
                    ps.setString(11, String.join(",", d.activePerks));
                    ps.setLong(12, d.firstLogin);
                    ps.setLong(13, d.lastLogin);
                    ps.setLong(14, d.playtime);
                    ps.setString(15, String.join(",", d.ownedKits));
                    ps.executeUpdate();
                }
                c.commit();
            } finally {
                c.setAutoCommit(true);
            }
        });
    }

    /** Changes the credits of someone who is offline. */
    public void setCreditsOffline(UUID uuid, long credits) {
        if (enabled) run("set credits", () -> {
            try (PreparedStatement ps = connection().prepareStatement("UPDATE " + prefix + "players SET credits=? WHERE uuid=?")) {
                ps.setLong(1, credits);
                ps.setString(2, uuid.toString());
                ps.executeUpdate();
            }
        });
    }

    // ------------------------------------------------------------------ bounties

    /** uuid -> {name, amount} */
    public Map<UUID, Object[]> loadBounties() {
        Map<UUID, Object[]> out = new LinkedHashMap<>();
        if (!enabled) return out;
        try {
            return thread.submit(() -> {
                try (Statement s = connection().createStatement();
                     ResultSet rs = s.executeQuery("SELECT uuid,name,amount FROM " + prefix + "bounties")) {
                    while (rs.next()) out.put(UUID.fromString(rs.getString(1)), new Object[]{rs.getString(2), rs.getLong(3)});
                }
                return out;
            }).get(15, TimeUnit.SECONDS);
        } catch (Exception e) {
            plugin.getLogger().log(Level.SEVERE, "Could not load bounties", e);
            return out;
        }
    }

    /** amount 0 removes the bounty. */
    public void saveBounty(UUID uuid, String name, long amount) {
        if (!enabled) return;
        run("save bounty", () -> {
            if (amount <= 0) {
                try (PreparedStatement ps = connection().prepareStatement("DELETE FROM " + prefix + "bounties WHERE uuid=?")) {
                    ps.setString(1, uuid.toString());
                    ps.executeUpdate();
                }
                return;
            }
            try (PreparedStatement ps = connection().prepareStatement("REPLACE INTO " + prefix + "bounties (uuid,name,amount) VALUES (?,?,?)")) {
                ps.setString(1, uuid.toString());
                ps.setString(2, name);
                ps.setLong(3, amount);
                ps.executeUpdate();
            }
        });
    }

    // ------------------------------------------------------------------ plumbing

    private interface Work {
        void run() throws Exception;
    }

    private void run(String what, Work work) {
        thread.execute(() -> {
            try {
                work.run();
            } catch (Exception first) {
                closeQuietly(); // dropped connection: one more try on a new one
                try {
                    work.run();
                } catch (Exception e) {
                    plugin.getLogger().log(Level.SEVERE, "Database error (" + what + ")", e);
                }
            }
        });
    }

    /** Finishes every queued save, then disconnects. */
    public void close() {
        thread.execute(this::closeQuietly);
        thread.shutdown();
        try {
            if (!thread.awaitTermination(20, TimeUnit.SECONDS)) plugin.getLogger().severe("Database did not finish saving in time.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        enabled = false;
    }
}
