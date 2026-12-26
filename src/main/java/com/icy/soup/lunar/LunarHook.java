package com.icy.soup.lunar;

import org.bukkit.entity.Player;

/** Lunar Client features: {@link ApolloHook} when Apollo-Bukkit is installed, otherwise {@link DirectHook}. */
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

        @Override
        public boolean showsCooldowns(Player player) {
            return false;
        }
    };

    void start();

    void stop();

    /** True when this player sees the Lunar border, so no glass is needed. */
    boolean showsBorder(Player player);

    /** True when this player sees ability cooldowns in Lunar's Cooldowns mod. */
    boolean showsCooldowns(Player player);
}
