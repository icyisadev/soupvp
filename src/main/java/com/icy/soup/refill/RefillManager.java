package com.icy.soup.refill;

import com.icy.soup.Soup;
import com.icy.soup.hook.BoltHook;
import com.icy.soup.util.CC;
import com.icy.soup.util.Items;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Sign;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** [Refill] signs. */
public final class RefillManager implements Listener {

    private static final class Holder implements InventoryHolder {
        Inventory inventory;

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private final Soup plugin;
    /** Not cleared on quit, so rejoining doesn't skip the wait. */
    private final Map<UUID, Long> cooldowns = new HashMap<>();

    public RefillManager(Soup plugin) {
        this.plugin = plugin;
    }

    /** Milliseconds until they can refill again. */
    public long left(Player player) {
        return Math.max(0, cooldowns.getOrDefault(player.getUniqueId(), 0L) - System.currentTimeMillis());
    }

    private boolean isTag(String line) {
        return line != null && CC.strip(line).trim().equalsIgnoreCase(plugin.config().getString("refill.sign.create", "[Refill]"));
    }

    private String[] design() {
        List<String> lines = plugin.config().getStringList("refill.sign.lines");
        String[] out = new String[4];
        for (int i = 0; i < 4; i++) out[i] = i < lines.size() ? CC.t(lines.get(i)) : "";
        return out;
    }

    /** Finished sign: every line reads the same, and it is coloured (players can't type colours on signs). */
    private boolean isRefill(Sign sign) {
        String[] design = design();
        boolean coloured = false;
        for (int i = 0; i < 4; i++) {
            String line = sign.getLine(i) == null ? "" : sign.getLine(i);
            // 1.7 servers cut sign lines to 15 characters
            String want = CC.strip(design[i]).trim();
            String have = CC.strip(line).trim();
            if (!want.equals(have) && !(have.length() >= 8 && want.startsWith(have))) return false;
            coloured |= line.indexOf('\u00a7') >= 0;
        }
        return coloured;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSign(SignChangeEvent event) {
        for (int i = 0; i < 4; i++) {
            if (!isTag(event.getLine(i))) continue;
            if (!event.getPlayer().hasPermission("soup.refill.create")) {
                event.setLine(i, "");
                plugin.send(event.getPlayer(), "No-Permission");
                continue;
            }
            String[] design = design();
            for (int l = 0; l < 4; l++) event.setLine(l, design[l]);
            return;
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onClick(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Material type = event.getClickedBlock().getType();
        if (type != Material.SIGN_POST && type != Material.WALL_SIGN) return; // before getState(), which copies the block
        Sign sign = (Sign) event.getClickedBlock().getState();
        boolean refill = isRefill(sign);
        if (!refill) {
            // signs that were already on the map as [Refill]
            for (int i = 0; i < 4 && !refill; i++) refill = isTag(sign.getLine(i));
            if (!refill) return;
            String[] design = design();
            for (int i = 0; i < 4; i++) sign.setLine(i, design[i]);
            sign.update();
        }
        event.setCancelled(true);
        Player player = event.getPlayer();
        if (BoltHook.isFrozen(player)) return;
        long left = left(player);
        if (left > 0) {
            plugin.send(player, "Refill", "<cooldown>", CC.words(left));
            return;
        }
        int rows = Math.max(1, Math.min(6, plugin.config().getInt("refill.rows", 4)));
        Holder holder = new Holder();
        holder.inventory = Bukkit.createInventory(holder, rows * 9, CC.t(plugin.config().getString("refill.title", "&aSoup Refill")));
        for (int i = 0; i < rows * 9; i++) holder.inventory.setItem(i, new ItemStack(Material.MUSHROOM_SOUP));
        player.openInventory(holder.inventory);
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder() instanceof Holder)) return;
        long now = System.currentTimeMillis();
        cooldowns.values().removeIf(until -> until < now);
        cooldowns.put(event.getPlayer().getUniqueId(), now + plugin.config().getLong("refill.cooldown-seconds", 45) * 1000);
    }

    /** Only soup may go into the menu, so nobody loses a sword in there. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onInventory(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof Holder)) return;
        boolean top = event.getRawSlot() >= 0 && event.getRawSlot() < event.getInventory().getSize();
        if (top) {
            ItemStack hotbar = event.getHotbarButton() < 0 ? null : event.getWhoClicked().getInventory().getItem(event.getHotbarButton());
            if (notSoup(event.getCursor()) || notSoup(hotbar)) event.setCancelled(true);
        } else if (event.isShiftClick() && notSoup(event.getCurrentItem())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onDrag(InventoryDragEvent event) {
        if (!(event.getInventory().getHolder() instanceof Holder) || !notSoup(event.getOldCursor())) return;
        for (int raw : event.getRawSlots()) if (raw < event.getInventory().getSize()) event.setCancelled(true);
    }

    private static boolean notSoup(ItemStack item) {
        return !Items.isEmpty(item) && item.getType() != Material.MUSHROOM_SOUP;
    }
}
