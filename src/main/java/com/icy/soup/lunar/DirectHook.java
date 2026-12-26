package com.icy.soup.lunar;

import com.icy.soup.Soup;
import com.icy.soup.util.ItemNames;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRegisterChannelEvent;
import org.bukkit.plugin.messaging.Messenger;

import java.awt.Color;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Talks to Lunar Client without Apollo-Bukkit, over Apollo's own JSON channel (the "lightweight" way in Lunar's
 * docs). Flare's lunarClientAPI module uses the same channel; each only switches on the modules it needs, and
 * nametags are left to Flare.
 */
public final class DirectHook extends LunarBase {

    private static final String DETECT = "lunar:apollo";
    private static final String CHANNEL = "apollo:json";

    private final Set<UUID> lunar = new HashSet<>();

    public DirectHook(Soup plugin) {
        super(plugin);
    }

    @Override
    public void start() {
        Messenger messenger = Bukkit.getMessenger();
        messenger.registerIncomingPluginChannel(plugin, DETECT, (channel, player, data) -> { });
        messenger.registerIncomingPluginChannel(plugin, CHANNEL, (channel, player, data) -> { });
        messenger.registerOutgoingPluginChannel(plugin, CHANNEL);
        super.start();
        for (Player player : Bukkit.getOnlinePlayers()) { // after a /reload
            if (!player.getListeningPluginChannels().contains(CHANNEL)) continue;
            add(player);
            send(player, "border.v1.ResetBordersMessage", "");
            send(player, "cooldown.v1.ResetCooldownsMessage", "");
        }
    }

    /** A tick later: the client registers all of its channels at once, but this event comes for one at a time. */
    @EventHandler
    public void onRegister(PlayerRegisterChannelEvent event) {
        if (!event.getChannel().equalsIgnoreCase(DETECT) && !event.getChannel().equalsIgnoreCase(CHANNEL)) return;
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline() && player.getListeningPluginChannels().contains(CHANNEL)) add(player);
        });
    }

    private void add(Player player) {
        if (!lunar.add(player.getUniqueId())) return;
        send(player, "configurable.v1.OverrideConfigurableSettingsMessage", ",\"configurable_settings\":["
                + "{\"apollo_module\":\"border\",\"enable\":true},{\"apollo_module\":\"cooldown\",\"enable\":true}]");
        sendWorld(player);
    }

    /** Borders belong to a world, and the client only knows its name from this. */
    private void sendWorld(Player player) {
        send(player, "player.v1.UpdatePlayerWorldMessage", ",\"world\":" + quote(player.getWorld().getName()));
    }

    @EventHandler
    public void onWorld(PlayerChangedWorldEvent event) {
        if (isLunar(event.getPlayer())) sendWorld(event.getPlayer());
    }

    @Override
    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        super.onQuit(event);
        lunar.remove(event.getPlayer().getUniqueId());
    }

    @Override
    protected Collection<Player> viewers() {
        List<Player> out = new ArrayList<>(lunar.size());
        for (UUID uuid : lunar) {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null) out.add(player);
        }
        return out;
    }

    @Override
    protected boolean isLunar(Player player) {
        return lunar.contains(player.getUniqueId());
    }

    @Override
    protected void showBorder(Player player, String id, String world, Color color, int minX, int minZ, int maxX, int maxZ) {
        send(player, "border.v1.DisplayBorderMessage", ",\"id\":" + quote(id) + ",\"world\":" + quote(world)
                + ",\"cancel_entry\":true,\"cancel_exit\":false,\"can_shrink_or_expand\":false,\"color\":{\"color\":" + color.getRGB()
                + "},\"bounds\":{\"min_x\":" + minX + ",\"min_z\":" + minZ + ",\"max_x\":" + maxX + ",\"max_z\":" + maxZ
                + "},\"duration_ticks\":0");
    }

    @Override
    protected void hideBorder(Player player, String id) {
        send(player, "border.v1.RemoveBorderMessage", ",\"id\":" + quote(id));
    }

    /** 1.7 / 1.8 clients read the data value (dye colour) from custom_model_data. */
    @Override
    protected void showCooldown(Player player, Timer t) {
        send(player, "cooldown.v1.DisplayCooldownMessage", ",\"name\":" + quote(t.id)
                + String.format(Locale.US, ",\"duration\":\"%d.%03ds\"", t.left / 1000, t.left % 1000)
                + ",\"icon\":{\"item_stack\":{\"item_name\":" + quote(ItemNames.registryName(t.icon.getType()))
                + ",\"custom_model_data\":" + Math.max(0, t.icon.getDurability()) + "}}");
    }

    @Override
    protected void hideCooldown(Player player, String id) {
        send(player, "cooldown.v1.RemoveCooldownMessage", ",\"name\":" + quote(id));
    }

    private void send(Player player, String type, String fields) {
        if (!plugin.isEnabled()) return; // Bukkit refuses messages while shutting down
        String json = "{\"@type\":\"type.googleapis.com/lunarclient.apollo." + type + "\"" + fields + "}";
        player.sendPluginMessage(plugin, CHANNEL, json.getBytes(StandardCharsets.UTF_8));
    }

    private static String quote(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            if (c == '"' || c == '\\') sb.append('\\').append(c);
            else if (c < ' ') sb.append(String.format("\\u%04x", (int) c));
            else sb.append(c);
        }
        return sb.append('"').toString();
    }
}
