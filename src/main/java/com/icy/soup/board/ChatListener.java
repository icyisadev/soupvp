package com.icy.soup.board;

import com.icy.soup.Soup;
import com.icy.soup.data.PlayerData;
import com.icy.soup.hook.FlareHook;
import com.icy.soup.util.CC;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;

/** Sets Soup's chat format after Flare (HIGH) has filtered the message and set its own. */
public final class ChatListener implements Listener {

    private final Soup plugin;

    public ChatListener(Soup plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onChat(AsyncPlayerChatEvent event) {
        if (!plugin.config().getBoolean("chat.enabled", true)) return;
        Player player = event.getPlayer();
        PlayerData data = plugin.data().getOnline(player.getUniqueId());
        if (data == null) return;
        String format = plugin.config().getString("chat.format", "%level% %player_name%&f: <chatcolor><message>")
                .replace("%level%", plugin.levels().display(plugin.levels().of(data)))
                .replace("%rank_prefix%", FlareHook.apply("{rank_prefix}", player))
                .replace("%player_name%", FlareHook.rankColor(player) + player.getName())
                .replace("<chatcolor>", FlareHook.apply("{chatcolor}", player));
        event.setFormat(CC.t(format).replace("%", "%%").replace("<message>", "%2$s"));
    }
}
