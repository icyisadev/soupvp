package com.icy.soup.lunar;

import org.bukkit.entity.Player;

/** Free of Apollo types, so Soup loads without Apollo-Bukkit. */
public interface LunarHook {

    LunarHook NONE = new LunarHook() {
        @Override
        public void start() {
        }

        @Override
        public void stop() {
        }

        @Override
        public boolean showsBorder(Player player) {
            return false;
        }
    };

    void start();

    void stop();

    /** True when this player sees the Apollo border, so no glass is needed. */
    boolean showsBorder(Player player);
}
