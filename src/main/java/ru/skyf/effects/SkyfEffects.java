package ru.skyf.effects;

import java.io.File;
import java.io.IOException;
import java.util.*;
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

public final class SkyfEffects extends JavaPlugin implements Listener {

    private static final String TITLE = "<shadow:black><bold><white>Skyf<#FF8400>Vanilla</bold></shadow>";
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
        if (config.getInt("version") < 3) {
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
                    Part part = Part.valueOf(s.getString("part", "head").toUpperCase(Locale.ROOT));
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
        long period = Math.max(1, config.getLong("period-ticks", 3));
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
                    || player.isInvisible() || player.hasPotionEffect(PotionEffectType.INVISIBILITY)) continue;
            for (Part part : Part.values()) {
                Effect e = selected(player, part);
                if (e != null) animate(player, e);
            }
        }
    }

    private void animate(Player p, Effect e) {
        double t = step * 0.2;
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
                if (step % 15 == 0) {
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
                    double x = Math.cos(a) * 0.65, z = Math.sin(a) * 0.65;
                    double y = top + 0.15 + Math.sin(a * 2) * 0.2;
                    dot(p, e.main(), x, y, z, 1, 0);
                    dot(p, e.second(), Math.cos(a - 0.3) * 0.65, y, Math.sin(a - 0.3) * 0.65, 1, 0);
                    if (step % 5 == 0) spark(p, e, x, y + 0.1, z, 1, 0);
                }
            }
            case GALAXY -> {
                for (int arm = 0; arm < 3; arm++) {
                    for (int i = 1; i <= 7; i++) {
                        double a = t + Math.PI * 2 * arm / 3 + i * 0.45;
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
                    for (int i = 0; i < 7; i++) {
                        double r = 1.1 - i * 0.13;
                        double a = t + Math.PI * arm / 2 + i * 0.5;
                        dot(p, i < 3 ? e.second() : e.main(), Math.cos(a) * r, 0.08 + i * 0.05, Math.sin(a) * r, 1, 0);
                    }
                }
                if (step % 3 == 0) spark(p, e, 0, 0.2, 0, 2, 0.4);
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
                for (int mirror = -1; mirror <= 1; mirror += 2) {
                    dot(p, cell == '1' ? e.main() : e.second(),
                            -cos * side * mirror + sin * back, y, -sin * side * mirror - cos * back, 1, 0);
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
        show(p, Particle.DUST, p.getLocation().add(x, y, z), count, spread, color);
    }

    private void spark(Player p, Effect e, double x, double y, double z, int count, double spread) {
        if (e.spark() != null) show(p, e.spark(), p.getLocation().add(x, y, z), count, spread, null);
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

    private Menu frame(String title) {
        Menu menu = new Menu();
        menu.inventory = getServer().createInventory(menu, 54, text(title));
        for (int slot = 0; slot < 54; slot++) {
            int row = slot / 9, column = slot % 9;
            if (row != 0 && row != 5 && column != 0 && column != 8) continue;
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
        Menu menu = frame(TITLE);
        button(menu, 4, item(Material.BOOK, "<bold><white>Skyf<#FF8400>Vanilla", true,
                "<gray>Эффекты из частиц для вашего персонажа.",
                "<gray>В каждом разделе можно выбрать по одному.",
                "<gray>Эффекты с замком выдаются за ивенты.",
                "<dark_gray>Открыть меню: /effects"), null);
        int column = 20;
        for (Part part : Part.values()) {
            Effect now = selected(p, part);
            String current = now == null ? "<red>ничего" : now.name();
            button(menu, column, item(part.icon, "<#FF8400><bold>" + part.title, now != null,
                    "<gray>Сейчас: " + current, "<yellow>Нажмите, чтобы выбрать"), () -> openPart(p, part, 0));
            button(menu, column + 9, item(now == null ? Material.GRAY_DYE : Material.LIME_DYE,
                    "<white>" + part.title + ": " + (now == null ? "<red>выключено" : "<green>включено"), false,
                    now == null ? "<gray>Эффект не выбран" : "<yellow>Нажмите, чтобы выключить"),
                    now == null ? null : () -> { set(p, "selected." + part.key(), null); openMain(p); });
            column += 2;
        }
        boolean own = showOwn(p);
        button(menu, 39, item(own ? Material.ENDER_EYE : Material.ENDER_PEARL,
                "<aqua>Мои эффекты: " + (own ? "<green>вижу" : "<red>скрыты"), false,
                "<gray>Скрывает частицы только для вас.", "<gray>Другие игроки их видят.",
                "<yellow>Нажмите, чтобы переключить"), () -> { set(p, "show-own", !own); openMain(p); });
        button(menu, 41, item(Material.MILK_BUCKET, "<red>Выключить всё", false,
                "<gray>Убирает эффекты из всех разделов"), () -> { set(p, "selected", null); openMain(p); });
        button(menu, 49, item(Material.BARRIER, "<red>Закрыть", false), p::closeInventory);
        p.openInventory(menu.inventory);
    }

    private void openPart(Player p, Part part, int page) {
        List<Effect> list = effects.values().stream().filter(e -> e.part() == part).toList();
        int pages = Math.max(1, (list.size() + CONTENT.length - 1) / CONTENT.length);
        Menu menu = frame(TITLE + " <dark_gray>" + (page + 1) + "/" + pages);
        button(menu, 4, item(part.icon, "<#FF8400><bold>" + part.title, false, "<gray>Выберите один эффект"), null);
        Effect now = selected(p, part);
        for (int i = 0; i < CONTENT.length && page * CONTENT.length + i < list.size(); i++) {
            Effect e = list.get(page * CONTENT.length + i);
            boolean open = allowed(p, e);
            boolean on = now != null && now.id().equals(e.id());
            String state = !open ? "<red>Заблокирован: награда за ивент"
                    : on ? "<green>Включён. Нажмите, чтобы выключить" : "<yellow>Нажмите, чтобы включить";
            button(menu, CONTENT[i], item(open ? e.icon() : Material.IRON_BARS, e.name(), on, state),
                    !open ? null : () -> {
                        set(p, "selected." + part.key(), on ? null : e.id());
                        openPart(p, part, page);
                    });
        }
        button(menu, 45, item(Material.ARROW, "<yellow>Назад в меню", false), () -> openMain(p));
        if (page > 0) button(menu, 48, item(Material.SPECTRAL_ARROW, "<yellow>Прошлая страница", false),
                () -> openPart(p, part, page - 1));
        button(menu, 49, item(Material.MILK_BUCKET, "<red>Выключить эффект раздела", false),
                () -> { set(p, "selected." + part.key(), null); openPart(p, part, page); });
        if (page < pages - 1) button(menu, 50, item(Material.SPECTRAL_ARROW, "<yellow>Следующая страница", false),
                () -> openPart(p, part, page + 1));
        p.openInventory(menu.inventory);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof Menu menu)) return;
        event.setCancelled(true);
        Runnable action = menu.actions.get(event.getRawSlot());
        if (action == null || !(event.getWhoClicked() instanceof Player p)) return;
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
