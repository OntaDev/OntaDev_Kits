package com.ontadev.kits.menu;

import com.ontadev.kits.config.Config;
import com.ontadev.kits.config.MenuConfig;
import com.ontadev.kits.config.MessageConfig;
import com.ontadev.kits.config.SettingsFile;
import com.ontadev.kits.config.SettingsFile.YamlConfigFile;
import com.ontadev.kits.service.KitActions;
import com.ontadev.kits.service.KitAdminActions;
import com.ontadev.kits.service.MenuState;
import com.ontadev.kits.service.WipeService;
import com.ontadev.kits.util.TimeFormat;
import com.ontadev.libs.ioc.annotation.menu.Menu;
import com.ontadev.libs.item.ItemModel;
import com.ontadev.libs.menu.AbstractMenu;
import com.ontadev.libs.menu.enums.InteractionType;
import com.ontadev.libs.message.Message;
import com.ontadev.libs.player.PlayerSnapshot;
import com.ontadev.libs.service.ChatInputService;
import lombok.RequiredArgsConstructor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.function.Function;

@Menu
@RequiredArgsConstructor
public class KitSettingsMenu extends AbstractMenu {

    private static final String ADMIN = "kits.admin";
    private static final long MAX_SECONDS = 365L * 24 * 3600;

    private final Plugin plugin;
    private final Config config;
    private final MenuConfig menu;
    private final MessageConfig messages;
    private final SettingsFile files;
    private final ChatInputService input;
    private final MenuState state;
    private final KitAdminActions admin;
    private final KitActions actions;
    private final WipeService wipe;

    @Override
    public String id() {
        return MenuState.SETTINGS;
    }

    @Override
    public int size() {
        return 54;
    }

    @Override
    public Message title(PlayerSnapshot snapshot) {
        return new Message("<#E2E8F0>Настройки Kits");
    }

