package com.ontadev.kits.menu;

import com.ontadev.kits.admin.KitImportTool;
import com.ontadev.kits.admin.KitPresets;
import com.ontadev.kits.module.importer.LegacyKitImporter.Source;
import com.ontadev.kits.service.MenuState;
import com.ontadev.libs.ioc.annotation.menu.Menu;
import com.ontadev.libs.item.ItemModel;
import com.ontadev.libs.menu.AbstractMenu;
import com.ontadev.libs.message.Message;
import com.ontadev.libs.player.PlayerSnapshot;
import lombok.RequiredArgsConstructor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

@Menu
@RequiredArgsConstructor
public class KitToolsMenu extends AbstractMenu {

    private final KitPresets presets;
    private final KitImportTool importer;
    private final MenuState state;

    @Override
    public String id() {
        return MenuState.TOOLS;
    }

    @Override
    public int size() {
        return 36;
    }

    @Override
    public Message title(PlayerSnapshot snapshot) {
        return new Message("<#E2E8F0>Инструменты для наборов");
    }

    @Override
    public Map<Integer, ItemModel> dynamicItems(PlayerSnapshot snapshot) {
        Map<Integer, ItemModel> items = new LinkedHashMap<>();
        Player admin = Bukkit.getPlayer(snapshot.uuid());
        if (admin == null || !admin.hasPermission("kits.admin")) {
            return items;
        }

        items.put(10, button(Material.WRITABLE_BOOK, "Добавить примеры", "Твои наборы останутся как есть",
                player -> new Message("<#34D399>Добавлено наборов: " + presets.install()).send(player)));
        items.put(12, button(Material.PAPER, "Импорт из EssentialsX", "Сначала предпросмотр",
                player -> importer.preview(player, Source.ESSENTIALS_X)));
        items.put(14, button(Material.PAPER, "Импорт из PlayerKits 2", "Сначала предпросмотр",
                player -> importer.preview(player, Source.PLAYER_KITS_2)));
        if (importer.hasPreview(admin)) {
            items.put(16, button(Material.LIME_DYE, "Подтвердить импорт", "Совпадающие ID пропускаются", importer::apply));
        }
        items.put(27, button(Material.ARROW, "К модулям", "", state::openModules));
        return items;
    }

    private ItemModel button(Material item, String name, String detail, Action action) {
        ItemModel model = ItemModel.builder()
                .material(item)
                .name(new Message("<#E2E8F0>" + name))
                .lore(detail.isBlank() ? null : new Message("<gray>" + detail))
                .build();
        model.onAnyInteraction((player, event) -> {
            if (!player.hasPermission("kits.admin")) {
                return;
            }
            try {
                action.run(player);
                state.refresh(player);
            } catch (IOException | RuntimeException error) {
                Bukkit.getLogger().warning("OntaDev Kits: " + error.getMessage());
                new Message("<#F87171>Не удалось выполнить действие. Подробности в консоли.").send(player);
            }
        });
        return model;
    }

    private interface Action {
        void run(Player player) throws IOException;
    }
}
