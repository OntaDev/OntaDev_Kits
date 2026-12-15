package com.ontadev.kits.menu;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class KitSettingsMenuTest {

    @Test
    void parsesDurationsWithSpacesAndRejectsOverflow() {
        assertEquals(5400, KitSettingsMenu.duration("1 ч 30м"));
        assertEquals(0, KitSettingsMenu.duration("0"));
        assertThrows(IllegalArgumentException.class, () -> KitSettingsMenu.duration("366d"));
        assertThrows(IllegalArgumentException.class, () -> KitSettingsMenu.duration("9223372036854775807d"));
        assertThrows(IllegalArgumentException.class, () -> KitSettingsMenu.duration("1h + 30m"));
    }

    @Test
    void normalizesWipeAnnouncements() {
        assertEquals(List.of(600, 60, 10), KitSettingsMenu.intervals("10с, 10м, 60, 1m"));
        assertEquals(List.of(), KitSettingsMenu.intervals("-"));
        assertThrows(IllegalArgumentException.class, () -> KitSettingsMenu.intervals("10,"));
        assertThrows(IllegalArgumentException.class, () -> KitSettingsMenu.intervals("0, 10"));
    }
}
