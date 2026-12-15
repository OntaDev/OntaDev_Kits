package com.ontadev.kits.module.recovery;

import com.ontadev.kits.model.Kit;
import com.ontadev.kits.module.KitModule;
import com.ontadev.kits.module.ModuleSettings;
import com.ontadev.libs.ioc.annotation.AutoListener;
import com.ontadev.libs.ioc.annotation.stereotype.Service;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.UUID;

@Service
@AutoListener
public class KitRecoveryModule implements Listener {

    private final ModuleSettings modules;
    private final RecoveryJournal journal = new RecoveryJournal();

    public KitRecoveryModule(ModuleSettings modules) {
        this.modules = modules;
    }

    public Snapshot before(Player player, Kit kit) {
        UUID playerId = player.getUniqueId();
        journal.invalidate(playerId);

        if (!modules.enabled(KitModule.RECOVERY) || kit.getPrice() != 0
                || !kit.getCommands().isEmpty() || !player.isOnline()) {
            return null;
        }
        return new Snapshot(playerId, RecoveryJournal.copy(player.getInventory().getContents()));
    }

    public void completed(Player player, Snapshot snapshot, boolean dropped) {
        if (snapshot == null || dropped || !snapshot.playerId.equals(player.getUniqueId())
                || !player.isOnline() || !modules.enabled(KitModule.RECOVERY)) {
            return;
        }

        journal.record(snapshot.playerId, snapshot.before, player.getInventory().getContents(), System.nanoTime());
    }

    public boolean undo(Player player) {
        if (!modules.enabled(KitModule.RECOVERY) || !player.isOnline()) {
            return false;
        }

        PlayerInventory inventory = player.getInventory();
        ItemStack[] previous = journal.take(player.getUniqueId(), inventory.getContents(), System.nanoTime());
        if (previous == null) {
            return false;
        }

        inventory.setContents(previous);
        return true;
    }

    public void invalidate(Player player) {
        journal.invalidate(player.getUniqueId());
    }

    public void clear() {
        journal.clear();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        journal.invalidate(event.getPlayer().getUniqueId());
    }

    public static final class Snapshot {
        private final UUID playerId;
        private final ItemStack[] before;

        private Snapshot(UUID playerId, ItemStack[] before) {
            this.playerId = playerId;
            this.before = before;
        }
    }
}
