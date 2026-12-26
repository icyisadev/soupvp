package com.icy.soup.lunar;

import com.icy.soup.Soup;
import com.icy.soup.hook.BoltHook;
import com.icy.soup.hook.FlareHook;
import com.icy.soup.util.CC;
import com.icy.soup.util.ItemNames;
import com.lunarclient.apollo.Apollo;
import com.lunarclient.apollo.common.cuboid.Cuboid2D;
import com.lunarclient.apollo.common.icon.ItemStackIcon;
import com.lunarclient.apollo.module.border.Border;
import com.lunarclient.apollo.module.border.BorderModule;
import com.lunarclient.apollo.module.cooldown.Cooldown;
import com.lunarclient.apollo.module.cooldown.CooldownModule;
import com.lunarclient.apollo.module.nametag.Nametag;
import com.lunarclient.apollo.module.nametag.NametagModule;
import com.lunarclient.apollo.player.ApolloPlayer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.awt.Color;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/** Through the Apollo-Bukkit plugin, with rank-coloured nametags on top. Based on Mage's ApolloBridge. */
public final class ApolloHook extends LunarBase {

    private final BorderModule borders = Apollo.getModuleManager().getModule(BorderModule.class);
    private final NametagModule nametags = Apollo.getModuleManager().getModule(NametagModule.class);
    private final CooldownModule cooldowns = Apollo.getModuleManager().getModule(CooldownModule.class);

    public ApolloHook(Soup plugin) {
        super(plugin);
    }

    @Override
    public void start() {
        super.start();
        // Flare sends its own Lunar nametags; sending ours again keeps them on top
        Bukkit.getScheduler().runTaskTimer(plugin, this::tickNametags, 40L, 40L);
    }

    @Override
    public void stop() {
        super.stop();
        if (!plugin.config().getBoolean("lunar.nametags.enabled", true)) return;
        for (ApolloPlayer apollo : Apollo.getPlayerManager().getPlayers()) nametags.resetNametags(apollo);
    }

    private static void with(Player player, Consumer<ApolloPlayer> then) {
        Apollo.getPlayerManager().getPlayer(player.getUniqueId()).ifPresent(then);
    }

    @Override
    protected Collection<Player> viewers() {
        List<Player> out = new ArrayList<>();
        for (ApolloPlayer apollo : Apollo.getPlayerManager().getPlayers()) {
            Player player = Bukkit.getPlayer(apollo.getUniqueId());
            if (player != null) out.add(player);
        }
        return out;
    }

    @Override
    protected boolean isLunar(Player player) {
        return Apollo.getPlayerManager().getPlayer(player.getUniqueId()).isPresent();
    }

    @Override
    protected void showBorder(Player player, String id, String world, Color color, int minX, int minZ, int maxX, int maxZ) {
        Border border = Border.builder().id(id).world(world).cancelEntry(true).cancelExit(false).canShrinkOrExpand(false).color(color)
                .bounds(Cuboid2D.builder().minX(minX).minZ(minZ).maxX(maxX).maxZ(maxZ).build())
                .durationTicks(0).build();
        with(player, apollo -> borders.displayBorder(apollo, border));
    }

    @Override
    protected void hideBorder(Player player, String id) {
        with(player, apollo -> borders.removeBorder(apollo, id));
    }

    /** Lunar wants the client's item name ("dye"), and 1.7 / 1.8 clients read the data value (dye colour) from customModelData. */
    @Override
    @SuppressWarnings("deprecation")
    protected void showCooldown(Player player, Timer t) {
        ItemStackIcon icon = ItemStackIcon.builder().itemName(ItemNames.registryName(t.icon.getType())).itemId(t.icon.getType().getId())
                .customModelData(Math.max(0, t.icon.getDurability())).build();
        with(player, apollo -> cooldowns.displayCooldown(apollo,
                Cooldown.builder().name(t.id).duration(Duration.ofMillis(t.left)).icon(icon).build()));
    }

    @Override
    protected void hideCooldown(Player player, String id) {
        with(player, apollo -> cooldowns.removeCooldown(apollo, id));
    }

    // ------------------------------------------------------------------ nametags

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
}
