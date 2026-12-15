package com.ontadev.kits.menu;

import com.ontadev.kits.module.KitModule;
import com.ontadev.kits.module.recovery.KitRecoveryModule;
import com.ontadev.kits.module.ModuleSettings;
import com.ontadev.kits.service.KitService;
import com.ontadev.kits.service.MenuState;
import com.ontadev.libs.ioc.annotation.menu.Menu;
import com.ontadev.libs.item.ItemModel;
import com.ontadev.libs.menu.AbstractMenu;
import com.ontadev.libs.message.Message;
import com.ontadev.libs.player.PlayerSnapshot;
import com.ontadev.libs.service.ChatInputService;
import lombok.RequiredArgsConstructor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

@Menu
@RequiredArgsConstructor
public class KitModulesMenu extends AbstractMenu {

    private final Plugin plugin;
    private final ModuleSettings modules;
    private final KitRecoveryModule recovery;
    private final KitService kits;
    private final ChatInputService input;
    private final MenuState state;

    @Override
    public String id() {
        return MenuState.MODULES;
    }

    @Override
    public int size() {
        return 36;
    }

    @Override
    public Message title(PlayerSnapshot snapshot) {
        return new Message("<#E2E8F0>Модули наборов");
    }

    @Override
    public Map<Integer, ItemModel> dynamicItems(PlayerSnapshot snapshot) {
        Map<Integer, ItemModel> items = new LinkedHashMap<>();
        Player admin = Bukkit.getPlayer(snapshot.uuid());
        if (admin == null || !admin.hasPermission("kits.admin")) {
            return items;
        }

        int slot = 10;
        for (KitModule module : KitModule.values()) {
            boolean enabled = modules.enabled(module);
            items.put(slot++, button(module.getIcon(), module.getTitle(),
                    enabled ? "<#34D399>Включён" : "<#F87171>Выключен",
                    player -> save(player, () -> {
                        modules.toggle(module);
                        if (module == KitModule.RECOVERY) {
                            recovery.clear();
                        }
                    })));
        }

        if (modules.enabled(KitModule.STARTER)) {
            items.put(19, button(Material.NAME_TAG, "Выбрать стартовый набор", "<gray>" + modules.starterKit(),
                    this::selectStarter));
        }
        items.put(23, button(Material.COMPARATOR, "Настройки Kits", "<gray>Выдача, вайп и меню", state::openSettings));
        items.put(24, button(Material.WRITABLE_BOOK, "Инструменты", "<gray>Примеры и импорт", state::openTools));
        items.put(27, button(Material.ARROW, "К наборам", null, state::openMain));
        return items;
    }

    private void selectStarter(Player player) {
        Bukkit.getScheduler().runTask(plugin, () -> selectStarterNextTick(player));
    }

    private void selectStarterNextTick(Player player) {
        if (!player.hasPermission("kits.admin") || !modules.enabled(KitModule.STARTER)) {
            return;
        }
        player.closeInventory();
        input.requestText(player, new Message("<#E2E8F0>Напишите ID стартового набора или «отмена»."), id -> {
            if (!player.hasPermission("kits.admin") || !modules.enabled(KitModule.STARTER)) {
                return;
            }
            if (kits.get(id.trim()) == null) {
                new Message("<#F87171>Набор с таким ID не найден.").send(player);
            } else {
                save(player, () -> modules.setStarterKit(kits.get(id.trim()).getId()));
            }
            state.openModules(player);
        }, () -> state.openModules(player));
    }

    private void save(Player player, Change change) {
        try {
            change.run();
            state.refresh(player);
        } catch (IOException | RuntimeException failure) {
            new Message("<#F87171>Не удалось сохранить изменение. Подробности в консоли.").send(player);
            Bukkit.getLogger().warning("OntaDev Kits: " + failure.getMessage());
        }
    }

    private ItemModel button(Material item, String title, String lore, Consumer<Player> action) {
        ItemModel model = ItemModel.builder()
                .material(item)
                .name(new Message("<#E2E8F0>" + title))
                .lore(lore == null ? null : new Message(lore))
                .build();
        model.onAnyInteraction((player, event) -> {
            if (player.hasPermission("kits.admin")) {
                action.accept(player);
            }
        });
        return model;
    }

    private interface Change {
        void run() throws IOException;
    }
}
