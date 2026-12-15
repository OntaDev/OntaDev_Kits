package com.ontadev.kits.menu;

import com.ontadev.kits.model.Kit;
import com.ontadev.kits.module.KitModule;
import com.ontadev.kits.module.ModuleSettings;
import com.ontadev.kits.module.token.KitTokenModule;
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

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.stream.Collectors;

@Menu
@RequiredArgsConstructor
public class KitRulesMenu extends AbstractMenu {

    private final Plugin plugin;
    private final ModuleSettings modules;
    private final KitTokenModule tokens;
    private final KitService kits;
    private final ChatInputService input;
    private final MenuState state;

    @Override
    public String id() {
        return MenuState.RULES;
    }

    @Override
    public int size() {
        return 27;
    }

    @Override
    public Message title(PlayerSnapshot snapshot) {
        return new Message("<#E2E8F0>Правила набора");
    }

    @Override
    public Map<Integer, ItemModel> dynamicItems(PlayerSnapshot snapshot) {
        Map<Integer, ItemModel> items = new LinkedHashMap<>();
        Player admin = Bukkit.getPlayer(snapshot.uuid());
        Kit kit = kits.get(state.editorKit(snapshot.uuid()));
        if (admin == null || !admin.hasPermission("kits.admin") || kit == null) {
            return items;
        }

        items.put(18, button(Material.ARROW, "К редактору", "", player -> state.openEditor(player, kit.getId())));
        items.put(10, button(Material.BOOKSHELF, "Категория", kit.getGroup(), player -> prompt(player, kit,
                () -> true, "Напишите название категории или - чтобы убрать её.", (current, value) -> {
                    if (value.length() > 32 || value.matches(".*[<>].*")) {
                        throw new IllegalArgumentException("До 32 символов, без тегов.");
                    }
                    current.setGroup(value.equals("-") ? "" : value);
                })));
        if (modules.enabled(KitModule.ECONOMY)) {
            items.put(12, button(Material.GOLD_INGOT, "Цена", Double.toString(kit.getPrice()), player -> prompt(player,
                    kit, KitModule.ECONOMY, "Введите цену в валюте сервера; 0 означает бесплатно.", (current, value) -> {
                        double price = Double.parseDouble(value.replace(',', '.'));
                        if (!Double.isFinite(price) || price < 0 || price > 1_000_000_000) {
                            throw new IllegalArgumentException("Цена должна быть от 0 до 1 000 000 000.");
                        }
                        current.setPrice(price);
                    })));
        }
        if (modules.enabled(KitModule.CONDITIONS)) {
            items.put(14, button(Material.COMPARATOR, "Условия PlaceholderAPI", String.valueOf(kit.getConditions().size()),
                    player -> prompt(player, kit, KitModule.CONDITIONS,
                            "Введите условия через «;», например %player_level% >= 10. Для очистки введите -.", (current, value) -> {
                                current.setConditions(value.equals("-") ? java.util.List.of() : Arrays.stream(value.split(";"))
                                        .map(String::trim).filter(condition -> !condition.isBlank()).collect(Collectors.toList()));
                            })));
        }
        items.put(16, button(Material.CLOCK, "Лимит получений", Integer.toString(kit.getClaimLimit()),
                player -> prompt(player, kit, () -> true, "Введите лимит получений; 0 снимает лимит.",
                        (current, value) -> {
                            int limit = Integer.parseInt(value);
                            if (limit < 0 || limit > 1_000_000) {
                                throw new IllegalArgumentException("Лимит должен быть от 0 до 1 000 000.");
                            }
                            current.setClaimLimit(limit);
                        })));
        if (modules.enabled(KitModule.TOKENS)) {
            items.put(20, button(Material.PAPER, "Выдать себе жетон", "Нужен свободный слот",
                    player -> issueToken(player, kit.getId(), Material.PAPER)));
            items.put(22, button(Material.SHULKER_BOX, "Выдать себе коробку", "ПКМ, чтобы получить набор",
                    player -> issueToken(player, kit.getId(), Material.SHULKER_BOX)));
        }
        return items;
    }

    private void issueToken(Player player, String id, Material material) {
        if (!modules.enabled(KitModule.TOKENS) || player.getInventory().firstEmpty() < 0) {
            new Message("<#F87171>Модуль отключён или инвентарь заполнен.").send(player);
            return;
        }
        try {
            player.getInventory().addItem(tokens.issue(id, material));
            new Message("<#34D399>Жетон положен в инвентарь.").send(player);
        } catch (IllegalArgumentException | IllegalStateException failure) {
            new Message("<#F87171>" + failure.getMessage()).send(player);
        } catch (RuntimeException failure) {
            plugin.getLogger().warning("Не удалось выдать жетон: " + failure.getMessage());
            new Message("<#F87171>Не удалось зарегистрировать жетон.").send(player);
        }
    }

    private void prompt(Player player, Kit kit, KitModule module, String label, BiConsumer<Kit, String> edit) {
        prompt(player, kit, () -> modules.enabled(module), label, edit);
    }

    private void prompt(Player player, Kit kit, java.util.function.BooleanSupplier available,
                        String label, BiConsumer<Kit, String> edit) {
        String id = kit.getId();
        Bukkit.getScheduler().runTask(plugin, () -> {
            player.closeInventory();
            input.requestText(player, new Message(label), response -> {
                Kit current = kits.get(id);
                if (current == null || !player.hasPermission("kits.admin") || !available.getAsBoolean()) {
                    return;
                }
                try {
                    edit.accept(current, response.trim());
                    kits.save(current);
                } catch (IllegalArgumentException failure) {
                    new Message("<#F87171>Недопустимое значение.").send(player);
                }
                state.openRules(player, id);
            }, () -> state.openRules(player, id));
        });
    }

    private ItemModel button(Material item, String name, String detail, Consumer<Player> action) {
        ItemModel model = ItemModel.builder()
                .material(item)
                .name(new Message("<#E2E8F0>" + name))
                .lore(new Message("<gray>" + detail))
                .build();
        model.onAnyInteraction((player, event) -> {
            if (player.hasPermission("kits.admin")) {
                action.accept(player);
            }
        });
        return model;
    }
}
