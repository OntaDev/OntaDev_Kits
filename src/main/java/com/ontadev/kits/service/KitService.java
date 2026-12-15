// OntaDev_Kits Plugin
// Авторские права (c) 2026 OntaDev
// Лицензия: MIT

package com.ontadev.kits.service;

import com.ontadev.kits.config.Config;
import com.ontadev.kits.model.ClaimResult;
import com.ontadev.kits.model.Kit;
import com.ontadev.kits.model.KitState;
import com.ontadev.kits.module.KitModule;
import com.ontadev.kits.module.ModuleSettings;
import com.ontadev.kits.module.integration.KitIntegrations;
import com.ontadev.kits.module.integration.KitIntegrations.EconomyResult;
import com.ontadev.kits.module.recovery.KitRecoveryModule;
import com.ontadev.kits.storage.KitClaim;
import com.ontadev.libs.ioc.annotation.stereotype.Service;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.logging.Level;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

@Service
public class KitService {

    private static final Pattern VALID_ID = Pattern.compile("[a-z0-9_-]{1,32}");

    private final Plugin plugin;
    private final Config config;
    private final PlayerDataService data;
    private final WipeService wipe;
    private final ModuleSettings modules;
    private final KitIntegrations integrations;
    private final KitRecoveryModule recovery;
    private final File directory;
    private final Map<String, Kit> kits = new ConcurrentHashMap<>();

    public KitService(Plugin plugin, Config config, PlayerDataService data, WipeService wipe,
                      ModuleSettings modules, KitIntegrations integrations, KitRecoveryModule recovery) {
        this.wipe = wipe;
        this.plugin = plugin;
        this.config = config;
        this.data = data;
        this.modules = modules;
        this.integrations = integrations;
        this.recovery = recovery;
        this.directory = new File(plugin.getDataFolder(), "kits");

        reload();
    }

    public synchronized int reload() {
        if (!directory.exists() && !directory.mkdirs()) {
            plugin.getLogger().severe("Не удалось создать папку " + directory);
        }

        Map<String, Kit> loaded = new TreeMap<>();
        File[] files = directory.listFiles((dir, name) -> name.endsWith(".yml"));
        if (files != null) {
            for (File file : files) {
                try {
                    Kit kit = KitStorage.read(file);
                    loaded.put(kit.getId().toLowerCase(Locale.ROOT), kit);
                } catch (Exception e) {
                    plugin.getLogger().warning("Не удалось загрузить набор " + file.getName() + ": " + e.getMessage());
                }
            }
        }

        if (loaded.isEmpty() && files != null && files.length == 0) {
            Kit example = createExample();
            loaded.put(example.getId(), example);
        }

        kits.clear();
        kits.putAll(loaded);
        return kits.size();
    }

    @SuppressWarnings("BooleanMethodIsAlwaysInverted")
    public static boolean isValidId(String id) {
        return id != null && VALID_ID.matcher(id.toLowerCase(Locale.ROOT)).matches();
    }

    public Kit get(String id) {
        return id == null ? null : kits.get(id.toLowerCase(Locale.ROOT));
    }

    public boolean exists(String id) {
        return get(id) != null;
    }

    public List<Kit> all() {
        List<Kit> list = new ArrayList<>(kits.values());
        list.sort(Comparator.comparingInt(Kit::getOrder).thenComparing(Kit::getId));
        return list;
    }

    public Collection<String> ids() {
        return new ArrayList<>(kits.keySet());
    }

    public Kit create(String id, Player source) {
        return create(id, source, -1);
    }

    public Kit create(String id, Player source, int slot) {
        Kit kit = new Kit(id.toLowerCase(Locale.ROOT));
        kit.setSlot(slot);
        kit.setCooldown(config.getDefaultCooldown());
        kit.setDisplayName("<white>" + kit.getId());
        kit.setItems(snapshot(source));
        kits.put(kit.getId(), kit);
        save(kit);
        return kit;
    }

    public synchronized boolean installNew(Kit kit) throws IOException {
        if (!isValidId(kit.getId()) || exists(kit.getId()) || fileOf(kit).exists()) {
            return false;
        }

        KitStorage.write(fileOf(kit), kit);
        kits.put(kit.getId(), kit);
        return true;
    }

