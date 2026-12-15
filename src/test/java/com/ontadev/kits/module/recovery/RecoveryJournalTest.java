package com.ontadev.kits.module.recovery;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class RecoveryJournalTest {

    private final RecoveryJournal journal = new RecoveryJournal();
    private final UUID player = UUID.randomUUID();
    private final ItemStack[] before = {null};
    private final ItemStack[] after = {new TestStack()};

    @Test
    void exactMatchPermitsOnlyOneUndo() {
        journal.record(player, before, after, 0);
        assertNotNull(journal.take(player, after, 1));
        assertNull(journal.take(player, after, 2));
    }

    @Test
    void inventoryChangedOrExpiryPermanentlyRejectsUndo() {
        journal.record(player, before, after, 0);
        after[0].setAmount(1);
        assertNull(journal.take(player, after, 1));
        after[0].setAmount(2);
        assertNull(journal.take(player, after, 2));

        journal.record(player, before, after, 0);
        assertNull(journal.take(player, after, TimeUnit.MINUTES.toNanos(10)));
    }
    private static final class TestStack extends ItemStack {
        private TestStack() {
            super(Material.STONE, 2);
        }

        @Override
        public boolean isSimilar(ItemStack other) {
            return other != null && getType() == other.getType();
        }
    }
}
