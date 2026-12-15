package com.ontadev.kits.module.token;

import com.ontadev.kits.model.ClaimResult;
import com.ontadev.kits.model.Kit;
import com.ontadev.kits.module.KitModule;
import com.ontadev.kits.module.ModuleSettings;
import com.ontadev.kits.service.KitActions;
import com.ontadev.kits.service.KitService;
import com.ontadev.kits.storage.ClaimLedger;
import com.ontadev.kits.storage.KitClaim;
import com.ontadev.kits.storage.KitClaimRepository;
import com.ontadev.libs.ioc.annotation.AutoListener;
import com.ontadev.libs.ioc.annotation.stereotype.Service;
import com.ontadev.libs.item.ItemModel;
import com.ontadev.libs.message.Message;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.util.UUID;
import java.util.logging.Level;

@Service
@AutoListener
public class KitTokenModule implements Listener {

    private static final String ISSUED = "kit-voucher-issued";
    private static final String REDEEMED = "kit-voucher-used";
    private static final String TOKEN_RECORD = "voucher";

    private final Plugin plugin;
    private final ModuleSettings modules;
    private final KitService kits;
    private final KitActions actions;
    private final ClaimLedger ledger;
    private final KitClaimRepository claims;
    private final NamespacedKey kitKey;
    private final NamespacedKey tokenKey;

    public KitTokenModule(Plugin plugin, ModuleSettings modules, KitService kits, KitActions actions,
                          ClaimLedger ledger, KitClaimRepository claims) {
        this.plugin = plugin;
        this.modules = modules;
        this.kits = kits;
        this.actions = actions;
        this.ledger = ledger;
        this.claims = claims;
        this.kitKey = new NamespacedKey(plugin, "voucher_kit");
        this.tokenKey = new NamespacedKey(plugin, "voucher_id");
    }

    public ItemStack issue(String kitId, Material material) {
        if (!modules.enabled(KitModule.TOKENS)) {
            throw new IllegalStateException("Модуль жетонов отключён.");
        }

        Kit kit = kits.get(kitId);
        if (kit == null || !kit.isEnabled() || kit.getPrice() != 0) {
            throw new IllegalArgumentException("Для жетона нужен включённый бесплатный набор.");
        }
        if (material != Material.PAPER && material != Material.SHULKER_BOX) {
            throw new IllegalArgumentException("Жетон можно оформить бумагой или шалкером.");
        }

        UUID tokenId = UUID.randomUUID();
        ItemStack stack = ItemModel.builder()
                .material(material)
                .name(new Message("<#F59E0B>Жетон набора: " + kit.getDisplayName()))
                .lore(new Message("<#CBD5E1>ПКМ, чтобы получить набор."))
                .build().toItemStack();
        ItemMeta meta = stack.getItemMeta();
        meta.getPersistentDataContainer().set(kitKey, PersistentDataType.STRING, kit.getId());
        meta.getPersistentDataContainer().set(tokenKey, PersistentDataType.STRING, tokenId.toString());
        stack.setItemMeta(meta);

        if (!ledger.reserve(record(ISSUED, tokenId, kit.getId()), null)) {
            throw new IllegalStateException("Не удалось зарегистрировать жетон.");
        }
        return stack;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onUse(PlayerInteractEvent event) {
        if ((event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK)
                || event.getHand() == null || event.getItem() == null) {
            return;
        }

        ItemMeta meta = event.getItem().getItemMeta();
        if (meta == null) {
            return;
        }

        String id = meta.getPersistentDataContainer().get(tokenKey, PersistentDataType.STRING);
        if (id == null) {
            return;
        }

        if (event.getAction() == Action.RIGHT_CLICK_BLOCK && event.useItemInHand() == Event.Result.DENY) {
            return;
        }

        event.setCancelled(true);
        Player player = event.getPlayer();
        if (!modules.enabled(KitModule.TOKENS)) {
            tell(player, "Жетоны наборов сейчас отключены.");
            return;
        }
        if (!player.hasPermission("kits.use")) {
            tell(player, "У вас нет права получать наборы.");
            return;
        }

        EquipmentSlot hand = event.getHand();
        if (!id.equals(tokenIdOf(heldItem(player, hand)))
                || (hand == EquipmentSlot.OFF_HAND && tokenIdOf(heldItem(player, EquipmentSlot.HAND)) != null)) {
            return;
        }

        UUID tokenId;
        try {
            tokenId = UUID.fromString(id);
        } catch (IllegalArgumentException invalidId) {
            tell(player, "Жетон недействителен.");
            return;
        }
        if (!tokenId.toString().equals(id)) {
            tell(player, "Жетон недействителен.");
            return;
        }

        String kitId = meta.getPersistentDataContainer().get(kitKey, PersistentDataType.STRING);
        try {
            redeem(player, hand, tokenId, kitId);
        } catch (RuntimeException failure) {
            plugin.getLogger().log(Level.WARNING, "Не удалось подтвердить выдачу по жетону " + id, failure);
            tell(player, "Не удалось подтвердить выдачу. Обратитесь к администратору.");
        }
    }

    private void redeem(Player player, EquipmentSlot hand, UUID tokenId, String kitId) {
        KitClaim issued = claims.findByKey(KitClaim.keyOf(ISSUED, tokenId, TOKEN_RECORD)).orElse(null);
        if (issued == null || !issued.getKitId().equals(kitId)) {
            tell(player, "Жетон недействителен.");
            return;
        }

        Kit kit = kits.get(kitId);
        if (kit == null || kit.getPrice() != 0) {
            tell(player, "Этот набор нельзя получить по жетону.");
            return;
        }

        KitClaim reservation = record(REDEEMED, tokenId, kitId);
        if (!ledger.reserve(reservation, null)) {
            tell(player, "Этот жетон уже использован или его выдача проверяется.");
            return;
        }

        ClaimResult result = actions.claimVoucher(player, kit);
        if (result == ClaimResult.SUCCESS) {
            removeToken(player, hand, tokenId);
        } else if (result != ClaimResult.STORAGE_ERROR && result != ClaimResult.PAYMENT_UNCERTAIN
                && !ledger.release(reservation, null)) {
            throw new IllegalStateException("Не удалось отменить резерв жетона.");
        }
    }

    private static KitClaim record(String scope, UUID token, String kitId) {
        KitClaim claim = new KitClaim(scope, token, kitId, System.currentTimeMillis());
        claim.setKey(KitClaim.keyOf(scope, token, TOKEN_RECORD));
        return claim;
    }

    private void removeToken(Player player, EquipmentSlot hand, UUID tokenId) {
        ItemStack stack = heldItem(player, hand);
        if (!tokenId.toString().equals(tokenIdOf(stack))) {
            return;
        }

        if (stack.getAmount() > 1) {
            stack.setAmount(stack.getAmount() - 1);
        } else if (hand == EquipmentSlot.OFF_HAND) {
            player.getInventory().setItemInOffHand(null);
        } else {
            player.getInventory().setItemInMainHand(null);
        }
    }

    private static ItemStack heldItem(Player player, EquipmentSlot hand) {
        return hand == EquipmentSlot.OFF_HAND
                ? player.getInventory().getItemInOffHand() : player.getInventory().getItemInMainHand();
    }

    private String tokenIdOf(ItemStack stack) {
        ItemMeta meta = stack == null ? null : stack.getItemMeta();
        return meta == null ? null : meta.getPersistentDataContainer().get(tokenKey, PersistentDataType.STRING);
    }

    private static void tell(Player player, String text) {
        new Message("<#CBD5E1>" + text).send(player);
    }
}
