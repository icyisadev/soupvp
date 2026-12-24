package com.icy.soup.lunar;

import com.icy.soup.Soup;
import com.icy.soup.claim.Claim;
import com.icy.soup.hook.BoltHook;
import com.icy.soup.hook.FlareHook;
import com.icy.soup.util.CC;
import com.lunarclient.apollo.Apollo;
import com.lunarclient.apollo.common.cuboid.Cuboid2D;
import com.lunarclient.apollo.module.border.Border;
import com.lunarclient.apollo.module.border.BorderModule;
import com.lunarclient.apollo.module.nametag.Nametag;
import com.lunarclient.apollo.module.nametag.NametagModule;
import com.lunarclient.apollo.player.ApolloPlayer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

import java.awt.Color;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Lunar Client: spawn border and rank-coloured nametags. Based on Mage's ApolloBridge. */
public final class ApolloHook implements LunarHook, Listener {

    private final Soup plugin;
    private final BorderModule borders = Apollo.getModuleManager().getModule(BorderModule.class);
    private final NametagModule nametags = Apollo.getModuleManager().getModule(NametagModule.class);
    private final Map<UUID, Set<String>> shown = new HashMap<>();

    public ApolloHook(Soup plugin) {
        this.plugin = plugin;
    }

    @Override
    public void start() {
        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getScheduler().runTaskTimer(plugin, this::tickBorders, 5L, 5L);
        // Flare sends its own Lunar nametags; sending ours again keeps them on top
        Bukkit.getScheduler().runTaskTimer(plugin, this::tickNametags, 40L, 40L);
    }

    @Override
    public void stop() {
        for (ApolloPlayer apollo : Apollo.getPlayerManager().getPlayers()) {
            Set<String> ids = shown.get(apollo.getUniqueId());
            if (ids != null) for (String id : ids) borders.removeBorder(apollo, id);
            if (plugin.config().getBoolean("lunar.nametags.enabled", true)) nametags.resetNametags(apollo);
        }
        shown.clear();
    }

    private boolean bordersOn() {
        return plugin.config().getBoolean("lunar.border.enabled", true);
    }

    @Override
    public boolean showsBorder(Player player) {
        return bordersOn() && Apollo.getPlayerManager().getPlayer(player.getUniqueId()).isPresent();
    }

    private void tickBorders() {
        for (ApolloPlayer apollo : Apollo.getPlayerManager().getPlayers()) {
            Player player = Bukkit.getPlayer(apollo.getUniqueId());
            if (player == null) continue;
            Map<String, Claim> wanted = new HashMap<>();
            if (bordersOn() && plugin.border().isBlocked(player)) {
                for (Claim c : plugin.claims().spawns()) if (c.world.equals(player.getWorld().getName())) wanted.put(c.id(), c);
            }
            Set<String> current = shown.computeIfAbsent(player.getUniqueId(), k -> new HashSet<>());
            for (String id : new ArrayList<>(current)) {
                if (wanted.containsKey(id)) continue;
                borders.removeBorder(apollo, id);
                current.remove(id);
            }
            for (Map.Entry<String, Claim> e : wanted.entrySet()) {
                if (current.add(e.getKey())) borders.displayBorder(apollo, border(e.getKey(), e.getValue()));
            }
        }
    }

    private Border border(String id, Claim c) {
        int min = plugin.config().getInt("lunar.border.min-offset", 0);
        int max = plugin.config().getInt("lunar.border.max-offset", 0);
        Color color;
        try {
            color = Color.decode(plugin.config().getString("lunar.border.color", "#FF5555").trim());
        } catch (NumberFormatException e) {
            color = new Color(0xFF5555);
        }
        return Border.builder().id(id).world(c.world).cancelEntry(true).cancelExit(false).canShrinkOrExpand(false).color(color)
                .bounds(Cuboid2D.builder().minX(c.minX + min).minZ(c.minZ + min).maxX(c.maxX + max).maxZ(c.maxZ + max).build())
                .durationTicks(0).build();
    }

    private void tickNametags() {
        if (!plugin.config().getBoolean("lunar.nametags.enabled", true)) return;
        List<String> format = plugin.config().getStringList("lunar.nametags.lines");
        Map<UUID, Nametag> tags = new HashMap<>();
        for (Player target : Bukkit.getOnlinePlayers()) {
            if (BoltHook.isStaffMode(target)) continue; // Bolt draws [Mod-Mode] itself
            List<Component> lines = new ArrayList<>();
            for (String line : format) {
                lines.add(LegacyComponentSerializer.legacySection().deserialize(CC.t(line
                        .replace("%rank_color%", FlareHook.rankColor(target))
                        .replace("%health%", String.valueOf((int) Math.ceil(target.getHealth())))
                        .replace("%player_name%", target.getName()))));
            }
            tags.put(target.getUniqueId(), Nametag.builder().lines(lines).build());
        }
        for (ApolloPlayer apollo : Apollo.getPlayerManager().getPlayers()) {
            Player viewer = Bukkit.getPlayer(apollo.getUniqueId());
            if (viewer == null) continue;
            for (Map.Entry<UUID, Nametag> e : tags.entrySet()) {
                Player target = Bukkit.getPlayer(e.getKey());
                if (target != null && viewer.canSee(target)) nametags.overrideNametag(apollo, e.getKey(), e.getValue());
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        shown.remove(event.getPlayer().getUniqueId());
    }
}
