package com.icy.soup.profile;

import com.icy.soup.board.Nms;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.map.MapPalette;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/** 1.8 packets for client-side item frames and maps. The constructor fails on other versions. */
final class PanelNms {

    /** Far above anything the server hands out. */
    private static final AtomicInteger ENTITY_IDS = new AtomicInteger(1_800_000_000);
    private static final int MAP_BASE = 32000;

    private final Constructor<?> spawn;
    private final Constructor<?> metadata;
    private final Constructor<?> watcher;
    private final Method watch;
    private final Constructor<?> destroy;
    private final Constructor<?> map;
    private final Method nmsCopy;
    private final Class<?> spawnType;
    private final Map<Integer, Byte> palette = new ConcurrentHashMap<>();

    PanelNms() throws Exception {
        spawnType = Nms.type("PacketPlayOutSpawnEntity");
        spawn = spawnType.getConstructor();
        for (String f : new String[]{"a", "b", "c", "d", "e", "f", "g", "h", "i", "j", "k"}) {
            if (Nms.field(spawnType, f).getType() != int.class) throw new NoSuchFieldException("PacketPlayOutSpawnEntity." + f);
        }
        Class<?> watcherType = Nms.type("DataWatcher");
        watcher = watcherType.getConstructor(Nms.type("Entity"));
        watch = watcherType.getMethod("a", int.class, Object.class);
        metadata = Nms.type("PacketPlayOutEntityMetadata").getConstructor(int.class, watcherType, boolean.class);
        destroy = Nms.type("PacketPlayOutEntityDestroy").getConstructor(int[].class);
        map = Nms.type("PacketPlayOutMap").getConstructor(int.class, byte.class, Collection.class, byte[].class,
                int.class, int.class, int.class, int.class);
        nmsCopy = Nms.craft("inventory.CraftItemStack").getMethod("asNMSCopy", ItemStack.class);
    }

    static int nextId() {
        return ENTITY_IDS.incrementAndGet();
    }

    /** facing: 0 south, 1 west, 2 north, 3 east. */
    void spawnFrame(Player player, int id, int x, int y, int z, int facing, int tile) throws Exception {
        Object p = spawn.newInstance();
        int[] values = {id, x * 32, y * 32, z * 32, 0, 0, 0, 0, facing * 64, 71, facing};
        for (int i = 0; i < values.length; i++) Nms.field(spawnType, String.valueOf((char) ('a' + i))).setInt(p, values[i]);
        Nms.send(player, p);
        Object data = watcher.newInstance((Object) null);
        watch.invoke(data, 8, nmsCopy.invoke(null, new ItemStack(Material.MAP, 1, (short) (MAP_BASE + tile))));
        Nms.send(player, metadata.newInstance(id, data, true));
    }

    void destroy(Player player, int[] ids) throws Exception {
        Nms.send(player, destroy.newInstance((Object) ids));
    }

    void sendMap(Player player, int tile, byte[] colors) throws Exception {
        Nms.send(player, map.newInstance(MAP_BASE + tile, (byte) 0, new ArrayList<>(), colors, 0, 0, 128, 128));
    }

    /** Cuts the picture into one byte[] per map. */
    List<byte[]> tiles(int[] rgb) {
        List<byte[]> out = new ArrayList<>();
        for (int row = 0; row < PanelRenderer.ROWS; row++) {
            for (int col = 0; col < PanelRenderer.COLS; col++) {
                byte[] tile = new byte[128 * 128];
                for (int y = 0; y < 128; y++) {
                    int from = (row * 128 + y) * PanelRenderer.W + col * 128;
                    for (int x = 0; x < 128; x++) tile[y * 128 + x] = color(rgb[from + x]);
                }
                out.add(tile);
            }
        }
        return out;
    }

    @SuppressWarnings("deprecation")
    private byte color(int rgb) {
        Byte known = palette.get(rgb);
        if (known == null) {
            known = MapPalette.matchColor(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255);
            if (palette.size() < 50_000) palette.put(rgb, known);
        }
        return known;
    }
}
