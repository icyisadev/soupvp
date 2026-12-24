package com.icy.soup.data;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

/** Everything Soup saves about a player. Only touched on the main thread once loaded. */
public final class PlayerData {

    public final UUID uuid;
    public String name;
    public int kills;
    public int deaths;
    public int killstreak;
    public int bestStreak;
    public long credits;
    /** Selected kit and the one selected before it (ids from kits.yml, "" = none). */
    public String kit = "";
    public String previousKit = "";
    public final Set<String> ownedKits = new LinkedHashSet<>();
    public final Set<String> ownedPerks = new LinkedHashSet<>();
    public final Set<String> activePerks = new LinkedHashSet<>();
    public long firstLogin;
    public long lastLogin;
    public long playtime;

    /** Not saved: login before this one, and when this session began. */
    public transient long previousLogin;
    public transient long sessionStart = System.currentTimeMillis();

    public PlayerData(UUID uuid, String name) {
        this.uuid = uuid;
        this.name = name;
    }

    public long totalPlaytime() {
        return playtime + (System.currentTimeMillis() - sessionStart);
    }

    /** A copy the database thread can read safely. */
    public PlayerData copy() {
        PlayerData c = new PlayerData(uuid, name);
        c.kills = kills;
        c.deaths = deaths;
        c.killstreak = killstreak;
        c.bestStreak = bestStreak;
        c.credits = credits;
        c.kit = kit;
        c.previousKit = previousKit;
        c.ownedKits.addAll(ownedKits);
        c.ownedPerks.addAll(ownedPerks);
        c.activePerks.addAll(activePerks);
        c.firstLogin = firstLogin;
        c.lastLogin = lastLogin;
        c.playtime = totalPlaytime();
        return c;
    }
}
