package com.icy.soup.profile;

import com.icy.soup.board.Nms;
import io.netty.channel.Channel;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import org.bukkit.entity.Player;

import java.lang.reflect.Field;
import java.util.HashSet;
import java.util.Set;

/**
 * Right-clicks on the panel's fake item frames. The server doesn't know those entities, so the
 * click is read from the connection. Only attached while a panel is open.
 */
final class ClickReader {

    private static final String NAME = "soup_panel";

    private final Field target;
    private final Class<?> useEntity;
    private final Field networkManager;
    private final Field channel;

    ClickReader() throws Exception {
        useEntity = Nms.type("PacketPlayInUseEntity");
        target = Nms.field(useEntity, "a");
        networkManager = Nms.type("PlayerConnection").getField("networkManager");
        channel = Nms.type("NetworkManager").getField("channel");
    }

    private Channel channel(Player player) throws Exception {
        Object connection = Nms.connection(player);
        return connection == null ? null : (Channel) channel.get(networkManager.get(connection));
    }

    /** Only clicks from this player on their own frames count. */
    void attach(Player player, int[] frames, Runnable onClick) throws Exception {
        Channel c = channel(player);
        if (c == null) return;
        Set<Integer> ids = new HashSet<>();
        for (int id : frames) ids.add(id);
        c.eventLoop().execute(() -> {
            if (c.pipeline().get(NAME) != null) c.pipeline().remove(NAME);
            if (c.pipeline().get("packet_handler") != null) {
                c.pipeline().addBefore("packet_handler", NAME, new Handler(ids, onClick));
            }
        });
    }

    void detach(Player player) {
        try {
            Channel c = channel(player);
            if (c == null) return;
            c.eventLoop().execute(() -> {
                if (c.pipeline().get(NAME) != null) c.pipeline().remove(NAME);
            });
        } catch (Exception ignored) {
            // already disconnected
        }
    }

    private final class Handler extends ChannelDuplexHandler {
        private final Set<Integer> ids;
        private final Runnable onClick;

        Handler(Set<Integer> ids, Runnable onClick) {
            this.ids = ids;
            this.onClick = onClick;
        }

        @Override
        public void channelRead(ChannelHandlerContext ctx, Object msg) throws Exception {
            if (useEntity.isInstance(msg) && ids.contains(target.getInt(msg))) {
                onClick.run();
                return;
            }
            super.channelRead(ctx, msg);
        }
    }
}
