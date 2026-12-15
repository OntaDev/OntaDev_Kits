package com.ontadev.kits.module.importer;

import com.ontadev.kits.model.Kit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public final class LegacyKitImporter {

    private static final long FILE_LIMIT = 4L * 1024 * 1024;
    private static final int FILE_COUNT_LIMIT = 10_000;
    private static final Set<String> SIMPLE_ITEM_FIELDS = Set.of("id", "amount", "original");

    public enum Source {
        ESSENTIALS_X,
        PLAYER_KITS_2
    }

    public ImportPlan preview(Path pluginDirectory, Source source) throws IOException {
        if (!Files.isDirectory(pluginDirectory, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Папка источника импорта не найдена или является ссылкой.");
        }
        boolean essentials = source == Source.ESSENTIALS_X;
        List<String> warnings = new ArrayList<>();
        Map<String, Kit> kits = new LinkedHashMap<>();
        if (essentials) {
            Path mainConfig = pluginDirectory.resolve("config.yml");
            Path configuration = pluginDirectory.resolve("kits.yml");
            if (Files.notExists(configuration, LinkOption.NOFOLLOW_LINKS)) {
                configuration = mainConfig;
            }
            ConfigurationSection section = read(configuration).getConfigurationSection("kits");
            if (section == null) {
                throw new IOException("EssentialsX: отсутствует раздел kits.");
            }
            boolean hasPrices = Files.exists(mainConfig, LinkOption.NOFOLLOW_LINKS)
                    && read(mainConfig).isConfigurationSection("command-costs");
            for (String id : section.getKeys(false)) {
                ConfigurationSection definition = section.getConfigurationSection(id);
                if (definition != null) {
                    parse(id, definition, source, kits, warnings, hasPrices);
                }
            }
        } else {
            for (Path file : yamlFiles(pluginDirectory.resolve("kits"), FILE_COUNT_LIMIT)) {
                parse(stem(file), read(file), source, kits, warnings, false);
            }
            if (yamlFiles(pluginDirectory.resolve("players"), FILE_COUNT_LIMIT).isEmpty()) {
                warnings.add("PlayerKits 2: нет YAML-истории игроков. MySQL не импортируется.");
            }
        }

        List<ClaimSnapshot> claims = new ArrayList<>();
        Path players = pluginDirectory.resolve(essentials ? "userdata" : "players");
        for (Path file : yamlFiles(players, FILE_COUNT_LIMIT)) {
            UUID player;
            try {
                player = UUID.fromString(stem(file));
                if (!player.toString().equalsIgnoreCase(stem(file))) {
                    continue;
                }
            } catch (IllegalArgumentException ignored) {
                continue;
            }

            try {
                YamlConfiguration data = read(file);
                for (Kit kit : kits.values()) {
                    long claimedAt = essentials
                            ? data.getLong("timestamps.kits." + kit.getId())
                            : playerKitsTimestamp(data, kit);
                    if (claimedAt > 0) {
                        claims.add(new ClaimSnapshot(player, kit.getId(), claimedAt));
                    }
                }
            } catch (IOException failure) {
                warnings.add(file.getFileName() + ": файл получений не прочитан.");
            }
        }
        return new ImportPlan(kits, claims, warnings);
    }

    private static void parse(String originalId, ConfigurationSection definition, Source source,
                              Map<String, Kit> kits, List<String> warnings, boolean needsPriceReview) {
        String id = originalId.toLowerCase(Locale.ROOT);
        if (!id.matches("[a-z0-9_-]{1,32}") || kits.containsKey(id)
                || Set.of("menu", "list", "get", "preview", "reset").contains(id)) {
            warnings.add(originalId + ": недопустимый или повторный ID.");
            return;
        }

        Kit kit = new Kit(id);
        boolean essentials = source == Source.ESSENTIALS_X;
        long delay = definition.getLong(essentials ? "delay" : "cooldown");
        kit.setCooldown(Math.max(0, delay));
        kit.setOneTime(essentials ? delay < 0 : definition.getBoolean("one_time"));
        if (essentials) {
            kit.setPermission("essentials.kits." + id);
        } else if (definition.getBoolean("permission_required")) {
            String permission = definition.getString("custom_permission");
            kit.setPermission(permission == null || permission.isBlank() ? "playerkits.kit." + id : permission);
        }

        Map<Integer, ItemStack> items = new LinkedHashMap<>();
        boolean incomplete = definition.contains("actions") || definition.contains("requirements");
        if (essentials) {
            for (Object value : definition.getList("items", List.of())) {
                ItemStack item = value instanceof ItemStack ? ((ItemStack) value).clone()
                        : value instanceof String ? essentialsItem((String) value) : null;
                if (!append(items, item)) {
                    incomplete = true;
                }
            }
        } else {
            ConfigurationSection section = definition.getConfigurationSection("items");
            if (section != null) {
                for (String key : section.getKeys(false)) {
                    ItemStack original = section.getItemStack(key + ".original");
                    ConfigurationSection item = section.getConfigurationSection(key);
                    if (original != null) {
                        if (!append(items, original.clone())) {
                            incomplete = true;
                        }
                    } else if (item == null || !SIMPLE_ITEM_FIELDS.containsAll(item.getKeys(false))
                            || !append(items, basicItem(item.getString("id"), item.getInt("amount", 1)))) {
                        incomplete = true;
                    }
                }
            }
        }

        if (items.isEmpty()) {
            warnings.add(id + ": нет поддерживаемых предметов, набор пропущен.");
            return;
        }
        if (incomplete || needsPriceReview) {
            kit.setEnabled(false);
            if (incomplete) {
                warnings.add(id + ": неподдерживаемые предметы, действия или условия; набор выключен.");
            }
            if (needsPriceReview) {
                warnings.add(id + ": цены из command-costs не переносятся; проверьте набор перед включением.");
            }
        }
        kit.setItems(items);
        kits.put(id, kit);
    }

    private static long playerKitsTimestamp(ConfigurationSection data, Kit kit) {
        String base = "kits." + kit.getId();
        if (kit.isOneTime() && data.getBoolean(base + ".one_time")) {
            return 1L;
        }
        long expiresAt = data.getLong(base + ".cooldown");
        long cooldown = kit.getCooldown();
        if (expiresAt <= 0 || cooldown > Long.MAX_VALUE / 1000) {
            return 0L;
        }
        return Math.max(0, expiresAt - cooldown * 1000);
    }

    private static ItemStack essentialsItem(String value) {
        String[] parts = value.trim().split("\\s+");
        if (parts.length > 2 || parts[0].startsWith("/")) {
            return null;
        }
        try {
            return basicItem(parts[0], parts.length == 2 ? Integer.parseInt(parts[1]) : 1);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static ItemStack basicItem(String id, int amount) {
        if (id == null || amount < 1) {
            return null;
        }
        Material material = Material.matchMaterial(id);
        if (material == null || material.isAir() || !material.isItem()
                || amount > material.getMaxStackSize()) {
            return null;
        }
        return new ItemStack(material, amount);
    }

    private static boolean append(Map<Integer, ItemStack> items, ItemStack item) {
        if (item == null || items.size() >= 36 || item.getType().isAir()
                || item.getAmount() < 1 || item.getAmount() > item.getMaxStackSize()) {
            return false;
        }
        items.put(items.size(), item);
        return true;
    }

    private static YamlConfiguration read(Path file) throws IOException {
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || Files.size(file) > FILE_LIMIT) {
            throw new IOException("Неподдерживаемый файл импорта: " + file.getFileName());
        }
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.load(file.toFile());
            return yaml;
        } catch (InvalidConfigurationException failure) {
            throw new IOException("Некорректный YAML: " + file.getFileName(), failure);
        }
    }

    private static List<Path> yamlFiles(Path directory, int limit) throws IOException {
        if (Files.notExists(directory, LinkOption.NOFOLLOW_LINKS)) {
            return List.of();
        }
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Неподдерживаемая папка импорта: " + directory.getFileName());
        }
        try (Stream<Path> paths = Files.list(directory)) {
            List<Path> files = paths.filter(path -> path.getFileName().toString().endsWith(".yml"))
                    .filter(path -> Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
                    .limit((long) limit + 1).sorted().collect(Collectors.toList());
            if (files.size() > limit) {
                throw new IOException("Слишком много файлов импорта: " + directory.getFileName());
            }
            return files;
        }
    }

    private static String stem(Path file) {
        String name = file.getFileName().toString();
        return name.substring(0, name.length() - 4);
    }

    public static final class ImportPlan {
        private final Map<String, Kit> kits;
        private final List<ClaimSnapshot> claims;
        private final List<String> warnings;

        private ImportPlan(Map<String, Kit> kits, List<ClaimSnapshot> claims, List<String> warnings) {
            this.kits = Map.copyOf(kits);
            this.claims = List.copyOf(claims);
            this.warnings = List.copyOf(warnings);
        }

        public Map<String, Kit> kits() {
            return kits;
        }

        public List<ClaimSnapshot> claims() {
            return claims;
        }

        public List<String> warnings() {
            return warnings;
        }
    }

    public static final class ClaimSnapshot {
        private final UUID player;
        private final String kitId;
        private final long claimedAt;

        private ClaimSnapshot(UUID player, String kitId, long claimedAt) {
            this.player = player;
            this.kitId = kitId;
            this.claimedAt = claimedAt;
        }

        public UUID player() {
            return player;
        }

        public String kitId() {
            return kitId;
        }

        public long claimedAt() {
            return claimedAt;
        }
    }
}
