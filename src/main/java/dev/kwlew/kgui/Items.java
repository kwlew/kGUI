package dev.kwlew.kgui;

import java.util.List;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

public final class Items {
    private Items() {}

    public static ItemStack named(Material material, Component name, Component... lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) throw new IllegalArgumentException("No item metadata for " + material);
        meta.displayName(name);
        if (lore.length > 0) meta.lore(List.of(lore));
        item.setItemMeta(meta);
        return item;
    }

    /** Looks up a newer material without linking to a constant absent on older servers. */
    public static Material material(String name, Material fallback) {
        Material found = Material.matchMaterial(name);
        return found != null && found.isItem() ? found : java.util.Objects.requireNonNull(fallback);
    }
}
