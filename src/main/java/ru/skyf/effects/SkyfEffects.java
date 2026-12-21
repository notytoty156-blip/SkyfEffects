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
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffectType;

public final class SkyfEffects extends JavaPlugin implements Listener {

    private final Map<String, Effect> effects = new LinkedHashMap<>();
    private File dataFile;
    private YamlConfiguration data;

    private static final class Menu implements InventoryHolder {
        final List<String> ids = new ArrayList<>();
        Inventory inventory;
        @Override public Inventory getInventory() { return inventory; }
    }

    @Override
    public void onEnable() {
        saveDefaultConfig();
        dataFile = new File(getDataFolder(), "data.yml");
        data = YamlConfiguration.loadConfiguration(dataFile);
        getServer().getPluginManager().registerEvents(this, this);
        load();
    }

    private void load() {
        getServer().getScheduler().cancelTasks(this);
        reloadConfig();
        effects.clear();
        ConfigurationSection all = getConfig().getConfigurationSection("effects");
        if (all != null) {
            for (String id : all.getKeys(false)) {
                try {
                    ConfigurationSection s = all.getConfigurationSection(id);
                    Particle particle = Particle.valueOf(s.getString("particle", "").toUpperCase(Locale.ROOT));
                    Object extra = null;
                    if (particle.getDataType() == Particle.DustOptions.class) {
                        int rgb = Integer.parseInt(s.getString("color", "#FFFFFF").substring(1), 16);
                        extra = new Particle.DustOptions(Color.fromRGB(rgb), 1.2f);
                    } else if (particle.getDataType() != Void.class) {
                        throw new IllegalArgumentException("эта частица не поддерживается");
                    }
                    Material icon = Material.matchMaterial(s.getString("icon", "PAPER"));
                    effects.put(id, new Effect(id, s.getString("name", id), icon == null ? Material.PAPER : icon,
                            particle, extra, s.getInt("count", 3), s.getBoolean("locked")));
                } catch (RuntimeException e) {
                    getLogger().warning("Эффект " + id + " пропущен: " + e.getMessage());
                }
            }
        }
        long period = Math.max(1, getConfig().getLong("period-ticks", 4));
        getServer().getScheduler().runTaskTimer(this, this::draw, period, period);
    }

    private void draw() {
        for (Player player : getServer().getOnlinePlayers()) {
            if (player.isDead() || player.getGameMode() == GameMode.SPECTATOR
                    || player.isInvisible() || player.hasPotionEffect(PotionEffectType.INVISIBILITY)) continue;
            List<String> active = list(player.getUniqueId(), "active");
            if (active.isEmpty()) continue;
            Location at = player.getLocation().add(0, player.getHeight() + 0.6, 0);
            for (Player viewer : player.getWorld().getPlayers()) {
                if (!viewer.equals(player) && !viewer.canSee(player)) continue;
                if (viewer.getLocation().distanceSquared(at) > 32 * 32) continue;
                for (String id : active) {
                    Effect e = effects.get(id);
                    if (e != null && allowed(player, e)) {
                        viewer.spawnParticle(e.particle(), at, e.count(), 0.35, 0.12, 0.35, 0, e.data());
                    }
                }
            }
        }
    }

    private List<String> list(UUID uuid, String key) {
        return data.getStringList(uuid + "." + key);
    }

    private void store(UUID uuid, String key, List<String> value) {
        data.set(uuid + "." + key, value);
        try {
            data.save(dataFile);
        } catch (IOException e) {
            getLogger().warning("Не удалось сохранить data.yml: " + e.getMessage());
        }
    }

    private boolean allowed(Player p, Effect e) {
        return !e.locked() || list(p.getUniqueId(), "unlocked").contains(e.id())
                || p.hasPermission("skyfeffects.use." + e.id());
    }

    private static Component text(String s) {
        return MiniMessage.miniMessage().deserialize(s).decoration(TextDecoration.ITALIC, false);
    }

    private void open(Player player) {
        Menu menu = new Menu();
        int size = Math.min(54, Math.max(9, (effects.size() + 8) / 9 * 9));
        menu.inventory = getServer().createInventory(menu, size, text("Эффекты"));
        List<String> active = list(player.getUniqueId(), "active");
        for (Effect e : effects.values()) {
            if (menu.ids.size() >= size) break;
            ItemStack item = new ItemStack(e.icon());
            ItemMeta meta = item.getItemMeta();
            meta.displayName(text(e.name()));
            String state = !allowed(player, e) ? "<gray>Заблокирован"
                    : active.contains(e.id()) ? "<green>Включён. Нажмите, чтобы выключить"
                    : "<yellow>Нажмите, чтобы включить";
            meta.lore(List.of(text(state)));
            meta.setEnchantmentGlintOverride(active.contains(e.id()));
            item.setItemMeta(meta);
            menu.inventory.setItem(menu.ids.size(), item);
            menu.ids.add(e.id());
        }
        player.openInventory(menu.inventory);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof Menu menu)) return;
        event.setCancelled(true);
        int slot = event.getRawSlot();
        if (!(event.getWhoClicked() instanceof Player player) || slot < 0 || slot >= menu.ids.size()) return;
        Effect e = effects.get(menu.ids.get(slot));
        if (e == null || !allowed(player, e)) return;
        List<String> active = new ArrayList<>(list(player.getUniqueId(), "active"));
        active.removeIf(id -> !effects.containsKey(id));
        if (!active.remove(e.id())) {
            if (active.size() >= getConfig().getInt("max-active", 3)) {
                player.sendMessage(text("<red>Сначала выключите один из эффектов."));
                return;
            }
            active.add(e.id());
        }
        store(player.getUniqueId(), "active", active);
        getServer().getScheduler().runTask(this, () -> open(player));
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Menu) event.setCancelled(true);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            if (sender instanceof Player p) open(p);
            return true;
        }
        if (!sender.hasPermission("skyfeffects.admin")) return true;
        if (args[0].equalsIgnoreCase("reload")) {
            load();
            sender.sendMessage("Конфиг перезагружен.");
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
        List<String> unlocked = new ArrayList<>(list(target.getUniqueId(), "unlocked"));
        unlocked.remove(args[2]);
        if (grant) unlocked.add(args[2]);
        store(target.getUniqueId(), "unlocked", unlocked);
        sender.sendMessage("Готово.");
        return true;
    }
}
