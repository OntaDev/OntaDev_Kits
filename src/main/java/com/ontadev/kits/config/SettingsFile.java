package com.ontadev.kits.config;

import com.ontadev.libs.ioc.annotation.stereotype.Service;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

@Service
public class SettingsFile {

    private final Path directory;

    public SettingsFile(Plugin plugin) {
        this.directory = plugin.getDataFolder().toPath();
    }

    public void write(YamlConfigFile target, String key, Object value) throws IOException {
        write(directory.resolve(target.name().toLowerCase(java.util.Locale.ROOT) + ".yml"), key, value);
    }

    static void write(Path file, String key, Object value) throws IOException {
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.load(file.toFile());
        } catch (InvalidConfigurationException failure) {
            throw new IOException("Некорректный YAML: " + file.getFileName(), failure);
        }

        yaml.set(key, value);
        Path temporary = Files.createTempFile(file.getParent(), "kits-settings-", ".tmp");
        try {
            yaml.save(temporary.toFile());
            Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    public enum YamlConfigFile {
        CONFIG,
        MENU,
        MESSAGES
    }
}
