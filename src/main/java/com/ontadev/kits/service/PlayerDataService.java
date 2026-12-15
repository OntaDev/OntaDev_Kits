// OntaDev_Kits Plugin
// Авторские права (c) 2026 OntaDev
// Лицензия: MIT

package com.ontadev.kits.service;

import com.ontadev.kits.config.Config;
import com.ontadev.kits.storage.ClaimLedger;
import com.ontadev.kits.storage.KitClaim;
import com.ontadev.kits.storage.KitClaimRepository;
import com.ontadev.libs.ioc.annotation.AutoListener;
import com.ontadev.libs.ioc.annotation.lifecycle.Shutdown;
import com.ontadev.libs.ioc.annotation.stereotype.Service;
import org.bukkit.Bukkit;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.plugin.Plugin;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Меню читает историю выдач из кэша. Сбросы и синхронизация с БД идут в одной очереди,
 * а при выдаче запись в БД обновляется атомарно.
 */
@Service
@AutoListener
public class PlayerDataService implements Listener {

    private final Plugin plugin;
    private final KitClaimRepository repository;
    private final ClaimLedger ledger;
    private final String scope;
    private final boolean global;
    private final Map<UUID, Map<String, Long>> claims = new ConcurrentHashMap<>();
    private final ExecutorService writer = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "ontadev-kits-db");
        thread.setDaemon(true);
        return thread;
    });

    public PlayerDataService(Plugin plugin, Config config, KitClaimRepository repository, ClaimLedger ledger) {
        this.plugin = plugin;
        this.repository = repository;
        this.ledger = ledger;
        this.scope = config.getStorage().scope();
        this.global = config.getStorage().isGlobal();

        plugin.getLogger().info("Хранилище наборов: " + scope);
        applySnapshot(repository.findAll(scope), 0);

        int period = config.getStorage().getSyncSeconds();
        if (global && period > 0) {
            long ticks = period * 20L;
            Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, () -> async(this::syncAll), ticks, ticks);
        }
    }

    public Long lastClaim(UUID player, String kitId) {
        Map<String, Long> map = claims.get(player);
        return map == null ? null : map.get(kitId);
    }

    public Long readClaim(UUID player, String kitId) {
        KitClaim row = repository.findByKey(KitClaim.keyOf(scope, player, kitId)).orElse(null);
        Long claimedAt = row == null ? null : row.getClaimedAt();

        if (claimedAt != null) {
            claims.computeIfAbsent(player, uuid -> new ConcurrentHashMap<>()).put(kitId, claimedAt);
        } else {
            Map<String, Long> kits = claims.get(player);
            if (kits != null) {
                kits.remove(kitId);
            }
        }
        return claimedAt;
    }

    public KitClaim reserve(UUID player, String kitId, Long previous, int limit) {
        long now = System.currentTimeMillis();
        long next = previous == null ? now : Math.max(now, previous + 1);
        KitClaim row = new KitClaim(scope, player, kitId, next);

        if (limit > 0) {
            ClaimLedger.Outcome outcome = ledger.reserveLimited(row, previous, limit);
            if (outcome == ClaimLedger.Outcome.LIMIT) {
                throw new ClaimLimitReached();
            }
            if (outcome == ClaimLedger.Outcome.CONFLICT) {
                return null;
            }
        } else if (!ledger.reserve(row, previous)) {
            return null;
        }
        claims.computeIfAbsent(player, uuid -> new ConcurrentHashMap<>()).put(kitId, next);
        return row;
    }

    public void release(KitClaim reservation, Long previous, boolean limited) {
        ledger.release(reservation, previous, limited);
        readClaim(reservation.getPlayerUuid(), reservation.getKitId());
    }

    public boolean clearPending(UUID player, String id) {
        Long started = readClaim(player, id);
        if (started == null) {
            return false;
        }
        KitClaim pending = new KitClaim(scope, player, id, started);
        boolean cleared = ledger.release(pending, null);
        readClaim(player, id);
        return cleared;
    }

    public void importClaim(UUID player, String kitId, long timestamp) {
        if (timestamp <= 0) {
            return;
        }

        KitClaim row = new KitClaim(scope, player, kitId, timestamp);
        if (ledger.reserve(row, null)) {
            claims.computeIfAbsent(player, key -> new ConcurrentHashMap<>()).merge(kitId, timestamp, Math::max);
        }
    }

    public void reset(UUID player, String kitId) {
        if (kitId == null) {
            claims.remove(player);
            async(() -> repository.deleteByPlayer(scope, player.toString()));
            return;
        }

        Map<String, Long> map = claims.get(player);
        if (map != null) map.remove(kitId);
        async(() -> {
            repository.deleteByKey(KitClaim.keyOf(scope, player, kitId));
            repository.deleteByKey(KitClaim.keyOf(scope, player, ClaimLedger.counterKitId(kitId)));
        });
    }

    public void forgetKit(String kitId) {
        claims.values().forEach(map -> map.remove(kitId));
        async(() -> {
            repository.deleteByKit(scope, kitId);
            repository.deleteByKit(scope, ClaimLedger.counterKitId(kitId));
        });
    }

    /** В режиме GLOBAL загружаем историю выдач до входа игрока. */
    @EventHandler
    public void onPreLogin(AsyncPlayerPreLoginEvent event) {
        if (!global) return;
        try {
            UUID uuid = event.getUniqueId();
            List<KitClaim> rows = repository.findByPlayer(scope, uuid.toString());
            Map<String, Long> fresh = new ConcurrentHashMap<>();
            for (KitClaim row : rows) {
                if (row.getKitId() != null && row.getClaimedAt() != null) {
                    fresh.put(row.getKitId(), row.getClaimedAt());
                }
            }
            claims.put(uuid, fresh);
        } catch (Exception e) {
            plugin.getLogger().warning("Не удалось загрузить данные игрока: " + e.getMessage());
        }
    }

    private void syncAll() {
        long startedAt = System.currentTimeMillis();
        try {
            applySnapshot(repository.findAll(scope), startedAt);
        } catch (Exception e) {
            plugin.getLogger().warning("Не удалось синхронизировать данные с БД: " + e.getMessage());
        }
    }

    /** При обновлении кэша сохраняет локальные записи с отметкой времени от {@code keepAfter}, если порог задан. */
    private void applySnapshot(List<KitClaim> rows, long keepAfter) {
        Map<UUID, Map<String, Long>> fresh = new HashMap<>();
        for (KitClaim row : rows) {
            if (row.getPlayerUuid() == null || row.getKitId() == null || row.getClaimedAt() == null) continue;
            fresh.computeIfAbsent(row.getPlayerUuid(), k -> new HashMap<>()).put(row.getKitId(), row.getClaimedAt());
        }

        claims.forEach((uuid, map) -> map.forEach((kitId, time) -> {
            if (time >= keepAfter && keepAfter > 0) {
                fresh.computeIfAbsent(uuid, k -> new HashMap<>()).merge(kitId, time, Math::max);
            }
        }));

        fresh.forEach((uuid, map) -> claims.put(uuid, new ConcurrentHashMap<>(map)));
        claims.keySet().removeIf(uuid -> !fresh.containsKey(uuid));
    }

    private void async(Runnable task) {
        writer.execute(() -> {
            try {
                task.run();
            } catch (Exception e) {
                plugin.getLogger().severe("Ошибка работы с БД: " + e.getMessage());
            }
        });
    }

    public static final class ClaimLimitReached extends RuntimeException {
    }

    @Shutdown
    public void shutdown() {
        writer.shutdown();
        try {
            if (!writer.awaitTermination(10, TimeUnit.SECONDS)) {
                plugin.getLogger().warning("Не все записи в БД успели завершиться");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
