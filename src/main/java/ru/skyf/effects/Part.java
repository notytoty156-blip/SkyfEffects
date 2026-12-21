package ru.skyf.effects;

import org.bukkit.Material;

public enum Part {
    HEAD("Над головой", Material.GOLDEN_HELMET),
    BACK("Туловище", Material.LEATHER_CHESTPLATE),
    FEET("Под ногами", Material.GOLDEN_BOOTS);

    public final String title;
    public final Material icon;

    Part(String title, Material icon) {
        this.title = title;
        this.icon = icon;
    }

    public String key() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }
}
