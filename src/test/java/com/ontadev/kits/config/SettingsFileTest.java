package com.ontadev.kits.config;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SettingsFileTest {

    @TempDir
    Path directory;

    @Test
    void savesOnlyTheSelectedValue() throws Exception {
        Path file = directory.resolve("config.yml");
        Files.writeString(file, "wipe:\n  actionbar: true\n  default-seconds: 10\ncustom:\n  label: keep\n");

        SettingsFile.write(file, "wipe.default-seconds", 90L);

        YamlConfiguration reloaded = new YamlConfiguration();
        reloaded.load(file.toFile());
        assertEquals(90, reloaded.getLong("wipe.default-seconds"));
        assertTrue(reloaded.getBoolean("wipe.actionbar"));
        assertEquals("keep", reloaded.getString("custom.label"));
    }

    @Test
    void leavesBrokenOrMissingFilesUntouched() throws Exception {
        Path broken = directory.resolve("config.yml");
        Path missing = directory.resolve("menu.yml");
        String raw = "invalid: [a\n";
        Files.writeString(broken, raw);

        assertThrows(IOException.class, () -> SettingsFile.write(broken, "wipe.actionbar", false));
        assertThrows(IOException.class, () -> SettingsFile.write(missing, "main.title", "Наборы"));
        assertEquals(raw, Files.readString(broken));
        try (var files = Files.list(directory)) {
            assertEquals(1, files.count());
        }
    }
}
