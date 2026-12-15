package com.ontadev.kits.module.importer;

import com.ontadev.kits.model.Kit;
import org.bukkit.Material;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LegacyKitImporterTest {

    @TempDir
    Path root;

    @Test
    void previewsEssentialsItemsAndPreservesTimestampWithoutImportingCommands() throws IOException {
        write("kits.yml", "kits:\n  Starter:\n    delay: -1\n    items: ['stone_sword 1', '/say ignored']\n");
        UUID player = UUID.randomUUID();
        write("userdata/" + player + ".yml", "timestamps:\n  kits:\n    starter: 1700000000000\n");

        LegacyKitImporter.ImportPlan plan = new LegacyKitImporter().preview(root, LegacyKitImporter.Source.ESSENTIALS_X);
        Kit kit = plan.kits().get("starter");

        assertEquals(Material.STONE_SWORD, kit.getItems().get(0).getType());
        assertTrue(kit.isOneTime());
        assertTrue(kit.getCommands().isEmpty());
        assertFalse(kit.isEnabled());
        assertEquals("essentials.kits.starter", kit.getPermission());
        assertEquals(player, plan.claims().get(0).player());
        assertEquals(1_700_000_000_000L, plan.claims().get(0).claimedAt());
        assertEquals(1, plan.warnings().size());
    }

    @Test
    void reconstructsPlayerKitsCooldownFromExpiry() throws IOException {
        write("kits/daily.yml", "cooldown: 3600\npermission_required: true\nitems:\n  '1':\n    id: BREAD\n    amount: 5\n");
        UUID player = UUID.randomUUID();
        write("players/" + player + ".yml", "kits:\n  daily:\n    cooldown: 1700003600000\n");

        LegacyKitImporter.ImportPlan plan = new LegacyKitImporter().preview(root, LegacyKitImporter.Source.PLAYER_KITS_2);
        Kit kit = plan.kits().get("daily");

        assertEquals(3600, kit.getCooldown());
        assertEquals(5, kit.getItems().get(0).getAmount());
        assertEquals("playerkits.kit.daily", kit.getPermission());
        assertTrue(kit.isEnabled());
        assertEquals("daily", plan.claims().get(0).kitId());
        assertEquals(1_700_000_000_000L, plan.claims().get(0).claimedAt());
    }

    @Test
    void stopsOnMissingSource() {
        assertThrows(IOException.class, () -> new LegacyKitImporter().preview(
                root.resolve("missing"), LegacyKitImporter.Source.PLAYER_KITS_2));
    }

    private void write(String name, String contents) throws IOException {
        Path file = root.resolve(name);
        Files.createDirectories(file.getParent());
        Files.writeString(file, contents);
    }
}
