package ru.skyf.nicks;

import java.io.File;
import java.io.IOException;
import java.util.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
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

public final class SkyfNicks extends JavaPlugin implements Listener, TabExecutor {

    private static final String MENU_PERMISSION = "skyfnicks.menu";
    private static final String TITLE = "<bold><black>Skyf<#FF8400>Vanilla <dark_gray>• ники";
    private static final int[] CONTENT = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34, 37, 38, 39, 40, 41, 42, 43};

    private final Map<String, NickStyle> styles = new LinkedHashMap<>();
    private final Set<UUID> animated = new HashSet<>();
    private File dataFile;
    private YamlConfiguration data;
    private Component prefix = Component.empty();
    private Component suffix = Component.empty();
    private int step;

    private static final class Menu implements InventoryHolder {
        final Map<Integer, Runnable> actions = new HashMap<>();
        Inventory inventory;
        @Override public Inventory getInventory() { return inventory; }
    }

    @Override
    public void onEnable() {
        if (!new File(getDataFolder(), "styles.yml").exists()) saveResource("styles.yml", false);
        dataFile = new File(getDataFolder(), "data.yml");
        data = YamlConfiguration.loadConfiguration(dataFile);
        getServer().getPluginManager().registerEvents(this, this);
        var command = getCommand("animnick");
        command.setExecutor(this);
        command.setTabCompleter(this);
        load();
    }

    @Override
    public void onDisable() {
        for (Player p : getServer().getOnlinePlayers()) {
            if (p.getOpenInventory().getTopInventory().getHolder() instanceof Menu) p.closeInventory();
            p.playerListName(null);
        }
    }

    private void load() {
        getServer().getScheduler().cancelTasks(this);
        for (Player p : getServer().getOnlinePlayers()) {
            if (p.getOpenInventory().getTopInventory().getHolder() instanceof Menu) p.closeInventory();
            p.playerListName(null);
        }
        animated.clear();
        styles.clear();
        YamlConfiguration config = YamlConfiguration.loadConfiguration(new File(getDataFolder(), "styles.yml"));
        MiniMessage mm = MiniMessage.miniMessage();
        prefix = mm.deserialize(config.getString("prefix", ""));
        suffix = mm.deserialize(config.getString("suffix", ""));
        ConfigurationSection all = config.getConfigurationSection("styles");
        if (all != null) {
            for (String id : all.getKeys(false)) {
                try {
                    ConfigurationSection s = all.getConfigurationSection(id);
                    Animator.Type type = Animator.Type.valueOf(s.getString("type", "").toUpperCase(Locale.ROOT));
                    String[] parts = s.getString("colors", "#FFFFFF").trim().split("\\s+");
                    int[] colors = new int[parts.length];
                    for (int i = 0; i < parts.length; i++) colors[i] = Integer.parseInt(parts[i].substring(1), 16);
                    Material icon = Material.matchMaterial(s.getString("icon", "NAME_TAG"));
                    styles.put(id, new NickStyle(id, type, s.getString("name", id), icon == null ? Material.NAME_TAG : icon,
                            colors, s.getBoolean("locked")));
                } catch (RuntimeException e) {
                    getLogger().warning("Стиль " + id + " пропущен: " + e.getMessage());
                }
            }
        }
        long period = Math.max(1, config.getLong("update-ticks", 3));
        getServer().getScheduler().runTaskTimer(this, this::tick, period, period);
    }

    // ---------- анимация в табе ----------

    private void tick() {
        step++;
        for (Player p : getServer().getOnlinePlayers()) {
            NickStyle style = chosen(p);
            if (style == null || !p.hasPermission(MENU_PERMISSION) || !allowed(p, style)) {
                if (animated.remove(p.getUniqueId())) p.playerListName(null);
                continue;
            }
            animated.add(p.getUniqueId());
            p.playerListName(Component.text().append(prefix)
                    .append(Animator.frame(p.getName(), style.type(), style.colors(), step)).append(suffix).build());
        }
    }

    private NickStyle chosen(Player p) {
        String id = data.getString("players." + p.getUniqueId() + ".style");
        return id == null ? null : styles.get(id);
    }

    private boolean allowed(Player p, NickStyle s) {
        return !s.locked() || data.getStringList("players." + p.getUniqueId() + ".unlocked").contains(s.id())
                || p.hasPermission("skyfnicks.style." + s.id());
    }

    private void set(UUID uuid, String key, Object value) {
        data.set("players." + uuid + "." + key, value);
        try {
            data.save(dataFile);
        } catch (IOException e) {
            getLogger().warning("Не удалось сохранить data.yml: " + e.getMessage());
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
        meta.lore(Arrays.stream(lore).map(SkyfNicks::text).toList());
        meta.addItemFlags(ItemFlag.values());
        if (glow) meta.setEnchantmentGlintOverride(true);
        stack.setItemMeta(meta);
        return stack;
    }

    // значки из ресурс-пака SkyfVanilla (info, power, lock, prev, next, back_arrow)
    private static ItemStack head(String icon, String name, String... lore) {
        ItemStack stack = item(Material.PLAYER_HEAD, name, false, lore);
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
            Material glass = GRAY();
            if (row == 0 || row == 5 || column == 0 || column == 8) {
                glass = (row + column) % 2 == 0 ? Material.BLACK_STAINED_GLASS_PANE : Material.ORANGE_STAINED_GLASS_PANE;
            }
            menu.inventory.setItem(slot, item(glass, " ", false));
        }
        return menu;
    }

    private static Material GRAY() {
        return Material.GRAY_STAINED_GLASS_PANE;
    }

    private void button(Menu menu, int slot, ItemStack stack, Runnable action) {
        menu.inventory.setItem(slot, stack);
        if (action != null) menu.actions.put(slot, action);
    }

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

    private void open(Player p, int page) {
        if (!p.hasPermission(MENU_PERMISSION)) {
            p.sendMessage(text("<#FF8400>Анимированные ники доступны только спонсорам сервера."));
            return;
        }
        List<NickStyle> list = new ArrayList<>(styles.values());
        int pages = Math.max(1, (list.size() + CONTENT.length - 1) / CONTENT.length);
        Menu menu = frame(pages > 1 ? TITLE + " " + (page + 1) + "/" + pages : TITLE);
        NickStyle now = chosen(p);
        button(menu, 4, head("info", "<bold><white>Skyf<#FF8400>Vanilla",
                "<gray>Анимированный ник в списке игроков (Tab).",
                "<gray>Выберите стиль, и ваш ник начнёт двигаться.",
                "<dark_gray>Меню: /animnick"), null);
        int shown = Math.min(CONTENT.length, list.size() - page * CONTENT.length);
        List<Integer> slots = centered(shown);
        for (int i = 0; i < shown; i++) {
            NickStyle s = list.get(page * CONTENT.length + i);
            boolean open = allowed(p, s);
            boolean on = now != null && now.id().equals(s.id());
            String state = !open ? "<red>Заблокирован: награда или привилегия"
                    : on ? "<green>Выбран. Нажмите, чтобы выключить" : "<yellow>Нажмите, чтобы выбрать";
            ItemStack stack = open ? item(s.icon(), "<#FF8400><bold>" + s.name(), on, "<gray>Тип: " + s.type().name().toLowerCase(Locale.ROOT), state)
                    : head("lock", "<gray>" + s.name(), state);
            button(menu, slots.get(i), stack, !open ? null : () -> {
                set(p.getUniqueId(), "style", on ? null : s.id());
                open(p, page);
            });
        }
        button(menu, 49, head("power", "<red>Выключить анимацию", "<gray>Вернуть обычный ник"),
                () -> { set(p.getUniqueId(), "style", null); open(p, page); });
        if (page > 0) button(menu, 48, head("prev", "<yellow>Прошлая страница"), () -> open(p, page - 1));
        if (page < pages - 1) button(menu, 50, head("next", "<yellow>Следующая страница"), () -> open(p, page + 1));
        button(menu, 53, head("off", "<red>Закрыть"), p::closeInventory);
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
            if (sender instanceof Player p) open(p, 0);
            return true;
        }
        if (!sender.hasPermission("skyfnicks.admin")) return true;
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("reload")) {
            load();
            sender.sendMessage("Стили перезагружены.");
            return true;
        }
        if (args.length < 3 || !List.of("set", "grant", "revoke").contains(sub)) {
            sender.sendMessage("/animnick set <ник> <стиль|off>  |  grant|revoke <ник> <стиль>  |  reload");
            return true;
        }
        Player target = getServer().getPlayerExact(args[1]);
        boolean off = sub.equals("set") && args[2].equalsIgnoreCase("off");
        if (target == null || (!off && !styles.containsKey(args[2]))) {
            sender.sendMessage("Игрок не в сети или такого стиля нет.");
            return true;
        }
        UUID uuid = target.getUniqueId();
        if (sub.equals("set")) {
            set(uuid, "style", off ? null : args[2]);
        } else {
            List<String> unlocked = new ArrayList<>(data.getStringList("players." + uuid + ".unlocked"));
            unlocked.remove(args[2]);
            if (sub.equals("grant")) unlocked.add(args[2]);
            set(uuid, "unlocked", unlocked);
        }
        sender.sendMessage("Готово.");
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission("skyfnicks.admin")) return List.of();
        List<String> options = new ArrayList<>();
        if (args.length == 1) options.addAll(List.of("set", "grant", "revoke", "reload"));
        else if (args.length == 2) getServer().getOnlinePlayers().forEach(p -> options.add(p.getName()));
        else if (args.length == 3) {
            options.addAll(styles.keySet());
            if (args[0].equalsIgnoreCase("set")) options.add("off");
        }
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        return options.stream().filter(o -> o.toLowerCase(Locale.ROOT).startsWith(typed)).toList();
    }
}
