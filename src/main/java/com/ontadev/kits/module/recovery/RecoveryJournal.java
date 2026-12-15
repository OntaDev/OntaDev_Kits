package com.ontadev.kits.module.recovery;

import org.bukkit.inventory.ItemStack;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

final class RecoveryJournal {

    private static final long TTL = TimeUnit.MINUTES.toNanos(10);
    private static final int CAPACITY = 256;

    private final Map<UUID, Entry> entries = new LinkedHashMap<>();

    void record(UUID player, ItemStack[] before, ItemStack[] after, long now) {
        invalidate(player);
        entries.values().removeIf(entry -> expired(entry, now));

        if (Arrays.equals(before, after)) {
            return;
        }

        if (entries.size() >= CAPACITY) {
            entries.remove(entries.keySet().iterator().next());
        }
        entries.put(player, new Entry(copy(before), copy(after), now));
    }

    ItemStack[] take(UUID player, ItemStack[] current, long now) {
        Entry entry = entries.remove(player);
        if (entry == null || expired(entry, now) || !Arrays.equals(entry.after, current)) {
            return null;
        }

        return entry.before;
    }

    void invalidate(UUID player) {
        entries.remove(player);
    }

    void clear() {
        entries.clear();
    }

    static ItemStack[] copy(ItemStack[] contents) {
        ItemStack[] result = new ItemStack[contents.length];
        for (int slot = 0; slot < contents.length; slot++) {
            ItemStack item = contents[slot];
            result[slot] = item == null ? null : item.clone();
        }
        return result;
    }

    private static boolean expired(Entry entry, long now) {
        return now - entry.recordedAt >= TTL;
    }

    private static final class Entry {
        private final ItemStack[] before;
        private final ItemStack[] after;
        private final long recordedAt;

        private Entry(ItemStack[] before, ItemStack[] after, long recordedAt) {
            this.before = before;
            this.after = after;
            this.recordedAt = recordedAt;
        }
    }
}
