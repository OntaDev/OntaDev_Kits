package com.ontadev.kits.module;

import com.ontadev.kits.model.ClaimResult;
import com.ontadev.kits.model.Kit;
import com.ontadev.kits.service.KitService;
import com.ontadev.libs.ioc.annotation.AutoListener;
import com.ontadev.libs.ioc.annotation.stereotype.Service;
import com.ontadev.libs.message.Message;
import lombok.RequiredArgsConstructor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.Plugin;

@Service
@AutoListener
@RequiredArgsConstructor
public class StarterKitModule implements Listener {

    private final Plugin plugin;
    private final ModuleSettings modules;
    private final KitService kits;

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (!modules.enabled(KitModule.STARTER) || player.hasPlayedBefore()) {
            return;
        }

        Bukkit.getScheduler().runTask(plugin, () -> giveStarter(player));
    }

    private void giveStarter(Player player) {
        if (!player.isOnline() || !modules.enabled(KitModule.STARTER)) {
            return;
        }

        Kit kit = kits.get(modules.starterKit());
        if (kit == null) {
            return;
        }
        ClaimResult result = kits.claimStarter(player, kit);
        if (result == ClaimResult.SUCCESS) {
            new Message("<#34D399>Вы получили стартовый набор.").send(player);
        } else if (result != ClaimResult.ALREADY_CLAIMED) {
            new Message("<#F59E0B>Автовыдача стартового набора не прошла. Проверьте /kit.").send(player);
        }
    }
}
