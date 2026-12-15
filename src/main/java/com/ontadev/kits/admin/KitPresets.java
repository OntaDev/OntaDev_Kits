package com.ontadev.kits.admin;

import com.ontadev.kits.model.Kit;
import com.ontadev.kits.service.KitService;
import com.ontadev.libs.ioc.annotation.stereotype.Service;
import lombok.RequiredArgsConstructor;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

import java.io.IOException;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class KitPresets {

    private final KitService kits;

    public int install() throws IOException {
        int installed = 0;
        for (Kit kit : List.of(
                preset("starter", "Стартовый", Material.STONE_SWORD, 0, true, "", "Базовые",
                        Map.of(0, new ItemStack(Material.STONE_SWORD), 1, new ItemStack(Material.BREAD, 12))),
                preset("daily", "Ежедневный", Material.BREAD, 86400, false, "", "Базовые",
                        Map.of(0, new ItemStack(Material.BREAD, 16), 1, new ItemStack(Material.COAL, 8))),
                preset("vip", "VIP", Material.IRON_PICKAXE, 86400, false, "kits.kit.vip", "Привилегии",
                        Map.of(0, new ItemStack(Material.IRON_PICKAXE), 1, new ItemStack(Material.COOKED_BEEF, 16))))) {
            if (kits.installNew(kit)) {
                installed++;
            }
        }
        return installed;
    }

    private static Kit preset(String id, String name, Material icon, long cooldown, boolean oneTime,
                              String permission, String group, Map<Integer, ItemStack> items) {
        Kit kit = new Kit(id);
        kit.setDisplayName("<#34D399>" + name);
        kit.setIcon(icon);
        kit.setCooldown(cooldown);
        kit.setOneTime(oneTime);
        kit.setPermission(permission);
        kit.setGroup(group);
        kit.setItems(items);
        return kit;
    }
}
