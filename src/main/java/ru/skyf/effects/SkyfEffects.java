package ru.skyf.effects;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.*;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

public final class SkyfEffects extends JavaPlugin implements Listener {

    private static final String TITLE = "<bold><black>Skyf<#FF8400>Vanilla";
    private static final Particle.DustOptions BLUE = new Particle.DustOptions(Color.fromRGB(0x2F80FF), 0.8f);
    private static final Particle.DustOptions[] RAINBOW_COLORS = {
            new Particle.DustOptions(Color.fromRGB(0xFF2D2D), 0.8f),
            new Particle.DustOptions(Color.fromRGB(0xFF8C00), 0.8f),
            new Particle.DustOptions(Color.fromRGB(0xFFE600), 0.8f),
            new Particle.DustOptions(Color.fromRGB(0x2ECC40), 0.8f),
            new Particle.DustOptions(Color.fromRGB(0x1E90FF), 0.8f),
            new Particle.DustOptions(Color.fromRGB(0x8E44FF), 0.8f)};
    private static final String MENU_PERMISSION = "skyfeffects.menu";
    private static final Particle.DustOptions CORE = new Particle.DustOptions(Color.fromRGB(0xFF3B30), 0.8f);
    private static final int[] CONTENT = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34, 37, 38, 39, 40, 41, 42, 43};
    // одно крыло: 1 - край, 2 - середина; левый столбец ближе к спине
    private static final String[] FEATHER_WING = {"......11.", "....11221", "..1122221", ".12222221",
            "122222211", "1222211..", ".12211...", ".121.....", "..1......"};
    private static final String[] DEMON_WING = {"......1..", ".....121.", "...11221.", "..1222221",
            ".12222221", "122222121", "121212.1.", "1.1.1....", "........."};

    private final Map<String, Effect> effects = new LinkedHashMap<>();
    private File dataFile;
    private YamlConfiguration data;
    private final Map<UUID, Location> lastPositions = new HashMap<>();
    private Vector motion = new Vector(); // смещение текущего игрока за один тик
    private boolean follow = true;
    private int period = 2;
    private int step;

    private static final class Menu implements InventoryHolder {
        final Map<Integer, Runnable> actions = new HashMap<>();
        Inventory inventory;
        @Override public Inventory getInventory() { return inventory; }
    }

    @Override
    public void onEnable() {
        if (!new File(getDataFolder(), "effects.yml").exists()) saveResource("effects.yml", false);
        dataFile = new File(getDataFolder(), "data.yml");
        data = YamlConfiguration.loadConfiguration(dataFile);
        getServer().getPluginManager().registerEvents(this, this);
        load();
    }

    @Override
    public void onDisable() {
        closeMenus();
    }

    private void closeMenus() {
        for (Player p : getServer().getOnlinePlayers()) {
            if (p.getOpenInventory().getTopInventory().getHolder() instanceof Menu) p.closeInventory();
        }
    }

    private void load() {
        getServer().getScheduler().cancelTasks(this);
        closeMenus();
        effects.clear();
        File file = new File(getDataFolder(), "effects.yml");
        YamlConfiguration config = YamlConfiguration.loadConfiguration(file);
        if (config.getInt("version") < 6) {
            // старый файл сохраняем рядом и кладём новый
            file.renameTo(new File(getDataFolder(), "effects-old.yml"));
            saveResource("effects.yml", true);
            config = YamlConfiguration.loadConfiguration(file);
        }
        ConfigurationSection all = config.getConfigurationSection("effects");
        if (all != null) {
            for (String id : all.getKeys(false)) {
                try {
                    ConfigurationSection s = all.getConfigurationSection(id);
                    Part part = Part.valueOf(s.getString("part", "head").toUpperCase(Locale.ROOT).replace("AURA", "BACK"));
                    Style style = Style.valueOf(s.getString("style", "cloud").toUpperCase(Locale.ROOT));
                    String spark = s.getString("spark");
                    Particle particle = spark == null ? null : Particle.valueOf(spark.toUpperCase(Locale.ROOT));
                    if (particle != null && particle.getDataType() != Void.class) {
                        throw new IllegalArgumentException("эта частица не поддерживается");
                    }
                    Material icon = Material.matchMaterial(s.getString("icon", "PAPER"));
                    effects.put(id, new Effect(id, part, style, s.getString("name", id),
                            icon == null ? Material.PAPER : icon, dust(s.getString("color", "#FFFFFF")),
                            dust(s.getString("color2", "#FF8400")), particle, s.getBoolean("locked")));
                } catch (RuntimeException e) {
                    getLogger().warning("Эффект " + id + " пропущен: " + e.getMessage());
                }
            }
        }
        period = Math.max(1, config.getInt("period-ticks", 2));
        follow = config.getBoolean("follow", true);
        getServer().getScheduler().runTaskTimer(this, this::draw, period, period);
    }

    private static Particle.DustOptions dust(String hex) {
        return new Particle.DustOptions(Color.fromRGB(Integer.parseInt(hex.substring(1), 16)), 0.8f);
    }

    // ---------- частицы ----------

    private void draw() {
        step++;
        for (Player player : getServer().getOnlinePlayers()) {
            if (player.isDead() || player.getGameMode() == GameMode.SPECTATOR
                    || player.isInvisible() || player.hasPotionEffect(PotionEffectType.INVISIBILITY)
                    || !player.hasPermission(MENU_PERMISSION)) continue;
            Location now = player.getLocation();
            Location last = lastPositions.put(player.getUniqueId(), now);
            motion = new Vector();
            if (last != null && last.getWorld() == now.getWorld()) {
                motion = now.toVector().subtract(last.toVector()).multiply(1.0 / period);
                if (motion.lengthSquared() > 4) motion = new Vector(); // телепорт
            }
            for (Part part : Part.values()) {
                Effect e = selected(player, part);
                if (e != null) animate(player, e);
            }
        }
    }

    private void animate(Player p, Effect e) {
        double t = step * 0.14;
        double top = p.getHeight();
        switch (e.style()) {
            case CLOUD -> {
                dot(p, e.main(), 0, top + 0.65, 0, 8, 0.3);
                dot(p, e.second(), 0, top + 0.72, 0, 5, 0.22);
                spark(p, e, 0, top + 0.5, 0, 2, 0.35);
            }
            case STORM -> {
                dot(p, e.main(), 0, top + 0.75, 0, 14, 0.35);
                dot(p, e.second(), 0, top + 0.85, 0, 8, 0.25);
                spark(p, e, 0, top + 0.6, 0, 3, 0.3);
                if (step % 15 == 0 && (!follow || motion.lengthSquared() < 0.0004)) {
                    for (int i = 0; i < 6; i++) {
                        show(p, Particle.ELECTRIC_SPARK, p.getLocation().add(i % 2 * 0.12, top + 0.7 - i * 0.12, 0), 2, 0.02, null);
                    }
                }
            }
            case HALO -> {
                circle(p, e.main(), 0.38, top + 0.35, 18, t);
                for (int i = 0; i < 4; i++) {
                    double a = -t + i * Math.PI / 2;
                    dot(p, e.second(), Math.cos(a) * 0.55, top + 0.35, Math.sin(a) * 0.55, 1, 0);
                }
                if (step % 4 == 0) spark(p, e, 0, top + 0.45, 0, 1, 0.3);
            }
            case CROWN -> {
                circle(p, e.main(), 0.36, top + 0.2, 20, t * 0.4);
                for (int i = 0; i < 5; i++) {
                    double a = t * 0.4 + Math.PI * 2 * i / 5;
                    double x = Math.cos(a) * 0.36, z = Math.sin(a) * 0.36;
                    dot(p, e.main(), x, top + 0.32, z, 1, 0);
                    dot(p, e.main(), x, top + 0.42, z, 1, 0);
                    dot(p, e.second(), x, top + 0.54, z, 1, 0);
                }
                if (step % 5 == 0) spark(p, e, 0, top + 0.6, 0, 2, 0.3);
            }
            case ORBIT -> {
                for (int i = 0; i < 3; i++) {
                    double a = t + Math.PI * 2 * i / 3;
                    for (int tail = 0; tail < 6; tail++) {
                        double b = a - tail * 0.12;
                        dot(p, tail < 3 ? e.main() : e.second(), Math.cos(b) * 0.65, top - 0.15, Math.sin(b) * 0.65,
                                tail < 2 ? 3 : 1, tail < 2 ? 0.03 : 0);
                    }
                    if (step % 6 == 0) spark(p, e, Math.cos(a) * 0.65, top - 0.1, Math.sin(a) * 0.65, 1, 0);
                }
            }
            case GALAXY -> {
                for (int arm = 0; arm < 4; arm++) {
                    for (int i = 1; i <= 7; i++) {
                        double a = t + Math.PI * 2 * arm / 4 + i * 0.45;
                        double r = i * 0.11;
                        dot(p, i < 4 ? e.main() : e.second(), Math.cos(a) * r, top + 0.7 - r * 0.2, Math.sin(a) * r, 1, 0);
                    }
                }
                if (step % 3 == 0) spark(p, e, 0, top + 0.7, 0, 1, 0.4);
            }
            case WINGS -> wings(p, e, FEATHER_WING);
            case DEMON -> wings(p, e, DEMON_WING);
            case HELIX -> {
                for (int i = 0; i < 2; i++) {
                    for (int tail = 0; tail < 5; tail++) {
                        double phase = (step - tail) * 0.3;
                        double a = phase + i * Math.PI;
                        double y = 0.1 + ((step - tail) % 24) / 12.0;
                        dot(p, tail < 2 ? e.main() : e.second(), Math.cos(a) * 0.7, y, Math.sin(a) * 0.7, 1, 0);
                    }
                    spark(p, e, Math.cos(step * 0.3 + i * Math.PI) * 0.7, 0.1 + (step % 24) / 12.0,
                            Math.sin(step * 0.3 + i * Math.PI) * 0.7, 1, 0);
                }
                circle(p, e.second(), 0.7, 0.1, 14, -t);
            }
            case VORTEX -> {
                for (int arm = 0; arm < 4; arm++) {
                    for (int i = 0; i < 24; i++) {
                        double r = 1.2 - i * 0.045;
                        double a = t + Math.PI * arm / 2 + i * 0.16;
                        dot(p, i < 10 ? e.second() : e.main(), Math.cos(a) * r, 0.08 + i * 0.018, Math.sin(a) * r, 1, 0);
                    }
                }
                circle(p, e.main(), 0.2, 0.55, 14, -t * 2);
                if (step % 3 == 0) spark(p, e, 0, 0.3, 0, 3, 0.4);
            }
            case RUNE -> {
                circle(p, e.main(), 1.15, 0.08, 36, t * 0.3);
                circle(p, e.main(), 0.55, 0.08, 16, -t * 0.3);
                for (int tri = 0; tri < 2; tri++) {
                    for (int side = 0; side < 3; side++) {
                        double a = -t * 0.3 + tri * Math.PI / 3 + side * Math.PI * 2 / 3;
                        double b = a + Math.PI * 2 / 3;
                        for (int i = 0; i < 6; i++) {
                            double f = i / 6.0;
                            dot(p, e.second(), (Math.cos(a) * (1 - f) + Math.cos(b) * f) * 1.05, 0.08,
                                    (Math.sin(a) * (1 - f) + Math.sin(b) * f) * 1.05, 1, 0);
                        }
                    }
                }
                if (step % 4 == 0) spark(p, e, 0, 0.3, 0, 3, 0.6);
            }
            case ATOM -> {
                dot(p, e.main(), 0, top + 0.65, 0, 12, 0.06);
                dot(p, CORE, 0, top + 0.65, 0, 10, 0.04);
                for (int k = 0; k < 3; k++) {
                    double turn = k * Math.PI / 3 + t * 0.15;
                    for (int i = 0; i < 12; i++) {
                        double a = Math.PI * 2 * i / 12 + (i == 0 ? 0 : t * 0.1);
                        atom(p, e.second(), a, turn, top + 0.65, 1);
                    }
                    atom(p, e.main(), t * 2 + k * 2, turn, top + 0.65, 5);
                }
            }
            case SOLAR -> {
                circle(p, e.main(), 0.42, top + 0.35, 48, t * 0.3);
                circle(p, e.second(), 0.36, top + 0.35, 40, -t * 0.3);
                circle(p, e.main(), 0.39, top + 0.38, 44, t * 0.3);
                if (step % 6 == 0) spark(p, e, 0, top + 0.4, 0, 1, 0.35);
            }
            case RAINBOW -> {
                double yaw = Math.toRadians(p.getBodyYaw());
                for (int band = 0; band < RAINBOW_COLORS.length; band++) {
                    double r = 0.75 - band * 0.07;
                    for (int i = 0; i <= 14; i++) {
                        double a = Math.PI * i / 14;
                        dot(p, RAINBOW_COLORS[band], Math.cos(yaw) * Math.cos(a) * r, top + 0.2 + Math.sin(a) * r,
                                Math.sin(yaw) * Math.cos(a) * r, 1, 0);
                    }
                }
                if (step % 4 == 0) spark(p, e, 0, top + 0.3, 0, 2, 0.7);
            }
            case PHOENIX -> {
                double flap = Math.sin(step * 0.25) * 0.15;
                for (int feather = 0; feather < 6; feather++) {
                    double angle = 1.15 - feather * 0.34 + flap;
                    double length = 1.5 - feather * 0.14;
                    for (int i = 1; i <= 8; i++) {
                        double f = i / 8.0;
                        behind(p, i < 5 ? e.main() : e.second(), Math.cos(angle) * length * f,
                                1.35 + Math.sin(angle) * length * f - f * f * 0.25, 0.3 + f * 0.25, true);
                    }
                }
                for (int i = 0; i < 9; i++) {
                    behind(p, i < 4 ? e.main() : e.second(), 0.05 + Math.sin(step * 0.3 + i * 0.6) * 0.12,
                            0.9 - i * 0.1, 0.35 + i * 0.07, true);
                }
                if (step % 3 == 0) spark(p, e, 0, 1.0, 0, 3, 0.7);
            }
            case BUTTERFLY -> {
                for (int i = 0; i < 24; i++) {
                    double a = Math.PI * 2 * i / 24;
                    behind(p, e.main(), 0.68 + Math.cos(a) * 0.55, 1.6 + Math.sin(a) * 0.32 + Math.cos(a) * 0.18, 0.3, true);
                    behind(p, e.main(), 0.5 + Math.cos(a) * 0.36, 0.85 + Math.sin(a) * 0.3 - Math.cos(a) * 0.12, 0.3, true);
                    if (i % 3 == 0) {
                        behind(p, e.second(), 0.75 + Math.cos(a) * 0.2, 1.65 + Math.sin(a) * 0.13, 0.3, true);
                        behind(p, e.second(), 0.52 + Math.cos(a) * 0.12, 0.83 + Math.sin(a) * 0.1, 0.3, true);
                    }
                }
            }
            case SWORDS -> {
                double bob = Math.sin(step * 0.15) * 0.06;
                for (int i = 0; i <= 36; i++) {
                    double f = i / 36.0;
                    double side = -0.75 + f * 1.5;
                    double y = 2.2 - f * 1.5 + bob;
                    Particle.DustOptions color = i < 10 ? e.second() : e.main();
                    behind(p, color, side, y, 0.35, false);
                    behind(p, color, side + 0.045, y + 0.045, 0.35, false);
                    behind(p, color, -side - 0.045, y + 0.045, 0.4, false);
                    behind(p, color, -side, y, 0.4, false);
                }
                for (double i = -2.5; i <= 2.5; i += 0.5) {
                    behind(p, e.second(), -0.42 + i * 0.07, 1.87 + i * 0.07 + bob, 0.35, false);
                    behind(p, e.second(), 0.42 - i * 0.07, 1.87 + i * 0.07 + bob, 0.4, false);
                }
                if (step % 5 == 0) spark(p, e, 0, 1.0, 0, 2, 0.6);
            }
            case SUNWHEEL -> {
                for (int i = 0; i < 24; i++) {
                    double a = t * 0.5 + Math.PI * 2 * i / 24;
                    behind(p, e.main(), Math.cos(a) * 0.65, 1.35 + Math.sin(a) * 0.65, 0.4, false);
                    if (i % 2 == 0) behind(p, e.second(), Math.cos(-a) * 0.3, 1.35 + Math.sin(-a) * 0.3, 0.4, false);
                }
                for (int ray = 0; ray < 8; ray++) {
                    double a = t * 0.5 + Math.PI * ray / 4;
                    for (int i = 1; i <= 3; i++) {
                        double r = 0.65 + i * (ray % 2 == 0 ? 0.17 : 0.09);
                        behind(p, ray % 2 == 0 ? e.main() : e.second(), Math.cos(a) * r, 1.35 + Math.sin(a) * r, 0.4, false);
                    }
                }
            }
            case BLOOM -> {
                for (int i = 0; i < 70; i++) {
                    double a = Math.PI * 2 * i / 70;
                    double r = 0.25 + Math.abs(Math.cos(a * 2.5)) * 1.0;
                    dot(p, e.main(), Math.cos(a + t * 0.2) * r, 0.08, Math.sin(a + t * 0.2) * r, 1, 0);
                }
                circle(p, e.second(), 0.2, 0.1, 10, -t);
                if (step % 3 == 0) spark(p, e, 0, 0.2, 0, 3, 0.8);
            }
            case PULSE -> {
                for (int k = 0; k < 3; k++) {
                    double f = ((step + k * 9) % 27) / 27.0;
                    double r = 0.2 + f * 1.5;
                    double y = 0.08 + Math.sin(f * Math.PI) * 0.25;
                    circle(p, e.main(), r, y, 64, 0);
                    circle(p, e.second(), r - 0.1, y - 0.04, 48, 0.05);
                }
            }
            case DRAGON -> {
                for (int i = 0; i < 24; i++) {
                    double a = t * 1.2 - i * 0.22;
                    double y = 1.1 + Math.sin(a * 1.5) * 0.65;
                    int size = i == 0 ? 14 : i < 8 ? 4 : i < 16 ? 2 : 1;
                    dot(p, i % 4 < 2 ? e.main() : e.second(), Math.cos(a), y, Math.sin(a), size, i == 0 ? 0.12 : 0.04);
                    if (i == 0) spark(p, e, Math.cos(a + 0.3), y, Math.sin(a + 0.3), 3, 0.08);
                }
            }
            case SPHERE -> {
                for (int m = 0; m < 3; m++) {
                    double turn = t * 0.4 + m * Math.PI / 3;
                    for (int i = 0; i < 20; i++) {
                        double a = Math.PI * 2 * i / 20;
                        dot(p, e.main(), Math.cos(turn) * Math.sin(a) * 1.15, 1.0 + Math.cos(a) * 1.15,
                                Math.sin(turn) * Math.sin(a) * 1.15, 1, 0);
                    }
                }
                circle(p, e.second(), 1.15, 1.0 + Math.sin(t) * 0.5, 24, -t);
            }
            case TORNADO -> {
                for (int arm = 0; arm < 3; arm++) {
                    for (int i = 0; i < 36; i++) {
                        double r = 0.25 + i * 0.027;
                        double a = t * 2.5 + i * 0.28 + Math.PI * 2 * arm / 3;
                        dot(p, arm == 0 ? e.second() : e.main(), Math.cos(a) * r, i * 0.065, Math.sin(a) * r, 1, 0);
                    }
                }
                if (step % 3 == 0) spark(p, e, 0, 0.2, 0, 3, 0.5);
            }
            case FIREFLIES -> {
                for (int i = 0; i < 9; i++) {
                    double a = t * (0.3 + i * 0.06) + i * 2.1;
                    double x = Math.cos(a) * (0.8 + i % 3 * 0.25);
                    double z = Math.sin(a * 1.3) * (0.8 + i % 2 * 0.35);
                    double y = 1.0 + Math.sin(a * 0.9 + i) * 0.9;
                    if ((step / 4 + i) % 5 != 0) dot(p, i % 2 == 0 ? e.main() : e.second(), x, y, z, 3, 0.03);
                    if ((step + i * 3) % 27 == 0) spark(p, e, x, y, z, 1, 0);
                }
            }
        }
    }

    private void atom(Player p, Particle.DustOptions color, double a, double turn, double height, int count) {
        double x = Math.cos(a) * 0.6, z = Math.sin(a) * 0.3, y = Math.sin(a) * 0.45;
        dot(p, color, x * Math.cos(turn) - z * Math.sin(turn), height + y,
                x * Math.sin(turn) + z * Math.cos(turn), count, count > 1 ? 0.04 : 0);
    }

    // точка за спиной: side - вбок от позвоночника, y - высота, depth - отступ назад
    private void behind(Player p, Particle.DustOptions color, double side, double y, double depth, boolean mirrored) {
        if (p.isGliding() || p.isSwimming() || p.isSleeping()) return;
        double yaw = Math.toRadians(p.getBodyYaw());
        double sin = Math.sin(yaw), cos = Math.cos(yaw);
        if (p.isSneaking()) y -= 0.25;
        for (int mirror = -1; mirror <= 1; mirror += 2) {
            double s = mirrored ? side * mirror : side;
            dot(p, color, -cos * s + sin * depth, y, -sin * s - cos * depth, 1, 0);
            if (!mirrored) break;
        }
    }

    private void wings(Player p, Effect e, String[] shape) {
        if (p.isGliding() || p.isSwimming() || p.isSleeping()) return;
        double yaw = Math.toRadians(p.getBodyYaw());
        double sin = Math.sin(yaw), cos = Math.cos(yaw);
        double flap = 0.3 + Math.sin(step * 0.25) * 0.3;
        double lower = p.isSneaking() ? 0.25 : 0;
        for (int row = 0; row < shape.length; row++) {
            for (int column = 0; column < shape[row].length(); column++) {
                char cell = shape[row].charAt(column);
                if (cell == '.') continue;
                double out = 0.18 + column * 0.14;
                double side = out * Math.cos(flap);
                double back = 0.3 + out * Math.sin(flap);
                double y = 1.95 - row * 0.14 - lower;
                for (int sub = 0; sub < 4; sub++) {
                    double side2 = side + (sub % 2) * 0.07 * Math.cos(flap);
                    double back2 = back + (sub % 2) * 0.07 * Math.sin(flap);
                    double y2 = y - (sub / 2) * 0.07;
                    for (int mirror = -1; mirror <= 1; mirror += 2) {
                        dot(p, cell == '1' ? e.main() : e.second(),
                                -cos * side2 * mirror + sin * back2, y2, -sin * side2 * mirror - cos * back2, 1, 0);
                    }
                }
            }
        }
        if (step % 4 == 0) spark(p, e, sin * 0.6, 1.3 - lower, -cos * 0.6, 3, 0.6);
    }

    private void circle(Player p, Particle.DustOptions color, double radius, double y, int points, double turn) {
        for (int i = 0; i < points; i++) {
            double a = turn + Math.PI * 2 * i / points;
            dot(p, color, Math.cos(a) * radius, y, Math.sin(a) * radius, 1, 0);
        }
    }

    private void dot(Player p, Particle.DustOptions color, double x, double y, double z, int count, double spread) {
        Location at = p.getLocation().add(x, y, z);
        if (!follow) {
            show(p, Particle.DUST, at, count, spread, color);
            return;
        }
        // TRAIL живёт заданное число тиков и летит вместе с игроком, поэтому не остаётся шлейфом позади
        at.add(motion);
        int life = period + 1;
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int i = 0; i < count; i++) {
            Location from = at.clone();
            if (spread > 0) from.add(random.nextGaussian() * spread, random.nextGaussian() * spread / 3,
                    random.nextGaussian() * spread);
            Location to = from.clone().add(motion.clone().multiply(life));
            show(p, Particle.TRAIL, from, 1, 0, new Particle.Trail(to, color.getColor(), life));
        }
    }

    private void spark(Player p, Effect e, double x, double y, double z, int count, double spread) {
        if (e.spark() != null && (!follow || motion.lengthSquared() < 0.0004)) show(p, e.spark(), p.getLocation().add(x, y, z), count, spread, null);
    }

    private void show(Player owner, Particle particle, Location at, int count, double spread, Object extra) {
        for (Player viewer : owner.getWorld().getPlayers()) {
            if (viewer.equals(owner)) {
                if (!showOwn(owner)) continue;
            } else if (!viewer.canSee(owner)) {
                continue;
            }
            if (viewer.getLocation().distanceSquared(at) > 32 * 32) continue;
            viewer.spawnParticle(particle, at, count, spread, spread / 3, spread, 0, extra);
        }
    }

    // ---------- данные игроков ----------

    private boolean showOwn(Player p) {
        return data.getBoolean(p.getUniqueId() + ".show-own", true);
    }

    private Effect selected(Player p, Part part) {
        String id = data.getString(p.getUniqueId() + ".selected." + part.key());
        Effect e = id == null ? null : effects.get(id);
        return e != null && e.part() == part && allowed(p, e) ? e : null;
    }

    private boolean allowed(Player p, Effect e) {
        return !e.locked() || data.getStringList(p.getUniqueId() + ".unlocked").contains(e.id())
                || p.hasPermission("skyfeffects.use." + e.id());
    }

    private void set(Player p, String key, Object value) {
        data.set(p.getUniqueId() + "." + key, value);
        try {
            data.save(dataFile);
        } catch (IOException ex) {
            getLogger().warning("Не удалось сохранить data.yml: " + ex.getMessage());
        }
    }

    // ---------- меню ----------

    private static Component text(String s) {
        return MiniMessage.miniMessage().deserialize(s).decoration(TextDecoration.ITALIC, false);
    }

    private static ItemStack item(Material material, String name, boolean glow, String... lore) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(text(name));
        meta.lore(Arrays.stream(lore).map(SkyfEffects::text).toList());
        meta.addItemFlags(ItemFlag.values());
        if (glow) meta.setEnchantmentGlintOverride(true);
        stack.setItemMeta(meta);
        return stack;
    }

    // голова со значком из ресурс-пака SkyfVanilla
    private static ItemStack head(String icon, String name, boolean glow, String... lore) {
        ItemStack stack = item(Material.PLAYER_HEAD, name, glow, lore);
        ItemMeta meta = stack.getItemMeta();
        meta.setItemModel(new NamespacedKey("skyfvanilla", icon));
        stack.setItemMeta(meta);
        return stack;
    }

    private Menu frame(String title) {
        Menu menu = new Menu();
        menu.inventory = getServer().createInventory(menu, 54, text(title));
        for (int slot = 0; slot < 54; slot++) {
            int row = slot / 9, column = slot % 9;
            if (row != 0 && row != 5 && column != 0 && column != 8) {
                menu.inventory.setItem(slot, item(Material.GRAY_STAINED_GLASS_PANE, " ", false));
                continue;
            }
            Material glass = (row + column) % 2 == 0 ? Material.BLACK_STAINED_GLASS_PANE : Material.ORANGE_STAINED_GLASS_PANE;
            menu.inventory.setItem(slot, item(glass, " ", false));
        }
        return menu;
    }

    private void button(Menu menu, int slot, ItemStack stack, Runnable action) {
        menu.inventory.setItem(slot, stack);
        if (action != null) menu.actions.put(slot, action);
    }

    private void openMain(Player p) {
        if (!p.hasPermission(MENU_PERMISSION)) {
            p.sendMessage(text("<#FF8400>Эффекты доступны только спонсорам сервера."));
            return;
        }
        Menu menu = frame(TITLE);
        button(menu, 4, head("info", "<bold><white>Skyf<#FF8400>Vanilla", false,
                "<gray>Эффекты из частиц для вашего персонажа.",
                "<gray>В каждом разделе можно выбрать по одному.",
                "<dark_gray>Открыть меню: /effects"), null);
        int column = 19;
        for (Part part : Part.values()) {
            Effect now = selected(p, part);
            String current = now == null ? "<red>ничего" : now.name();
            button(menu, column, head(part.key(), "<#FF8400><bold>" + part.title, now != null,
                    "<gray>Сейчас: " + current, "<yellow>Нажмите, чтобы выбрать"), () -> openPart(p, part, 0));
            button(menu, column + 9, head(now == null ? "off" : "on",
                    "<white>" + part.title + ": " + (now == null ? "<red>выключено" : "<green>включено"), false,
                    now == null ? "<gray>Эффект не выбран" : "<yellow>Нажмите, чтобы выключить"),
                    now == null ? null : () -> { set(p, "selected." + part.key(), null); openMain(p); });
            column += 2;
        }
        boolean own = showOwn(p);
        button(menu, 39, head(own ? "eye" : "eye_off",
                "<aqua>Мои эффекты: " + (own ? "<green>вижу" : "<red>скрыты"), false,
                "<gray>Скрывает частицы только для вас.", "<gray>Другие игроки их видят.",
                "<yellow>Нажмите, чтобы переключить"), () -> { set(p, "show-own", !own); openMain(p); });
        button(menu, 41, head("power", "<red>Выключить всё", false,
                "<gray>Убирает эффекты из всех разделов"), () -> { set(p, "selected", null); openMain(p); });
        button(menu, 49, head("off", "<red>Закрыть", false), p::closeInventory);
        p.openInventory(menu.inventory);
    }

    // ровные ряды по центру меню
    private static List<Integer> centered(int count) {
        List<Integer> slots = new ArrayList<>();
        if (count <= 0) return slots;
        int perRow = count > 20 ? 7 : 5;
        int rows = (count + perRow - 1) / perRow;
        int firstRow = 1 + (4 - rows) / 2;
        int left = count;
        for (int r = 0; r < rows; r++) {
            int inRow = (left + rows - r - 1) / (rows - r);
            left -= inRow;
            for (int offset = -inRow / 2; offset <= inRow / 2; offset++) {
                if (offset == 0 && inRow % 2 == 0) continue;
                slots.add((firstRow + r) * 9 + 4 + offset);
            }
        }
        return slots;
    }

    private void openPart(Player p, Part part, int page) {
        List<Effect> list = effects.values().stream().filter(e -> e.part() == part).toList();
        int pages = Math.max(1, (list.size() + CONTENT.length - 1) / CONTENT.length);
        Menu menu = frame(pages > 1 ? TITLE + " <dark_gray>" + (page + 1) + "/" + pages : TITLE);
        button(menu, 4, head(part.key(), "<#FF8400><bold>" + part.title, false, "<gray>Выберите один эффект"), null);
        Effect now = selected(p, part);
        int shown = Math.min(CONTENT.length, list.size() - page * CONTENT.length);
        List<Integer> slots = centered(shown);
        for (int i = 0; i < shown; i++) {
            Effect e = list.get(page * CONTENT.length + i);
            boolean open = allowed(p, e);
            boolean on = now != null && now.id().equals(e.id());
            String state = !open ? "<red>Заблокирован: награда за ивент"
                    : on ? "<green>Включён. Нажмите, чтобы выключить" : "<yellow>Нажмите, чтобы включить";
            button(menu, slots.get(i), head(open ? e.id() : "lock", e.name(), on, state),
                    !open ? null : () -> {
                        set(p, "selected." + part.key(), on ? null : e.id());
                        openPart(p, part, page);
                    });
        }
        button(menu, 45, head("back_arrow", "<yellow>Назад в меню", false), () -> openMain(p));
        if (page > 0) button(menu, 48, head("prev", "<yellow>Прошлая страница", false),
                () -> openPart(p, part, page - 1));
        button(menu, 49, head("power", "<red>Выключить эффект раздела", false),
                () -> { set(p, "selected." + part.key(), null); openPart(p, part, page); });
        if (page < pages - 1) button(menu, 50, head("next", "<yellow>Следующая страница", false),
                () -> openPart(p, part, page + 1));
        p.openInventory(menu.inventory);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof Menu menu)) return;
        event.setCancelled(true);
        Runnable action = menu.actions.get(event.getRawSlot());
        if (action == null || !(event.getWhoClicked() instanceof Player p) || !p.hasPermission(MENU_PERMISSION)) return;
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.0f);
        getServer().getScheduler().runTask(this, () -> {
            if (p.getOpenInventory().getTopInventory().getHolder() == menu) action.run();
        });
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Menu) event.setCancelled(true);
    }

    // ---------- команды ----------

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            if (sender instanceof Player p) openMain(p);
            return true;
        }
        if (!sender.hasPermission("skyfeffects.admin")) return true;
        if (args[0].equalsIgnoreCase("reload")) {
            load();
            sender.sendMessage("Эффекты перезагружены.");
            return true;
        }
        boolean grant = args[0].equalsIgnoreCase("grant");
        if (args.length != 3 || (!grant && !args[0].equalsIgnoreCase("revoke"))) {
            sender.sendMessage("/effects grant|revoke <ник> <эффект>  или  /effects reload");
            return true;
        }
        Player target = getServer().getPlayerExact(args[1]);
        if (target == null || !effects.containsKey(args[2])) {
            sender.sendMessage("Игрок не в сети или такого эффекта нет.");
            return true;
        }
        List<String> unlocked = new ArrayList<>(data.getStringList(target.getUniqueId() + ".unlocked"));
        unlocked.remove(args[2]);
        if (grant) unlocked.add(args[2]);
        set(target, "unlocked", unlocked);
        sender.sendMessage("Готово.");
        return true;
    }
}
