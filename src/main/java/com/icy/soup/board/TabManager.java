package com.icy.soup.board;

import com.icy.soup.Soup;
import com.icy.soup.util.CC;
import com.icy.soup.util.ConfigFile;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** tab.yml header and footer. 1.7 clients have no header / footer, they just ignore it. */
public final class TabManager implements Listener {

    private final Soup plugin;
    private final ConfigFile file;
    private final Map<UUID, String> sent = new HashMap<>();
    private Constructor<?> packet;
    private Constructor<?> text;
    private Field header;
    private Field footer;

    public TabManager(Soup plugin) {
        this.plugin = plugin;
        this.file = new ConfigFile(plugin, "tab.yml");
        try {
            packet = Nms.type("PacketPlayOutPlayerListHeaderFooter").getConstructor();
            text = Nms.type("ChatComponentText").getConstructor(String.class);
            header = Nms.field(packet.getDeclaringClass(), "a");
            footer = Nms.field(packet.getDeclaringClass(), "b");
        } catch (Throwable t) {
            packet = null;
            plugin.getLogger().warning("Tab header/footer is off: it needs a 1.8 server.");
        }
    }

    public void load() {
        file.reload();
        sent.clear();
    }

    public void start() {
        if (packet != null) Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, 20L);
    }

    private void tick() {
        if (!file.get().getBoolean("enabled", true)) return;
        String h = String.join("\n", file.get().getStringList("header"));
        String f = String.join("\n", file.get().getStringList("footer"));
        for (Player player : Bukkit.getOnlinePlayers()) {
            try {
                String top = CC.t(Placeholders.apply(plugin, player, h));
                String bottom = CC.t(Placeholders.apply(plugin, player, f));
                String key = top + '\0' + bottom;
                if (key.equals(sent.get(player.getUniqueId()))) continue;
                Object p = packet.newInstance();
                header.set(p, text.newInstance(top));
                footer.set(p, text.newInstance(bottom));
                Nms.send(player, p);
                sent.put(player.getUniqueId(), key);
            } catch (Exception e) {
                plugin.getLogger().warning("Could not send the tab to " + player.getName() + ": " + e);
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        sent.remove(event.getPlayer().getUniqueId());
    }
}