    public void setImportedEnabled(Kit kit, boolean enabled) throws IOException {
        kit.setEnabled(enabled);
        try {
            KitStorage.write(fileOf(kit), kit);
        } catch (IOException failure) {
            kit.setEnabled(false);
            throw failure;
        }
    }

    public void overwriteItems(Kit kit, Player source) {
        kit.setItems(snapshot(source));
        save(kit);
    }

    public void delete(Kit kit) {
        kits.remove(kit.getId());
        data.forgetKit(kit.getId());
        File file = fileOf(kit);
        if (file.exists() && !file.delete()) {
            plugin.getLogger().warning("Не удалось удалить файл " + file);
        }
    }

    public void save(Kit kit) {
        try {
            KitStorage.write(fileOf(kit), kit);
        } catch (IOException e) {
            plugin.getLogger().severe("Не удалось сохранить набор " + kit.getId() + ": " + e.getMessage());
        }
    }

    public static Map<Integer, ItemStack> snapshot(Player player) {
        PlayerInventory inventory = player.getInventory();
        Map<Integer, ItemStack> items = new TreeMap<>();
        for (int slot = 0; slot < 41; slot++) {
            ItemStack item = inventory.getItem(slot);
            if (item != null && item.getType() != Material.AIR) {
                items.put(slot, item.clone());
            }
        }
        return items;
    }

    private File fileOf(Kit kit) {
        return new File(directory, kit.getId() + ".yml");
    }

    private Kit createExample() {
        Kit kit = new Kit("starter");
        kit.setDisplayName("<#34D399>Стартовый набор");
        kit.setDescription(new ArrayList<>(List.of(
                "<#CBD5E1>Базовый набор для новичка.")));
        kit.setIcon(Material.IRON_SWORD);
        kit.setCooldown(config.getDefaultCooldown());

        Map<Integer, ItemStack> items = new TreeMap<>();
        items.put(0, new ItemStack(Material.STONE_SWORD));
        items.put(1, new ItemStack(Material.STONE_PICKAXE));
        items.put(2, new ItemStack(Material.STONE_AXE));
        items.put(3, new ItemStack(Material.BREAD, 16));
        items.put(39, new ItemStack(Material.LEATHER_HELMET));
        items.put(38, new ItemStack(Material.LEATHER_CHESTPLATE));
        kit.setItems(items);

        save(kit);
        return kit;
    }

    public String requiredPermission(Kit kit) {
        String permission = kit.getPermission();
        if (permission != null && !permission.trim().isEmpty()) {
            return permission.trim();
        }
        return config.isAutoPermission() ? "kits.kit." + kit.getId() : null;
    }

    public boolean hasAccess(Player player, Kit kit) {
        String permission = requiredPermission(kit);
        return permission == null
                || player.hasPermission(permission)
                || player.hasPermission("kits.bypass.permission");
    }

    public long remainingCooldown(Player player, Kit kit) {
        if (kit.getCooldown() <= 0 || player.hasPermission("kits.bypass.cooldown")) return 0;
        Long last = data.lastClaim(player.getUniqueId(), kit.getId());
        if (last == null) return 0;
        long left = kit.getCooldown() - (System.currentTimeMillis() - last) / 1000;
        return Math.max(0, left);
    }

    public boolean alreadyClaimedOneTime(Player player, Kit kit) {
        return kit.isOneTime()
                && !player.hasPermission("kits.bypass.cooldown")
                && data.lastClaim(player.getUniqueId(), kit.getId()) != null;
    }

    public KitState stateOf(Player player, Kit kit) {
        if (!kit.isEnabled()) return KitState.DISABLED;
        if (!hasAccess(player, kit)) return KitState.LOCKED;
        if (wipe.isActive() && !player.hasPermission("kits.bypass.wipe")) return KitState.WIPE;
        if (alreadyClaimedOneTime(player, kit)) return KitState.CLAIMED;
        if (remainingCooldown(player, kit) > 0) return KitState.COOLDOWN;
        return KitState.AVAILABLE;
    }

