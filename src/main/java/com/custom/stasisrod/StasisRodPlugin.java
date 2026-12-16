package com.custom.stasisrod;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.FishHook;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class StasisRodPlugin extends JavaPlugin implements Listener, CommandExecutor {

    private NamespacedKey rodKey;
    private NamespacedKey standKey;
    private File dataFile;
    private YamlConfiguration dataConfig;

    private final Map<UUID, StasisData> activeStasis = new HashMap<>();

    private record StasisData(UUID standUuid, Location location) {}

    @Override
    public void onEnable() {
        rodKey = new NamespacedKey(this, "stasis_rod");
        standKey = new NamespacedKey(this, "stasis_stand");

        loadData();

        getServer().getPluginManager().registerEvents(this, this);
        if (getCommand("stasis") != null) {
            getCommand("stasis").setExecutor(this);
        }
    }

    @Override
    public void onDisable() {
        saveData();
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Component.text("Only players can use this command.", NamedTextColor.RED));
            return true;
        }

        ItemStack rod = new ItemStack(Material.FISHING_ROD);
        ItemMeta meta = rod.getItemMeta();
        meta.displayName(Component.text("Stasis Rod", NamedTextColor.AQUA)
                .decoration(TextDecoration.ITALIC, false)
                .decoration(TextDecoration.BOLD, true));
        meta.lore(List.of(
                Component.text("Cast onto a pressure plate to hold it down.", NamedTextColor.GRAY)
                        .decoration(TextDecoration.ITALIC, false),
                Component.text("Reel in (or right-click after relog) to release.", NamedTextColor.GRAY)
                        .decoration(TextDecoration.ITALIC, false)
        ));
        meta.setUnbreakable(true);
        meta.getPersistentDataContainer().set(rodKey, PersistentDataType.BYTE, (byte) 1);
        rod.setItemMeta(meta);

        player.getInventory().addItem(rod);
        player.sendMessage(Component.text("You received a Stasis Rod!", NamedTextColor.GREEN));
        return true;
    }

    private boolean isStasisRod(ItemStack item) {
        if (item == null || item.getType() != Material.FISHING_ROD || !item.hasItemMeta()) {
            return false;
        }
        return item.getItemMeta().getPersistentDataContainer().has(rodKey, PersistentDataType.BYTE);
    }

    private ItemStack getHeldStasisRod(Player player) {
        ItemStack main = player.getInventory().getItemInMainHand();
        if (isStasisRod(main)) return main;
        ItemStack off = player.getInventory().getItemInOffHand();
        if (isStasisRod(off)) return off;
        return null;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onProjectileLaunch(ProjectileLaunchEvent event) {
        if (!(event.getEntity() instanceof FishHook hook)) return;
        if (!(hook.getShooter() instanceof Player player)) return;

        ItemStack rod = getHeldStasisRod(player);
        if (rod == null) return;

        UUID playerId = player.getUniqueId();

        if (activeStasis.containsKey(playerId)) {
            event.setCancelled(true);
            removeStasisStand(playerId);
            player.sendMessage(Component.text("Stasis triggered! Pressure plate released.", NamedTextColor.YELLOW));
            return;
        }

        hook.getPersistentDataContainer().set(rodKey, PersistentDataType.BYTE, (byte) 1);
        trackBobber(player, hook);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerFish(PlayerFishEvent event) {
        Player player = event.getPlayer();
        FishHook hook = event.getHook();

        if (!hook.getPersistentDataContainer().has(rodKey, PersistentDataType.BYTE)) return;

        PlayerFishEvent.State state = event.getState();
        if (state == PlayerFishEvent.State.REEL_IN
                || state == PlayerFishEvent.State.IN_GROUND
                || state == PlayerFishEvent.State.CAUGHT_ENTITY
                || state == PlayerFishEvent.State.CAUGHT_FISH
                || state == PlayerFishEvent.State.FAILED_ATTEMPT) {

            if (activeStasis.containsKey(player.getUniqueId())) {
                removeStasisStand(player.getUniqueId());
                player.sendMessage(Component.text("Stasis triggered! Pressure plate released.", NamedTextColor.YELLOW));
            }
        }
    }

    private void trackBobber(Player player, FishHook hook) {
        new BukkitRunnable() {
            @Override
            public void run() {
                if (!hook.isValid() || hook.isDead() || !player.isOnline()) {
                    cancel();
                    return;
                }

                if (activeStasis.containsKey(player.getUniqueId())) {
                    cancel();
                    return;
                }

                Block blockAt = hook.getLocation().getBlock();
                Block blockBelow = hook.getLocation().clone().subtract(0, 0.1, 0).getBlock();

                Block plateBlock = null;
                if (Tag.PRESSURE_PLATES.isTagged(blockAt.getType())) {
                    plateBlock = blockAt;
                } else if (Tag.PRESSURE_PLATES.isTagged(blockBelow.getType())) {
                    plateBlock = blockBelow;
                }

                if (plateBlock != null) {
                    spawnStasisStand(player, plateBlock.getLocation());
                    player.sendMessage(Component.text("Stasis locked on pressure plate!", NamedTextColor.AQUA));
                    cancel();
                }
            }
        }.runTaskTimer(this, 1L, 1L);
    }

    private void spawnStasisStand(Player player, Location blockLoc) {
        Location spawnLoc = blockLoc.clone().add(0.5, 0.0, 0.5);
        spawnLoc.getChunk().addPluginChunkTicket(this);

        ArmorStand stand = spawnLoc.getWorld().spawn(spawnLoc, ArmorStand.class, as -> {
            as.setVisible(false);
            as.setGravity(false);
            as.setInvulnerable(true);
            as.setBasePlate(false);
            as.setSmall(true);
            as.setCanPickupItems(false);
            as.setSilent(true);
            as.getPersistentDataContainer().set(standKey, PersistentDataType.BYTE, (byte) 1);
        });

        activeStasis.put(player.getUniqueId(), new StasisData(stand.getUniqueId(), spawnLoc));
        saveData();
    }

    private void removeStasisStand(UUID playerId) {
        StasisData data = activeStasis.remove(playerId);
        if (data == null) return;

        Location loc = data.location();
        if (loc != null && loc.getWorld() != null) {
            loc.getChunk().load();

            Entity entity = Bukkit.getEntity(data.standUuid());
            if (entity != null) {
                entity.remove();
            } else {
                for (Entity nearby : loc.getChunk().getEntities()) {
                    if (nearby instanceof ArmorStand && nearby.getPersistentDataContainer().has(standKey, PersistentDataType.BYTE)) {
                        if (nearby.getLocation().distanceSquared(loc) < 1.5) {
                            nearby.remove();
                        }
                    }
                }
            }

            boolean chunkStillUsed = activeStasis.values().stream()
                    .anyMatch(other -> other.location().getWorld().equals(loc.getWorld())
                            && other.location().getChunk().getX() == loc.getChunk().getX()
                            && other.location().getChunk().getZ() == loc.getChunk().getZ());
            if (!chunkStillUsed) {
                loc.getChunk().removePluginChunkTicket(this);
            }
        }

        saveData();
    }

    @EventHandler
    public void onStandDamage(EntityDamageEvent event) {
        if (event.getEntity().getPersistentDataContainer().has(standKey, PersistentDataType.BYTE)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onStandInteract(PlayerInteractEntityEvent event) {
        if (event.getRightClicked().getPersistentDataContainer().has(standKey, PersistentDataType.BYTE)) {
            event.setCancelled(true);
        }
    }

    private void loadData() {
        dataFile = new File(getDataFolder(), "data.yml");
        if (!dataFile.exists()) {
            return;
        }
        dataConfig = YamlConfiguration.loadConfiguration(dataFile);
        if (dataConfig.getConfigurationSection("stasis") == null) return;

        for (String key : dataConfig.getConfigurationSection("stasis").getKeys(false)) {
            try {
                UUID playerUuid = UUID.fromString(key);
                UUID standUuid = UUID.fromString(dataConfig.getString("stasis." + key + ".stand"));
                String worldName = dataConfig.getString("stasis." + key + ".world");
                double x = dataConfig.getDouble("stasis." + key + ".x");
                double y = dataConfig.getDouble("stasis." + key + ".y");
                double z = dataConfig.getDouble("stasis." + key + ".z");

                World world = Bukkit.getWorld(worldName);
                if (world != null) {
                    Location loc = new Location(world, x, y, z);
                    loc.getChunk().addPluginChunkTicket(this);
                    activeStasis.put(playerUuid, new StasisData(standUuid, loc));
                }
            } catch (Exception ignored) {
            }
        }
    }

    private void saveData() {
        if (dataFile == null) {
            dataFile = new File(getDataFolder(), "data.yml");
        }
        dataConfig = new YamlConfiguration();
        for (Map.Entry<UUID, StasisData> entry : activeStasis.entrySet()) {
            String path = "stasis." + entry.getKey();
            StasisData data = entry.getValue();
            dataConfig.set(path + ".stand", data.standUuid().toString());
            dataConfig.set(path + ".world", data.location().getWorld().getName());
            dataConfig.set(path + ".x", data.location().getX());
            dataConfig.set(path + ".y", data.location().getY());
            dataConfig.set(path + ".z", data.location().getZ());
        }
        try {
            dataConfig.save(dataFile);
        } catch (IOException e) {
            getLogger().warning("Failed to save stasis data: " + e.getMessage());
        }
    }
}
