package github.io.vv1sion.exProtect.snapshot;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.ItemFrame;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

public record HolderRef(UUID entity, EquipmentSlot slot) {

    public static byte[] frame(ItemFrame frame) {
        return frame.getUniqueId().toString().getBytes(StandardCharsets.UTF_8);
    }

    public static byte[] armorStand(ArmorStand stand, EquipmentSlot slot) {
        return (stand.getUniqueId() + "|" + slot.name()).getBytes(StandardCharsets.UTF_8);
    }

    public static HolderRef decode(byte[] bytes) {
        if (bytes == null) {
            return null;
        }
        try {
            var parts = new String(bytes, StandardCharsets.UTF_8).split("\\|", 2);
            return new HolderRef(UUID.fromString(parts[0]), parts.length > 1 ? EquipmentSlot.valueOf(parts[1]) : null);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    public boolean put(ItemStack item, boolean insert) {
        var target = Bukkit.getEntity(entity);
        if (target instanceof ItemFrame frame) {
            var current = frame.getItem();
            if (insert) {
                if (!current.isEmpty()) {
                    return false;
                }
                frame.setItem(item, false);
                return true;
            }
            if (!current.isSimilar(item)) {
                return false;
            }
            frame.setItem(ItemStack.empty(), false);
            return true;
        }
        if (target instanceof ArmorStand stand && slot != null) {
            var equipment = stand.getEquipment();
            var current = equipment.getItem(slot);
            if (insert) {
                if (!current.isEmpty()) {
                    return false;
                }
                equipment.setItem(slot, item);
                return true;
            }
            if (!current.isSimilar(item)) {
                return false;
            }
            equipment.setItem(slot, ItemStack.empty());
            return true;
        }
        return false;
    }
}
