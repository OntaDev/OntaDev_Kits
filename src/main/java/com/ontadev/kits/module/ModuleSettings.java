package com.ontadev.kits.module;

import com.ontadev.libs.ioc.annotation.stereotype.Service;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

@Service
public class ModuleSettings {

    private final Path file;
    private YamlConfiguration settings;

    public ModuleSettings(Plugin plugin) {
        this.file = plugin.getDataFolder().toPath().resolve("modules.yml");
        reload();
    }

    public void reload() {
        YamlConfiguration loaded = new YamlConfiguration();
        if (Files.exists(file)) {
            try {
                loaded.load(file.toFile());
            } catch (IOException | org.bukkit.configuration.InvalidConfigurationException failure) {
                throw new IllegalStateException("Не удалось прочитать modules.yml.", failure);
            }
        }
        settings = loaded;
    }

    public boolean enabled(KitModule module) {
        return settings.getBoolean(module.getKey() + ".enabled", false);
    }

    public String starterKit() {
        return settings.getString("starter.kit", "starter");
    }

    public void toggle(KitModule module) throws IOException {
        update(module.getKey() + ".enabled", !enabled(module));
    }

    public void setStarterKit(String kitId) throws IOException {
        update("starter.kit", kitId);
    }

    private void update(String path, Object value) throws IOException {
        YamlConfiguration next = new YamlConfiguration();
        settings.getValues(true).forEach((key, previous) -> {
            if (!(previous instanceof org.bukkit.configuration.ConfigurationSection)) {
                next.set(key, previous);
            }
        });
        next.set(path, value);

        Files.createDirectories(file.getParent());
        Path temporary = Files.createTempFile(file.getParent(), "modules-", ".tmp");
        try {
            next.save(temporary.toFile());
            Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            settings = next;
        } finally {
            Files.deleteIfExists(temporary);
        }
    }
}
