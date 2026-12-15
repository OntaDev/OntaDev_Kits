package com.ontadev.kits.module.integration;

import com.ontadev.libs.ioc.annotation.stereotype.Service;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.lang.reflect.InvocationTargetException;
import java.util.logging.Level;

@Service
public class KitIntegrations {

    public enum EconomyResult {
        OK, INSUFFICIENT, UNAVAILABLE, FAILED
    }

    private final Plugin plugin;

    public KitIntegrations(Plugin plugin) {
        this.plugin = plugin;
    }

    public EconomyResult quote(Player player, double amount) {
        return economy(player, amount, "has");
    }

    public EconomyResult debit(Player player, double amount) {
        return economy(player, amount, "withdrawPlayer");
    }

    public EconomyResult credit(Player player, double amount) {
        return economy(player, amount, "depositPlayer");
    }

    public boolean matches(Player player, String expression) {
        Plugin papi = enabledPlugin("PlaceholderAPI");
        if (papi == null) {
            return false;
        }

        return PlaceholderCondition.matches(expression, placeholder -> resolvePlaceholder(papi, player, placeholder));
    }

    private String resolvePlaceholder(Plugin papi, Player player, String placeholder) {
        try {
            Class<?> api = hookClass(papi, "me.clip.placeholderapi.PlaceholderAPI");
            return (String) api.getMethod("setPlaceholders", OfflinePlayer.class, String.class)
                    .invoke(null, player, placeholder);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException failure) {
            plugin.getLogger().log(Level.FINE, "Не удалось получить значение PlaceholderAPI.", failure);
            return null;
        }
    }

    private EconomyResult economy(Player player, double amount, String action) {
        if (!Double.isFinite(amount) || amount < 0) {
            return EconomyResult.FAILED;
        }
        if (amount == 0) {
            return EconomyResult.OK;
        }

        Plugin vault = enabledPlugin("Vault");
        if (vault == null) {
            return EconomyResult.UNAVAILABLE;
        }

        try {
            Class<?> economy = hookClass(vault, "net.milkbowl.vault.economy.Economy");
            Object provider = plugin.getServer().getServicesManager().load(economy);
            if (provider == null || !Boolean.TRUE.equals(economy.getMethod("isEnabled").invoke(provider))) {
                return EconomyResult.UNAVAILABLE;
            }

            Method operation = economy.getMethod(action, OfflinePlayer.class, double.class);
            Method success = "has".equals(action) ? null
                    : operation.getReturnType().getMethod("transactionSuccess");
            Object result = operation.invoke(provider, player, amount);
            if (success == null) {
                return Boolean.TRUE.equals(result) ? EconomyResult.OK : EconomyResult.INSUFFICIENT;
            }
            return result != null && Boolean.TRUE.equals(success.invoke(result))
                    ? EconomyResult.OK : EconomyResult.FAILED;
        } catch (InvocationTargetException failure) {
            plugin.getLogger().log(Level.WARNING, "Ошибка провайдера экономики Vault: " + action, failure.getCause());
            return EconomyResult.FAILED;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException failure) {
            plugin.getLogger().log(Level.FINE, "Не удалось использовать экономику Vault: " + action, failure);
            return EconomyResult.UNAVAILABLE;
        }
    }

    private Plugin enabledPlugin(String name) {
        Plugin dependency = plugin.getServer().getPluginManager().getPlugin(name);
        return dependency != null && dependency.isEnabled() ? dependency : null;
    }

    private static Class<?> hookClass(Plugin dependency, String name) throws ClassNotFoundException {
        return Class.forName(name, false, dependency.getClass().getClassLoader());
    }
}
