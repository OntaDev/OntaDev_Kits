package com.ontadev.kits.module;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.bukkit.Material;

@Getter
@RequiredArgsConstructor
public enum KitModule {
    STARTER("starter", "Набор при первом входе", Material.WOODEN_SWORD),
    ECONOMY("economy", "Цены через Vault", Material.GOLD_INGOT),
    CONDITIONS("conditions", "Условия выдачи", Material.COMPARATOR),
    TOKENS("tokens", "Жетоны и коробки", Material.SHULKER_BOX),
    RECOVERY("recovery", "Журнал восстановления", Material.CHEST_MINECART);

    private final String key;
    private final String title;
    private final Material icon;
}
