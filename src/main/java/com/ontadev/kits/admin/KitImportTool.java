package com.ontadev.kits.admin;

import com.ontadev.kits.model.Kit;
import com.ontadev.kits.module.importer.LegacyKitImporter;
import com.ontadev.kits.module.importer.LegacyKitImporter.ClaimSnapshot;
import com.ontadev.kits.module.importer.LegacyKitImporter.ImportPlan;
import com.ontadev.kits.module.importer.LegacyKitImporter.Source;
import com.ontadev.kits.service.KitService;
import com.ontadev.kits.service.PlayerDataService;
import com.ontadev.libs.ioc.annotation.AutoListener;
import com.ontadev.libs.ioc.annotation.stereotype.Service;
import com.ontadev.libs.message.Message;
import lombok.RequiredArgsConstructor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@AutoListener
@RequiredArgsConstructor
public class KitImportTool implements Listener {

    private static final long PREVIEW_TTL_MS = 60_000;

    private final Plugin plugin;
    private final KitService kits;
    private final PlayerDataService players;
    private final LegacyKitImporter importer = new LegacyKitImporter();
    private final Map<UUID, Preview> previews = new HashMap<>();

    public void preview(Player admin, Source source) throws IOException {
        if (!allowed(admin)) {
            return;
        }
        Path plugins = plugin.getDataFolder().toPath().getParent();
        Path directory = plugins.resolve(source == Source.ESSENTIALS_X ? "Essentials" : "PlayerKits2");
        ImportPlan plan = importer.preview(directory, source);
        previews.put(admin.getUniqueId(), new Preview(plan, System.currentTimeMillis() + PREVIEW_TTL_MS));

        long newKits = plan.kits().keySet().stream().filter(id -> !kits.exists(id)).count();
        send(admin, "Новых наборов: " + newKits + ". Всего строк истории в источнике: " + plan.claims().size() + ".");
        plan.warnings().stream().limit(8).forEach(warning -> send(admin, clean(warning)));
        if (plan.warnings().size() > 8) {
            send(admin, "Ещё предупреждений: " + (plan.warnings().size() - 8) + ".");
        }
        send(admin, "Подтвердите импорт в меню в течение минуты. Совпадающие ID не перезаписываются.");
    }

    public boolean hasPreview(Player admin) {
        Preview preview = previews.get(admin.getUniqueId());
        return preview != null && preview.expiresAt >= System.currentTimeMillis();
    }

    public void apply(Player admin) throws IOException {
        if (!allowed(admin)) {
            return;
        }
        Preview preview = previews.remove(admin.getUniqueId());
        if (preview == null || preview.expiresAt < System.currentTimeMillis()) {
            send(admin, "Сначала обновите предпросмотр.");
            return;
        }

        Map<String, List<ClaimSnapshot>> history = preview.plan.claims().stream()
                .collect(Collectors.groupingBy(ClaimSnapshot::kitId));
        int imported = 0;
        int importedClaims = 0;
        int disabled = 0;

        for (Kit kit : preview.plan.kits().values()) {
            boolean desiredState = kit.isEnabled();
            kit.setEnabled(false);
            if (!kits.installNew(kit)) {
                continue;
            }

            try {
                for (ClaimSnapshot claim : history.getOrDefault(kit.getId(), List.of())) {
                    players.importClaim(claim.player(), claim.kitId(), claim.claimedAt());
                    importedClaims++;
                }
                kits.setImportedEnabled(kit, desiredState);
            } catch (IOException | RuntimeException failure) {
                plugin.getLogger().warning("Импорт набора " + kit.getId() + " остановлен: " + failure.getMessage());
                kit.setEnabled(false);
                disabled++;
            }

            imported++;
        }

        send(admin, "Импортировано наборов: " + imported + "; обработано строк истории: " + importedClaims
                + ". Оставлено выключенными из-за ошибки записи: " + disabled + ".");
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        previews.remove(event.getPlayer().getUniqueId());
    }

    private boolean allowed(Player admin) {
        return admin.hasPermission("kits.admin");
    }

    private static void send(Player admin, String text) {
        new Message("<#E2E8F0>" + text).send(admin);
    }

    private static String clean(String value) {
        return value.replace('<', '‹').replace('>', '›').replace('\n', ' ').replace('\r', ' ');
    }

    private static final class Preview {
        private final ImportPlan plan;
        private final long expiresAt;

        private Preview(ImportPlan plan, long expiresAt) {
            this.plan = plan;
            this.expiresAt = expiresAt;
        }
    }
}