    public ClaimResult check(Player player, Kit kit) {
        switch (stateOf(player, kit)) {
            case DISABLED:
                return ClaimResult.DISABLED;
            case LOCKED:
                return ClaimResult.NO_PERMISSION;
            case CLAIMED:
                return ClaimResult.ALREADY_CLAIMED;
            case COOLDOWN:
                return ClaimResult.COOLDOWN;
            case WIPE:
                return ClaimResult.WIPE;
            default:
                return ClaimResult.SUCCESS;
        }
    }

    /** Выдаёт набор с проверками. Только из главного потока. */
    public ClaimResult claim(Player player, Kit kit) {
        return claim(player, kit, kit.getId(), false, false);
    }

    public ClaimResult claimVoucher(Player player, Kit kit) {
        return claim(player, kit, kit.getId(), false, true);
    }

    public ClaimResult claimStarter(Player player, Kit kit) {
        return claim(player, kit, "@starter", true, false);
    }

    private ClaimResult claim(Player player, Kit kit, String claimId, boolean starter, boolean voucher) {
        if (get(kit.getId()) != kit || !kit.isEnabled()) {
            return ClaimResult.DISABLED;
        }
        if (!hasAccess(player, kit)) {
            return ClaimResult.NO_PERMISSION;
        }
        if (wipe.isActive() && !player.hasPermission("kits.bypass.wipe")) {
            return ClaimResult.WIPE;
        }
        if (config.isRequireSpace() && !fits(player, kit)) {
            return ClaimResult.NO_SPACE;
        }

        if (!kit.getConditions().isEmpty() && (!modules.enabled(KitModule.CONDITIONS)
                || kit.getConditions().stream().anyMatch(condition -> !integrations.matches(player, condition)))) {
            return ClaimResult.REQUIREMENTS;
        }

        double price = kit.getPrice();
        if (!Double.isFinite(price) || price < 0 || price > 1_000_000_000) {
            return ClaimResult.PRICE_UNAVAILABLE;
        }
        if (price > 0) {
            if (starter || voucher || !modules.enabled(KitModule.ECONOMY) || (!kit.isOneTime() && kit.getCooldown() <= 0)) {
                return ClaimResult.PRICE_UNAVAILABLE;
            }
            EconomyResult quote = integrations.quote(player, price);
            if (quote != EconomyResult.OK) {
                return quote == EconomyResult.INSUFFICIENT ? ClaimResult.INSUFFICIENT_FUNDS : ClaimResult.PRICE_UNAVAILABLE;
            }
        }

        try {
            return reserveAndDeliver(player, kit, claimId, starter, voucher, price);
        } catch (PlayerDataService.ClaimLimitReached failure) {
            return ClaimResult.LIMIT_REACHED;
        } catch (RuntimeException failure) {
            plugin.getLogger().log(Level.WARNING, "Не удалось записать получение набора " + kit.getId(), failure);
            return ClaimResult.STORAGE_ERROR;
        }
    }

    private ClaimResult reserveAndDeliver(Player player, Kit kit, String claimId, boolean starter,
                                          boolean voucher, double price) {
        boolean enforce = starter || price > 0 || !player.hasPermission("kits.bypass.cooldown");
        int limit = starter ? 0 : kit.getClaimLimit();
        if (price > 0 && data.readClaim(player.getUniqueId(), pendingPaymentId(kit.getId())) != null) {
            return ClaimResult.PAYMENT_UNCERTAIN;
        }
        for (int attempt = 0; attempt < 3; attempt++) {
            Long previous = data.readClaim(player.getUniqueId(), claimId);
            if (previous != null && enforce && (starter || kit.isOneTime())) {
                return ClaimResult.ALREADY_CLAIMED;
            }
            if (previous != null && enforce && kit.getCooldown() > (System.currentTimeMillis() - previous) / 1000) {
                return ClaimResult.COOLDOWN;
            }

            KitClaim reservation = data.reserve(player.getUniqueId(), claimId, previous, limit);
            if (reservation == null) {
                continue;
            }

            if (price == 0) {
                if (voucher || starter) {
                    recovery.invalidate(player);
                    deliverRaw(player, kit);
                } else {
                    give(player, kit);
                }
                return ClaimResult.SUCCESS;
            }

            return deliverPaid(player, kit, reservation, previous, limit > 0, price);
        }

        return ClaimResult.STORAGE_ERROR;
    }

