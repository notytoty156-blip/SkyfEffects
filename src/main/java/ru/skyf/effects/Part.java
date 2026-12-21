package ru.skyf.effects;

import org.bukkit.Material;

public enum Part {
    HEAD("Над головой", Material.GOLDEN_HELMET),
    BACK("За спиной", Material.ELYTRA),
    FEET("Под ногами", Material.GOLDEN_BOOTS),
    AURA("Вокруг тела", Material.NETHER_STAR);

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