    @Override
    public Map<Integer, ItemModel> dynamicItems(PlayerSnapshot snapshot) {
        Map<Integer, ItemModel> items = new LinkedHashMap<>();
        Player player = Bukkit.getPlayer(snapshot.uuid());
        if (player == null || !player.hasPermission(ADMIN)) {
            return items;
        }

        Config.Wipe wipeConfig = config.getWipe();
        Config.Sounds sounds = config.getSounds();
        MenuConfig.Main main = menu.getMain();

        items.put(10, toggle(Material.NAME_TAG, "Автоправа новых наборов", config.isAutoPermission(),
                YamlConfigFile.CONFIG, "auto-permission", config::setAutoPermission));
        items.put(11, toggle(Material.CHEST, "Сохранять слоты предметов", config.isPreserveSlots(),
                YamlConfigFile.CONFIG, "preserve-slots", config::setPreserveSlots));
        items.put(12, toggle(Material.HOPPER, "Выкладывать лишнее на землю", config.isDropOverflow(),
                YamlConfigFile.CONFIG, "drop-overflow", config::setDropOverflow));
        items.put(13, toggle(Material.BARREL, "Проверять свободное место", config.isRequireSpace(),
                YamlConfigFile.CONFIG, "require-space", config::setRequireSpace));
        items.put(14, value(Material.CLOCK, "Задержка новых наборов", config.formatTime(config.getDefaultCooldown()),
                "Время в секундах или, например, 1ч 30м. 0 отключает задержку.",
                YamlConfigFile.CONFIG, "default-cooldown", KitSettingsMenu::duration, config::setDefaultCooldown));
        items.put(15, toggle(Material.COMPASS, "Открывать меню по /kit", config.isOpenMenuOnCommand(),
                YamlConfigFile.CONFIG, "open-menu-on-command", config::setOpenMenuOnCommand));

        items.put(19, button(Material.IRON_BARS, "Режим вайпа",
                wipe.isActive() ? "<#FBBF24>Активен: " + actions.wipeTime() : "<gray>Выключен",
                wipe.isActive() ? "ЛКМ: снять ограничение" : "ЛКМ: запустить с заданным временем", p -> {
                    admin.wipe(p, new String[]{wipe.isActive() ? "off" : "on"});
                    state.openSettings(p);
                }));
        items.put(20, value(Material.SUNFLOWER, "Длительность вайпа",
                wipeConfig.getDefaultSeconds() == 0 ? "До ручного выключения" : config.formatTime(wipeConfig.getDefaultSeconds()),
                "Время, например 2ч. 0 оставляет вайп до ручного выключения.",
                YamlConfigFile.CONFIG, "wipe.default-seconds", KitSettingsMenu::duration,
                seconds -> config.getWipe().setDefaultSeconds(seconds)));
        items.put(21, toggle(Material.REDSTONE_TORCH, "Таймер вайпа над хотбаром", wipeConfig.isActionbar(),
                YamlConfigFile.CONFIG, "wipe.actionbar", enabled -> config.getWipe().setActionbar(enabled)));
        items.put(22, value(Material.BELL, "Объявления о вайпе", wipeConfig.getBroadcastAt().toString(),
                "Время до конца через запятую, например 10м, 1м, 10с. Прочерк отключает объявления.",
                YamlConfigFile.CONFIG, "wipe.broadcast-at", KitSettingsMenu::intervals,
                times -> config.getWipe().setBroadcastAt(times)));
        items.put(23, message(Material.PAPER, "Текст таймера вайпа", messages.getWipeCountdown(),
                "Напишите строку. <time> подставляет оставшееся время.",
                YamlConfigFile.MESSAGES, "wipe-countdown", messages::setWipeCountdown));
        items.put(24, message(Material.WRITABLE_BOOK, "Сообщение о получении", messages.getKitClaimed(),
                "Напишите строку. <name> подставляет название набора.",
                YamlConfigFile.MESSAGES, "kit-claimed", messages::setKitClaimed));
        items.put(25, message(Material.BOOK, "Текст объявления о вайпе", messages.getWipeBroadcast(),
                "Напишите строку. <time> подставляет оставшееся время.",
                YamlConfigFile.MESSAGES, "wipe-broadcast", messages::setWipeBroadcast));

        items.put(28, toggle(Material.JUKEBOX, "Звуки меню и выдачи", sounds.isEnabled(),
                YamlConfigFile.CONFIG, "sounds.enabled", enabled -> config.getSounds().setEnabled(enabled)));
        items.put(29, sound(Material.NOTE_BLOCK, "Звук успешной выдачи", sounds.getSuccess(), "success",
                name -> config.getSounds().setSuccess(name)));
        items.put(30, sound(Material.NOTE_BLOCK, "Звук ошибки", sounds.getError(), "error",
                name -> config.getSounds().setError(name)));
        items.put(31, sound(Material.NOTE_BLOCK, "Звук нажатия", sounds.getClick(), "click",
                name -> config.getSounds().setClick(name)));
        items.put(32, value(Material.REPEATER, "Громкость", Float.toString(sounds.getVolume()),
                "Число от 0 до 1.", YamlConfigFile.CONFIG, "sounds.volume",
                raw -> decimal(raw, 0, 1), number -> config.getSounds().setVolume(number)));
        items.put(33, value(Material.COMPARATOR, "Высота звука", Float.toString(sounds.getPitch()),
                "Число от 0,5 до 2.", YamlConfigFile.CONFIG, "sounds.pitch",
                raw -> decimal(raw, 0.5f, 2), number -> config.getSounds().setPitch(number)));

        items.put(37, message(Material.ITEM_FRAME, "Заголовок меню", main.getTitle(),
                "Напишите строку. <page> и <pages> подставляют номер и число страниц.",
                YamlConfigFile.MENU, "main.title", title -> menu.getMain().setTitle(title)));
        items.put(38, toggle(Material.GRAY_DYE, "Показывать закрытые наборы", main.isShowLocked(),
                YamlConfigFile.MENU, "main.show-locked", enabled -> menu.getMain().setShowLocked(enabled)));
        items.put(39, toggle(Material.BLACK_STAINED_GLASS_PANE, "Заполнять пустые ячейки", main.isFillerEnabled(),
                YamlConfigFile.MENU, "main.filler-enabled", enabled -> menu.getMain().setFillerEnabled(enabled)));
        items.put(40, toggle(Material.EXPERIENCE_BOTTLE, "Подсвечивать доступные наборы", main.isGlowAvailable(),
                YamlConfigFile.MENU, "main.glow-available", enabled -> menu.getMain().setGlowAvailable(enabled)));

        items.put(45, button(Material.ARROW, "К наборам", null, null, state::openMain));
        items.put(49, button(Material.REDSTONE, "Модули", null, null, state::openModules));
        items.put(53, button(Material.CRAFTING_TABLE, "Инструменты", null, null, state::openTools));
        return items;
    }

