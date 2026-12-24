package com.icy.soup.util;

import org.bukkit.configuration.Configuration;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Remembers what every path leads to: Bukkit splits the path and walks the sections again on each read, and
 * some settings are read many times a tick. Changes must be made on the file itself, not on one of its sections.
 */
final class CachedYaml extends YamlConfiguration {

    private static final Object MISSING = new Object();

    private final Map<String, Object> values = new ConcurrentHashMap<>();

    @Override
    public Object get(String path, Object def) {
        Object value = values.get(path);
        if (value == null) {
            value = super.get(path, MISSING);
            values.put(path, value);
        }
        return value == MISSING ? def : value;
    }

    @Override
    public void set(String path, Object value) {
        super.set(path, value);
        forget();
    }

    @Override
    public ConfigurationSection createSection(String path) {
        ConfigurationSection section = super.createSection(path);
        forget();
        return section;
    }

    @Override
    public void setDefaults(Configuration defaults) {
        super.setDefaults(defaults);
        forget();
    }

    private void forget() {
        if (values != null) values.clear(); // null while the parent's constructor runs
    }
}