    private ClaimResult deliverPaid(Player player, Kit kit, KitClaim reservation, Long previous, boolean limited, double price) {
        KitClaim payment = data.reserve(player.getUniqueId(), pendingPaymentId(kit.getId()), null, 0);
        if (payment == null) {
            data.release(reservation, previous, limited);
            return ClaimResult.PAYMENT_UNCERTAIN;
        }

        try {
            EconomyResult result = integrations.debit(player, price);
            if (result == EconomyResult.OK) {
                recovery.invalidate(player);
                deliverRaw(player, kit);
                data.release(payment, null, false);
                return ClaimResult.SUCCESS;
            }
            if (result == EconomyResult.INSUFFICIENT || result == EconomyResult.UNAVAILABLE) {
                data.release(reservation, previous, limited);
                data.release(payment, null, false);
                return result == EconomyResult.INSUFFICIENT ? ClaimResult.INSUFFICIENT_FUNDS : ClaimResult.PRICE_UNAVAILABLE;
            }
        } catch (RuntimeException failure) {
            plugin.getLogger().log(Level.WARNING, "Ошибка после начала покупки набора " + kit.getId(), failure);
        }

        plugin.getLogger().warning("Требуется сверка Vault: набор " + kit.getId()
                + ", игрок " + player.getUniqueId() + ", попытка " + payment.getClaimedAt());
        return ClaimResult.PAYMENT_UNCERTAIN;
    }

    public boolean settlePayment(UUID player, String kitId) {
        return data.clearPending(player, pendingPaymentId(kitId));
    }

    private static String pendingPaymentId(String kitId) {
        return "@payment:" + kitId;
    }

    /** Выдаёт набор без проверок и без записи получения. Возвращает true, если что-то упало на землю. */
    public boolean give(Player player, Kit kit) {
        KitRecoveryModule.Snapshot snapshot = recovery.before(player, kit);
        boolean dropped = deliverRaw(player, kit);
        recovery.completed(player, snapshot, dropped);
        return dropped;
    }

    private boolean deliverRaw(Player player, Kit kit) {
        PlayerInventory inventory = player.getInventory();
        boolean dropped = false;

        for (Map.Entry<Integer, ItemStack> entry : kit.getItems().entrySet()) {
            ItemStack item = entry.getValue().clone();
            int slot = entry.getKey();

            if (config.isPreserveSlots() && slot >= 0 && slot <= 40) {
                ItemStack current = inventory.getItem(slot);
                if (current == null || current.getType() == Material.AIR) {
                    inventory.setItem(slot, item);
                    continue;
                }
            }

            for (ItemStack left : inventory.addItem(item).values()) {
                if (config.isDropOverflow()) {
                    player.getWorld().dropItem(player.getLocation(), left);
                    dropped = true;
                }
            }
        }

        for (String command : kit.getCommands()) {
            String line = command.trim();
            if (line.startsWith("/")) line = line.substring(1);
            if (line.isEmpty()) continue;
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(),
                    line.replace("<player>", player.getName()).replace("%player%", player.getName()));
        }
        return dropped;
    }

    private boolean fits(Player player, Kit kit) {
        PlayerInventory inventory = player.getInventory();
        Inventory simulation = Bukkit.createInventory(null, 36);
        simulation.setContents(Arrays.copyOf(inventory.getStorageContents(), 36));

        for (Map.Entry<Integer, ItemStack> entry : kit.getItems().entrySet()) {
            int slot = entry.getKey();
            if (config.isPreserveSlots() && slot >= 0 && slot <= 40) {
                ItemStack current = inventory.getItem(slot);
                if (current == null || current.getType() == Material.AIR) {
                    if (slot < 36) {
                        simulation.setItem(slot, entry.getValue().clone());
                    }
                    continue;
                }
            }
            if (!simulation.addItem(entry.getValue().clone()).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    public void resetCooldown(java.util.UUID player, String kitId) {
        data.reset(player, kitId);
    }
}