    private ItemModel toggle(Material material, String title, boolean enabled, YamlConfigFile file,
                             String key, Consumer<Boolean> apply) {
        return button(material, title, enabled ? "<#34D399>Включено" : "<#F87171>Выключено",
                "ЛКМ: переключить", player -> save(player, file, key, !enabled, apply));
    }

    private ItemModel sound(Material material, String title, String current, String key, Consumer<String> apply) {
        return value(material, title, current, "Введите имя звука, например UI_BUTTON_CLICK.",
                YamlConfigFile.CONFIG, "sounds." + key, raw -> Sound.valueOf(raw.toUpperCase(Locale.ROOT)).name(), apply);
    }

    private ItemModel message(Material material, String title, Message current, String prompt,
                              YamlConfigFile file, String key, Consumer<Message> apply) {
        return value(material, title, String.join(" ", current.getRawMessage()), prompt, file, key, raw -> {
            if (raw.isBlank() || raw.length() > 200) {
                throw new IllegalArgumentException();
            }
            return raw;
        }, raw -> apply.accept(new Message(raw)));
    }

    private <T> ItemModel value(Material material, String title, String current, String prompt,
                                YamlConfigFile file, String key, Function<String, T> parse, Consumer<T> apply) {
        String shown = current.length() > 64 ? current.substring(0, 64) + "…" : current;
        return button(material, title, "<gray>" + shown, "ЛКМ: изменить", player ->
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline() || !player.hasPermission(ADMIN)) {
                        return;
                    }

                    player.closeInventory();
                    input.requestText(player, new Message(prompt + " Для выхода напишите «отмена»."), raw -> {
                        if (!player.hasPermission(ADMIN)) {
                            return;
                        }

                        T parsed;
                        try {
                            parsed = parse.apply(raw.trim());
                        } catch (IllegalArgumentException | ArithmeticException invalid) {
                            new Message("<#F87171>Значение не изменено. " + prompt).send(player);
                            state.openSettings(player);
                            return;
                        }

                        save(player, file, key, parsed, apply);
                    }, () -> state.openSettings(player));
                }));
    }

    private <T> void save(Player player, YamlConfigFile file, String key, T value, Consumer<T> apply) {
        if (!player.hasPermission(ADMIN)) {
            return;
        }

        try {
            files.write(file, key, value);
            apply.accept(value);
            new Message("<#34D399>Настройка сохранена.").send(player);
        } catch (IOException failure) {
            plugin.getLogger().warning("Не удалось сохранить " + key + ": " + failure.getMessage());
            new Message("<#F87171>Настройка не сохранена. Подробности в консоли.").send(player);
        }
        state.openSettings(player);
    }

    private ItemModel button(Material material, String title, String detail, String action, Consumer<Player> click) {
        ItemModel model = ItemModel.builder()
                .material(material)
                .name(new Message("<#E2E8F0>" + title))
                .lore(detail == null ? null : new Message(detail, "<#94A3B8>" + action))
                .build();
        model.onInteraction((player, event) -> {
            if (player.hasPermission(ADMIN)) {
                click.accept(player);
            }
        }, InteractionType.LEFT_CLICK);
        return model;
    }

    static long duration(String raw) {
        long seconds = TimeFormat.parse(raw);
        if (seconds < 0 || seconds > MAX_SECONDS) {
            throw new IllegalArgumentException();
        }
        return seconds;
    }

    static List<Integer> intervals(String raw) {
        if (raw.equals("-")) {
            return List.of();
        }

        String[] parts = raw.split(",", -1);
        if (parts.length > 24) {
            throw new IllegalArgumentException();
        }

        TreeSet<Integer> seconds = new TreeSet<>(java.util.Comparator.reverseOrder());
        for (String part : parts) {
            int value = (int) duration(part.trim());
            if (value == 0) {
                throw new IllegalArgumentException();
            }
            seconds.add(value);
        }
        return new ArrayList<>(seconds);
    }

    private static float decimal(String raw, float min, float max) {
        float value = Float.parseFloat(raw.replace(',', '.'));
        if (!Float.isFinite(value) || value < min || value > max) {
            throw new IllegalArgumentException();
        }
        return value;
    }
}
