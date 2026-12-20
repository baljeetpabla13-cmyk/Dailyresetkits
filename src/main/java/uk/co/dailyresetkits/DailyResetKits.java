package uk.co.dailyresetkits;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public final class DailyResetKits extends JavaPlugin implements Listener, CommandExecutor, TabCompleter {
    private File kitsFile;
    private File playersFile;
    private YamlConfiguration kits;
    private YamlConfiguration players;
    private ZoneId zoneId;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        reloadPluginData();

        try {
            zoneId = ZoneId.of(getConfig().getString("timezone", "Europe/London"));
        } catch (Exception ex) {
            getLogger().warning("Invalid timezone in config.yml; using Europe/London.");
            zoneId = ZoneId.of("Europe/London");
        }

        getServer().getPluginManager().registerEvents(this, this);
        if (getCommand("kit") != null) {
            getCommand("kit").setExecutor(this);
            getCommand("kit").setTabCompleter(this);
        }

        // Initialise the date marker on first installation, avoiding an unexpected reset.
        if (!getConfig().contains("last-global-reset")) {
            getConfig().set("last-global-reset", LocalDate.now(zoneId).toString());
            saveConfig();
        }

        // Check once per second. This catches midnight and also catches up after a server restart.
        Bukkit.getScheduler().runTaskTimer(this, this::checkDailyReset, 20L, 20L);
        getLogger().info("DailyResetKits enabled. Timezone: " + zoneId);
    }

    @Override
    public void onDisable() {
        saveData();
    }

    private void reloadPluginData() {
        if (!getDataFolder().exists() && !getDataFolder().mkdirs()) {
            getLogger().warning("Could not create plugin data folder.");
        }
        kitsFile = new File(getDataFolder(), "kits.yml");
        playersFile = new File(getDataFolder(), "players.yml");
        if (!kitsFile.exists()) {
            try { kitsFile.createNewFile(); } catch (IOException ex) {
                getLogger().severe("Could not create kits.yml: " + ex.getMessage());
            }
        }
        if (!playersFile.exists()) {
            try { playersFile.createNewFile(); } catch (IOException ex) {
                getLogger().severe("Could not create players.yml: " + ex.getMessage());
            }
        }
        kits = YamlConfiguration.loadConfiguration(kitsFile);
        players = YamlConfiguration.loadConfiguration(playersFile);
    }

    private void saveData() {
        try {
            if (kits != null) kits.save(kitsFile);
            if (players != null) players.save(playersFile);
        } catch (IOException ex) {
            getLogger().severe("Could not save plugin data: " + ex.getMessage());
        }
    }

    private String colour(String message) {
        return ChatColor.translateAlternateColorCodes('&',
                getConfig().getString("messages.prefix", "&8[&bDailyReset&8] ") + message);
    }

    private void tell(CommandSender sender, String message) {
        sender.sendMessage(colour(message));
    }

    private String playerPath(UUID uuid) {
        return "players." + uuid;
    }

    private LocalDate today() {
        return LocalDate.now(zoneId);
    }

    private void checkDailyReset() {
        if (!getConfig().getBoolean("daily-reset-enabled", true)) return;

        LocalDate currentDate = today();
        LocalDate lastDate;
        try {
            lastDate = LocalDate.parse(getConfig().getString("last-global-reset", currentDate.toString()));
        } catch (Exception ex) {
            lastDate = currentDate;
        }

        if (currentDate.isAfter(lastDate)) {
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (!today().toString().equals(players.getString(playerPath(player.getUniqueId()) + ".last-reset", ""))) {
                    performReset(player);
                }
            }
            getConfig().set("last-global-reset", currentDate.toString());
            saveConfig();
            saveData();
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        String path = playerPath(player.getUniqueId());
        boolean hasSetup = players.contains(path + ".kit")
                || players.contains(path + ".ender-chest")
                || players.getBoolean(path + ".pending-reset", false);

        if (!hasSetup) {
            players.set(path + ".last-reset", today().toString());
            saveData();
            return;
        }

        boolean pending = players.getBoolean(path + ".pending-reset", false);
        boolean missedDailyReset = !today().toString().equals(players.getString(path + ".last-reset", ""));
        if (pending || (getConfig().getBoolean("reset-offline-on-join", true) && missedDailyReset)) {
            Bukkit.getScheduler().runTask(this, () -> performReset(player));
        }
    }

    private void performReset(Player player) {
        String path = playerPath(player.getUniqueId());
        player.getInventory().clear();

        String kitName = players.getString(path + ".kit");
        if (kitName != null && kits.contains("kits." + kitName)) {
            ItemStack[] contents = loadItems(kits, "kits." + kitName + ".inventory", 41);
            player.getInventory().setContents(contents);
        }

        player.getEnderChest().clear();
        if (players.contains(path + ".ender-chest")) {
            ItemStack[] ecContents = loadItems(players, path + ".ender-chest", 27);
            player.getEnderChest().setContents(ecContents);
        }

        players.set(path + ".last-reset", today().toString());
        players.set(path + ".pending-reset", false);
        saveData();
        player.updateInventory();
        tell(player, "Your inventory and ender chest have been refreshed.");
    }

    private void saveItems(YamlConfiguration file, String path, ItemStack[] contents) {
        file.set(path, null);
        file.set(path + ".size", contents.length);
        for (int slot = 0; slot < contents.length; slot++) {
            ItemStack item = contents[slot];
            if (item != null && !item.getType().isAir()) {
                file.set(path + ".items." + slot, item.clone());
            }
        }
    }

    private ItemStack[] loadItems(YamlConfiguration file, String path, int fallbackSize) {
        int size = file.getInt(path + ".size", fallbackSize);
        ItemStack[] contents = new ItemStack[size];
        ConfigurationSection section = file.getConfigurationSection(path + ".items");
        if (section == null) return contents;

        for (String key : section.getKeys(false)) {
            try {
                int slot = Integer.parseInt(key);
                if (slot >= 0 && slot < contents.length) {
                    Object value = section.get(key);
                    if (value instanceof ItemStack item) contents[slot] = item.clone();
                }
            } catch (NumberFormatException ignored) {
                getLogger().warning("Ignoring invalid inventory slot '" + key + "' in " + path);
            }
        }
        return contents;
    }

    private boolean validName(String name) {
        return name.matches("[a-zA-Z0-9_-]{1,32}");
    }

    private UUID resolveUuid(String name) {
        OfflinePlayer target = Bukkit.getOfflinePlayer(name);
        return target.getUniqueId();
    }

    private Player onlineTarget(CommandSender sender, String name) {
        Player target = Bukkit.getPlayerExact(name);
        if (target == null) tell(sender, "That player must be online for this command.");
        return target;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("dailyresetkits.admin")) {
            tell(sender, "&cYou don't have permission.");
            return true;
        }
        if (args.length == 0) {
            tell(sender, "&eCommands: /kit create|assign|reset|resetall|setec|getec|edit|list|reload");
            return true;
        }

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "create" -> {
                if (!(sender instanceof Player player) || args.length != 2 || !validName(args[1])) {
                    tell(sender, "Usage: /kit create <name> (in-game; name: letters, numbers, _ or -)");
                    return true;
                }
                String name = args[1].toLowerCase(Locale.ROOT);
                if (kits.contains("kits." + name)) {
                    tell(sender, "&cThat kit already exists. Use /kit edit " + name + " to replace it.");
                    return true;
                }
                saveItems(kits, "kits." + name + ".inventory", player.getInventory().getContents());
                saveData();
                tell(sender, "&aCreated kit &f" + name + "&a from your current inventory.");
            }
            case "assign" -> {
                if (args.length != 3 || !kits.contains("kits." + args[2].toLowerCase(Locale.ROOT))) {
                    tell(sender, "Usage: /kit assign <player> <kit>. That kit must exist.");
                    return true;
                }
                UUID uuid = resolveUuid(args[1]);
                players.set(playerPath(uuid) + ".name", args[1]);
                players.set(playerPath(uuid) + ".kit", args[2].toLowerCase(Locale.ROOT));
                saveData();
                tell(sender, "&aAssigned kit &f" + args[2] + " &ato &f" + args[1] + "&a.");
            }
            case "reset" -> {
                if (args.length != 2) {
                    tell(sender, "Usage: /kit reset <player>");
                    return true;
                }
                UUID uuid = resolveUuid(args[1]);
                Player target = Bukkit.getPlayer(uuid);
                if (target != null) {
                    performReset(target);
                    tell(sender, "&aReset " + target.getName() + ".");
                } else {
                    players.set(playerPath(uuid) + ".name", args[1]);
                    players.set(playerPath(uuid) + ".pending-reset", true);
                    saveData();
                    tell(sender, "&e" + args[1] + " is offline. Their reset is queued for their next join.");
                }
            }
            case "resetall" -> {
                for (Player target : Bukkit.getOnlinePlayers()) performReset(target);
                ConfigurationSection section = players.getConfigurationSection("players");
                if (section != null) {
                    for (String uuid : section.getKeys(false)) {
                        if (Bukkit.getPlayer(UUID.fromString(uuid)) == null) {
                            players.set("players." + uuid + ".pending-reset", true);
                        }
                    }
                }
                saveData();
                tell(sender, "&aReset all online players and queued offline players.");
            }
            case "setec" -> {
                if (!(sender instanceof Player admin) || args.length != 2) {
                    tell(sender, "Usage: /kit setec <player> (in-game; saves your current ender chest layout)");
                    return true;
                }
                UUID uuid = resolveUuid(args[1]);
                String path = playerPath(uuid) + ".ender-chest";
                saveItems(players, path, admin.getEnderChest().getContents());
                players.set(playerPath(uuid) + ".name", args[1]);
                saveData();
                tell(sender, "&aSaved your exact ender chest layout for &f" + args[1] + "&a.");
            }
            case "getec" -> {
                if (!(sender instanceof Player admin) || args.length != 2) {
                    tell(sender, "Usage: /kit getec <player> (copies their saved layout into your ender chest)");
                    return true;
                }
                UUID uuid = resolveUuid(args[1]);
                String path = playerPath(uuid) + ".ender-chest";
                if (!players.contains(path)) {
                    tell(sender, "&cNo saved ender chest layout exists for that player.");
                    return true;
                }
                admin.getEnderChest().setContents(loadItems(players, path, 27));
                admin.updateInventory();
                tell(sender, "&aCopied " + args[1] + "'s saved ender chest layout into your ender chest.");
            }
            case "edit" -> {
                if (!(sender instanceof Player admin) || args.length != 2) {
                    tell(sender, "Usage: /kit edit <name> (loads the kit into your inventory; save again with /kit save <name>)");
                    return true;
                }
                String name = args[1].toLowerCase(Locale.ROOT);
                if (!kits.contains("kits." + name)) {
                    tell(sender, "&cThat kit doesn't exist.");
                    return true;
                }
                admin.getInventory().setContents(loadItems(kits, "kits." + name + ".inventory", 41));
                admin.updateInventory();
                tell(sender, "&aLoaded kit &f" + name + "&a. Make changes, then use /kit save " + name + ".");
            }
            case "save" -> {
                if (!(sender instanceof Player admin) || args.length != 2) {
                    tell(sender, "Usage: /kit save <name> (saves your current inventory over an existing kit)");
                    return true;
                }
                String name = args[1].toLowerCase(Locale.ROOT);
                if (!kits.contains("kits." + name)) {
                    tell(sender, "&cThat kit doesn't exist. Use /kit create " + name + " first.");
                    return true;
                }
                saveItems(kits, "kits." + name + ".inventory", admin.getInventory().getContents());
                saveData();
                tell(sender, "&aUpdated kit &f" + name + "&a.");
            }
            case "list" -> {
                ConfigurationSection section = kits.getConfigurationSection("kits");
                if (section == null || section.getKeys(false).isEmpty()) {
                    tell(sender, "&eNo kits have been created yet.");
                } else {
                    tell(sender, "&eKits: &f" + String.join(", ", section.getKeys(false)));
                }
            }
            case "reload" -> {
                reloadConfig();
                reloadPluginData();
                try { zoneId = ZoneId.of(getConfig().getString("timezone", "Europe/London")); }
                catch (Exception ex) { tell(sender, "&cInvalid timezone; retaining current timezone."); }
                tell(sender, "&aConfiguration and kit data reloaded.");
            }
            default -> tell(sender, "&cUnknown subcommand. Use /kit for help.");
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> options = List.of("create", "assign", "reset", "resetall", "setec", "getec", "edit", "save", "list", "reload");
            return options.stream().filter(s -> s.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
        }
        if (args.length == 2 && List.of("assign", "reset", "setec", "getec").contains(args[0].toLowerCase(Locale.ROOT))) {
            return Bukkit.getOnlinePlayers().stream().map(Player::getName)
                    .filter(n -> n.toLowerCase(Locale.ROOT).startsWith(args[1].toLowerCase(Locale.ROOT))).toList();
        }
        if (args.length == 2 && List.of("edit", "save").contains(args[0].toLowerCase(Locale.ROOT))) {
            ConfigurationSection section = kits.getConfigurationSection("kits");
            if (section == null) return Collections.emptyList();
            return section.getKeys(false).stream()
                    .filter(n -> n.startsWith(args[1].toLowerCase(Locale.ROOT))).toList();
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("assign")) {
            ConfigurationSection section = kits.getConfigurationSection("kits");
            if (section == null) return Collections.emptyList();
            return section.getKeys(false).stream()
                    .filter(n -> n.startsWith(args[2].toLowerCase(Locale.ROOT))).toList();
        }
        return new ArrayList<>();
    }
}
