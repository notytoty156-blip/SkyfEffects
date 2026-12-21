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

    private static final int[] CONTENT = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34, 37, 38, 39, 40, 41, 42, 43};
    // точки одного крыла: в сторону от спины и высота
    private static final double[][] WING = {{0.2, 1.2}, {0.4, 1.4}, {0.6, 1.55}, {0.8, 1.7}, {1.0, 1.75},
            {1.0, 1.5}, {0.85, 1.3}, {0.65, 1.2}, {0.75, 1.0}, {0.55, 0.95}, {0.45, 0.7}, {0.25, 0.9}};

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
        YamlConfiguration config = YamlConfiguration.loadConfiguration(new File(getDataFolder(), "effects.yml"));
        ConfigurationSection all = config.getConfigurationSection("effects");
        if (all != null) {
            for (String id : all.getKeys(false)) {
                try {
                    ConfigurationSection s = all.getConfigurationSection(id);
                    Part part = Part.valueOf(s.getString("part", "head").toUpperCase(Locale.ROOT));
                    Particle particle = Particle.valueOf(s.getString("particle", "").toUpperCase(Locale.ROOT));
                    Object extra = null;
                    if (particle.getDataType() == Particle.DustOptions.class) {
                        int rgb = Integer.parseInt(s.getString("color", "#FFFFFF").substring(1), 16);
                        extra = new Particle.DustOptions(Color.fromRGB(rgb), 1.0f);
                    } else if (particle.getDataType() != Void.class) {
                        throw new IllegalArgumentException("эта частица не поддерживается");
                    }
                    Material icon = Material.matchMaterial(s.getString("icon", "PAPER"));
                    effects.put(id, new Effect(id, part, s.getString("name", id), icon == null ? Material.PAPER : icon,
                            particle, extra, s.getInt("count", 3), s.getBoolean("locked")));
                } catch (RuntimeException e) {
                    getLogger().warning("Эффект " + id + " пропущен: " + e.getMessage());
                }
            }
        }
        long period = Math.max(1, config.getLong("period-ticks", 4));
        getServer().getScheduler().runTaskTimer(this, this::draw, period, period);
    }

    // ---------- частицы ----------

    private void draw() {
        step++;
        for (Player player : getServer().getOnlinePlayers()) {
            if (player.isDead() || player.getGameMode() == GameMode.SPECTATOR
                    || player.isInvisible() || player.hasPotionEffect(PotionEffectType.INVISIBILITY)) continue;
            for (Part part : Part.values()) {
                Effect e = selected(player, part);
                if (e == null) continue;
                switch (part) {
                    case HEAD -> spawn(player, e, player.getLocation().add(0, player.getHeight() + 0.6, 0), e.count(), 0.35);
                    case BACK -> drawWings(player, e);
                    case FEET -> drawRing(player, e);
                }
            }
        }
    }

    private void drawWings(Player player, Effect e) {
        if (player.isGliding() || player.isSwimming() || player.isSleeping()) return;
        double yaw = Math.toRadians(player.getBodyYaw());
        double sin = Math.sin(yaw), cos = Math.cos(yaw);
        double lower = player.isSneaking() ? 0.25 : 0;
        for (double[] point : WING) {
            for (int side = -1; side <= 1; side += 2) {
                double x = -cos * point[0] * side + sin * 0.35;
                double z = -sin * point[0] * side - cos * 0.35;
                spawn(player, e, player.getLocation().add(x, point[1] - lower, z), 1, 0);
            }
        }
    }

    private void drawRing(Player player, Effect e) {
        for (int i = 0; i < 8; i++) {
            double angle = Math.PI * 2 * i / 8 + step * 0.25;
            spawn(player, e, player.getLocation().add(Math.cos(angle) * 0.75, 0.12, Math.sin(angle) * 0.75), 1, 0);
        }
    }

    private void spawn(Player owner, Effect e, Location at, int count, double spread) {
        for (Player viewer : owner.getWorld().getPlayers()) {
            if (viewer.equals(owner)) {
                if (!showOwn(owner)) continue;
            } else if (!viewer.canSee(owner)) {
                continue;
            }
            if (viewer.getLocation().distanceSquared(at) > 32 * 32) continue;
            viewer.spawnParticle(e.particle(), at, count, spread, spread / 3, spread, 0, e.data());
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
            Material glass = (row + column) % 2 == 0 ? Material.PURPLE_STAINED_GLASS_PANE : Material.MAGENTA_STAINED_GLASS_PANE;
            menu.inventory.setItem(slot, item(glass, " ", false));
        }
        return menu;
    }

    private void button(Menu menu, int slot, ItemStack stack, Runnable action) {
        menu.inventory.setItem(slot, stack);
        if (action != null) menu.actions.put(slot, action);
    }

    private void openMain(Player p) {
        Menu menu = frame("<dark_purple><bold>SkyfVanilla • Эффекты");
        button(menu, 4, item(Material.BOOK, "<gold><bold>SkyfEffects", true,
                "<gray>Эффекты из частиц для вашего персонажа.",
                "<gray>В каждом разделе можно выбрать по одному.",
                "<gray>Эффекты с замком выдаются за ивенты.",
                "<dark_gray>Открыть меню: /effects"), null);
        int column = 20;
        for (Part part : Part.values()) {
            Effect now = selected(p, part);
            String current = now == null ? "<red>ничего" : now.name();
            button(menu, column, item(part.icon, "<light_purple><bold>" + part.title, now != null,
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
        Menu menu = frame("<dark_purple><bold>" + part.title + " <dark_gray>" + (page + 1) + "/" + pages);
        button(menu, 4, item(part.icon, "<light_purple><bold>" + part.title, false, "<gray>Выберите один эффект"), null);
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
