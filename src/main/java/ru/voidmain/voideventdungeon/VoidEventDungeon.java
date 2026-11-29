package ru.voidmain.voideventdungeon;

import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.time.*;
import java.util.*;

public final class VoidEventDungeon extends JavaPlugin implements Listener, TabCompleter {
    private final MiniMessage mm = MiniMessage.miniMessage();
    private final Set<UUID> participants = new HashSet<>();
    private DungeonManager dungeon;
    private boolean active;
    private long endAt;
    private BukkitTask endTask;
    private BukkitTask dailyTask;

    @Override public void onEnable() {
        saveDefaultConfig();
        dungeon = new DungeonManager(this);
        getServer().getPluginManager().registerEvents(this, this);
        PluginCommand command = Objects.requireNonNull(getCommand("event"));
        command.setExecutor(this::onCommand);
        command.setTabCompleter(this);
        scheduleDaily();
        getLogger().info("VoidEventDungeon enabled.");
    }

    @Override public void onDisable() {
        if (dailyTask != null) dailyTask.cancel();
        if (active) endEvent();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            if (!(sender instanceof Player player)) { sender.sendMessage("Only players can join."); return true; }
            join(player);
            return true;
        }
        if (!sender.hasPermission("voideventdungeon.admin")) { sender.sendMessage("Нет прав."); return true; }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "start" -> {
                Location at = sender instanceof Player p ? p.getLocation() : Bukkit.getWorlds().get(0).getSpawnLocation();
                startEvent(at);
                sender.sendMessage("VoidEventDungeon: ивент запущен.");
            }
            case "end" -> { endEvent(); sender.sendMessage("VoidEventDungeon: ивент завершён."); }
            case "info" -> sender.sendMessage(active ? "Данж активен. Осталось " + Math.max(0, (endAt-System.currentTimeMillis())/1000) + " сек." : "Ивент не активен.");
            case "spawn" -> {
                if (args.length < 5) { sender.sendMessage("/event spawn <world> <x> <y> <z>"); return true; }
                World world = Bukkit.getWorld(args[1]);
                if (world == null) { sender.sendMessage("Мир не найден."); return true; }
                try {
                    startEvent(new Location(world, Double.parseDouble(args[2]), Double.parseDouble(args[3]), Double.parseDouble(args[4])));
                    sender.sendMessage("Данж создан.");
                } catch (NumberFormatException ex) { sender.sendMessage("Координаты должны быть числами."); }
            }
            default -> sender.sendMessage("/event | /event info | /event start | /event end | /event spawn <world> <x> <y> <z>");
        }
        return true;
    }

    private void startEvent(Location origin) {
        if (active) endEvent();
        if (!dungeon.generate(origin)) {
            getLogger().warning("Не удалось безопасно создать данж в указанной точке.");
            return;
        }
        active = true;
        long duration = getConfig().getLong("schedule.duration-seconds", 420);
        endAt = System.currentTimeMillis() + duration * 1000L;
        boolean pvp = !getConfig().getBoolean("pvp.random-per-event", true)
                || new Random().nextInt(100) < getConfig().getInt("pvp.enabled-chance-percent", 50);
        Bukkit.getOnlinePlayers().forEach(p -> {
            p.showTitle(net.kyori.adventure.title.Title.title(
                    mm.deserialize(getConfig().getString("messages.announce-title", "<light_purple>ИВЕНТОВЫЙ ДАНЖ</light_purple>")),
                    mm.deserialize(getConfig().getString("messages.announce-subtitle", "<gray>Древнее подземелье пробудилось...</gray>"))));
            p.sendMessage(mm.deserialize(getConfig().getString("messages.announce-chat",
                    "<light_purple>Ивентовый данж появился! Используй /event</light_purple>")));
            p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 0.8f);
        });
        Bukkit.broadcast(mm.deserialize("<dark_gray>Стиль данжа: <light_purple>" + dungeon.getStyleName()
                + "</light_purple> <dark_gray>|</dark_gray> Планировка: <light_purple>" + dungeon.getLayoutName()
                + "</light_purple> <dark_gray>|</dark_gray> Сундуков: <gold>" + dungeon.getChestCount() + "</gold>"));
        getConfig().set("internal.last-pvp", pvp);
        saveConfig();
        endTask = Bukkit.getScheduler().runTaskLater(this, this::endEvent, duration * 20L);
    }

    private void join(Player player) {
        if (!active) { player.sendMessage(mm.deserialize(getConfig().getString("messages.no-event", "<red>Событие не активно.</red>"))); return; }
        if (!participants.add(player.getUniqueId())) { player.sendMessage("Ты уже участвуешь в событии."); return; }
        player.teleport(dungeon.getEntry());
        player.sendMessage(mm.deserialize(getConfig().getString("messages.prefix", "") + getConfig().getString("messages.joined", "<green>Ты вошёл в данж.</green>")));
        String pvpKey = getConfig().getBoolean("internal.last-pvp", false) ? "messages.pvp-on" : "messages.pvp-off";
        player.sendMessage(mm.deserialize(getConfig().getString(pvpKey, "")));
    }

    private void endEvent() {
        if (!active) return;
        active = false;
        if (endTask != null) endTask.cancel();
        World mainWorld = Bukkit.getWorld(getConfig().getString("schedule.world", "world"));
        Location spawn = mainWorld != null ? mainWorld.getSpawnLocation() : Bukkit.getWorlds().get(0).getSpawnLocation();
        for (UUID id : new HashSet<>(participants)) {
            Player player = Bukkit.getPlayer(id);
            if (player != null && player.isOnline()) {
                player.teleport(spawn);
                player.sendMessage(mm.deserialize(getConfig().getString("messages.ended", "<gray>Ивент завершён.</gray>")));
            }
        }
        participants.clear();
        dungeon.restore();
        Bukkit.broadcast(mm.deserialize(getConfig().getString("messages.ended", "<gray>Ивент завершён.</gray>")));
    }

    private void scheduleDaily() {
        if (!getConfig().getBoolean("schedule.enabled", true)) return;
        dailyTask = Bukkit.getScheduler().runTaskTimer(this, () -> {
            ZoneId zone;
            try { zone = ZoneId.of(getConfig().getString("schedule.timezone", "Europe/Moscow")); }
            catch (DateTimeException ex) { zone = ZoneId.of("Europe/Moscow"); }
            ZonedDateTime now = ZonedDateTime.now(zone);
            String today = now.toLocalDate().toString();
            if (today.equals(getConfig().getString("internal.last-event-date", ""))) return;
            int first = getConfig().getInt("schedule.earliest-hour", 11);
            int last = getConfig().getInt("schedule.latest-hour", 23);
            if (now.getHour() < first || now.getHour() > last) return;
            long seed = Objects.hash(today, getConfig().getString("schedule.daily-seed-salt", "VoidMain"));
            Random random = new Random(seed);
            int minute = random.nextInt(60);
            int second = random.nextInt(60);
            if (now.getHour() != first + Math.floorMod((int)(seed >>> 1), Math.max(1, last-first+1))
                    || now.getMinute() != minute || now.getSecond() != second) return;
            World world = Bukkit.getWorld(getConfig().getString("schedule.world", "world"));
            if (world == null) return;
            Location location = dungeon.findUnderground(world, random);
            if (location == null) return;
            getConfig().set("internal.last-event-date", today);
            saveConfig();
            startEvent(location);
        }, 20L, 20L);
    }

    @EventHandler public void onBreak(BlockBreakEvent event) {
        if (dungeon.isInside(event.getBlock().getLocation())) event.setCancelled(true);
    }
    @EventHandler public void onPlace(BlockPlaceEvent event) {
        if (dungeon.isInside(event.getBlock().getLocation())) {
            Location block = event.getBlockPlaced().getLocation().clone();
            Bukkit.getScheduler().runTaskLater(this, () -> {
                if (dungeon.isInside(block) && block.getBlock().getType() != Material.AIR) block.getBlock().setType(Material.AIR, false);
            }, getConfig().getLong("players.temporary-block-seconds", 10) * 20L);
        }
    }
    @EventHandler public void onExplode(EntityExplodeEvent event) {
        if (dungeon.isInside(event.getLocation())) event.blockList().clear();
    }
    @EventHandler public void onQuit(PlayerQuitEvent event) {
        participants.remove(event.getPlayer().getUniqueId());
    }
    @Override public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1 && sender.hasPermission("voideventdungeon.admin"))
            return List.of("start", "end", "info", "spawn").stream().filter(s -> s.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
        return Collections.emptyList();
    }
    boolean isActive() { return active; }
}