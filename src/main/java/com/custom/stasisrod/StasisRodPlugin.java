package com.custom.stasisrod;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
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
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.FishHook;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

public class StasisRodPlugin extends JavaPlugin implements Listener, CommandExecutor {

    private NamespacedKey rodIdKey;
    private NamespacedKey cannonRodKey;
    private NamespacedKey cannonArrowOwnerKey;
    private NamespacedKey standKey;

    private File dataFile;
    private YamlConfiguration dataConfig;

    // Maps Unique Rod UUID -> Active StasisData (allows multiple rods per player)
    private final Map<UUID, StasisData> activeStasis = new HashMap<>();

    private record StasisData(UUID standUuid, Location location) {}

    @Override
    public void onEnable() {
        rodIdKey = new NamespacedKey(this, "stasis_rod_uuid");
        cannonRodKey = new NamespacedKey(this, "arrow_cannon_rod");
        cannonArrowOwnerKey = new NamespacedKey(this, "arrow_cannon_owner");
        standKey = new NamespacedKey(this, "stasis_stand");

        loadData();

        getServer().getPluginManager().registerEvents(this, this);
        if (getCommand("stasis") != null) {
            getCommand("stasis").setExecutor(this);
        }
        if (getCommand("arrowcannon") != null) {
            getCommand("arrowcannon").setExecutor(this);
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

        if (command.getName().equalsIgnoreCase("stasis")) {
            ItemStack rod = new ItemStack(Material.FISHING_ROD);
            ItemMeta meta = rod.getItemMeta();
            meta.displayName(Component.text("Stasis Rod", NamedTextColor.AQUA)
                    .decoration(TextDecoration.ITALIC, false)
                    .decoration(TextDecoration.BOLD, true));
            meta.lore(List.of(
                    Component.text("Cast onto a pressure plate to hold it down.", NamedTextColor.GRAY)
                            .decoration(TextDecoration.ITALIC, false),
                    Component.text("Reel in (or right-click after relog) to release.", NamedTextColor.GRAY)
                            .decoration(TextDecoration.ITALIC, false),
                    Component.empty(),
                    Component.text("Made by Arcog", NamedTextColor.DARK_GRAY)
                            .decoration(TextDecoration.ITALIC, false)
            ));
            meta.setUnbreakable(true);
            // Unique UUID per rod so different rods control different locations
            meta.getPersistentDataContainer().set(rodIdKey, PersistentDataType.STRING, UUID.randomUUID().toString());
            rod.setItemMeta(meta);

            player.getInventory().addItem(rod);
            player.sendMessage(Component.text("You received a Stasis Rod!", NamedTextColor.GREEN));
            return true;
        }

        if (command.getName().equalsIgnoreCase("arrowcannon")) {
            ItemStack cannonRod = new ItemStack(Material.FISHING_ROD);
            ItemMeta meta = cannonRod.getItemMeta();
            meta.displayName(Component.text("Arrow Cannon Rod", NamedTextColor.RED)
                    .decoration(TextDecoration.ITALIC, false)
                    .decoration(TextDecoration.BOLD, true));
            meta.lore(List.of(
                    Component.text("Right-click to call an orbital arrow railgun", NamedTextColor.GRAY)
                            .decoration(TextDecoration.ITALIC, false),
                    Component.text("on your crosshair target.", NamedTextColor.GRAY)
                            .decoration(TextDecoration.ITALIC, false),
                    Component.empty(),
                    Component.text("Made by Arcog", NamedTextColor.DARK_GRAY)
                            .decoration(TextDecoration.ITALIC, false)
            ));
            meta.setUnbreakable(true);
            meta.getPersistentDataContainer().set(cannonRodKey, PersistentDataType.BYTE, (byte) 1);
            cannonRod.setItemMeta(meta);

            player.getInventory().addItem(cannonRod);
            player.sendMessage(Component.text("You received Arrow Cannon Rod", NamedTextColor.GREEN));
            return true;
        }

        return false;
    }

    private UUID getStasisRodId(ItemStack item) {
        if (item == null || item.getType() != Material.FISHING_ROD || !item.hasItemMeta()) {
            return null;
        }
        String raw = item.getItemMeta().getPersistentDataContainer().get(rodIdKey, PersistentDataType.STRING);
        if (raw == null) return null;
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private boolean isArrowCannonRod(ItemStack item) {
        if (item == null || item.getType() != Material.FISHING_ROD || !item.hasItemMeta()) {
            return false;
        }
        return item.getItemMeta().getPersistentDataContainer().has(cannonRodKey, PersistentDataType.BYTE);
    }

    private ItemStack getHeldCustomRod(Player player) {
        ItemStack main = player.getInventory().getItemInMainHand();
        if (getStasisRodId(main) != null || isArrowCannonRod(main)) return main;
        ItemStack off = player.getInventory().getItemInOffHand();
        if (getStasisRodId(off) != null || isArrowCannonRod(off)) return off;
        return null;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onProjectileLaunch(ProjectileLaunchEvent event) {
        if (!(event.getEntity() instanceof FishHook hook)) return;
        if (!(hook.getShooter() instanceof Player player)) return;

        ItemStack rod = getHeldCustomRod(player);
        if (rod == null) return;

        // 1. Handle Arrow Cannon Rod (silent trigger, no chat messages)
        if (isArrowCannonRod(rod)) {
            event.setCancelled(true);
            fireArrowCannon(player);
            return;
        }

        // 2. Handle Unique Stasis Rod
        UUID rodUuid = getStasisRodId(rod);
        if (rodUuid == null) return;

        if (activeStasis.containsKey(rodUuid)) {
            event.setCancelled(true);
            removeStasisStand(rodUuid);
            player.sendMessage(Component.text("Stasis triggered! Pressure plate released.", NamedTextColor.YELLOW));
            return;
        }

        hook.getPersistentDataContainer().set(rodIdKey, PersistentDataType.STRING, rodUuid.toString());
        trackBobber(player, hook, rodUuid);
    }
    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerFish(PlayerFishEvent event) {
        Player player = event.getPlayer();
        FishHook hook = event.getHook();

        String rawRodId = hook.getPersistentDataContainer().get(rodIdKey, PersistentDataType.STRING);
        if (rawRodId == null) return;

        UUID rodUuid;
        try {
            rodUuid = UUID.fromString(rawRodId);
        } catch (IllegalArgumentException e) {
            return;
        }

        PlayerFishEvent.State state = event.getState();
        if (state == PlayerFishEvent.State.REEL_IN
                || state == PlayerFishEvent.State.IN_GROUND
                || state == PlayerFishEvent.State.CAUGHT_ENTITY
                || state == PlayerFishEvent.State.CAUGHT_FISH
                || state == PlayerFishEvent.State.FAILED_ATTEMPT) {

            if (activeStasis.containsKey(rodUuid)) {
                removeStasisStand(rodUuid);
                player.sendMessage(Component.text("Stasis triggered! Pressure plate released.", NamedTextColor.YELLOW));
            }
        }
    }

    private void trackBobber(Player player, FishHook hook, UUID rodUuid) {
        new BukkitRunnable() {
            @Override
            public void run() {
                if (!hook.isValid() || hook.isDead() || !player.isOnline()) {
                    cancel();
                    return;
                }

                if (activeStasis.containsKey(rodUuid)) {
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
                    spawnStasisStand(rodUuid, plateBlock.getLocation());
                    player.sendMessage(Component.text("Stasis locked on pressure plate!", NamedTextColor.AQUA));
                    cancel();
                }
            }
        }.runTaskTimer(this, 1L, 1L);
    }

    private void spawnStasisStand(UUID rodUuid, Location blockLoc) {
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

        activeStasis.put(rodUuid, new StasisData(stand.getUniqueId(), spawnLoc));
        saveData();
    }

    private void removeStasisStand(UUID rodUuid) {
        StasisData data = activeStasis.remove(rodUuid);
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

    // Orbital Arrow Railgun Strike (160 high-velocity arrows in a 5-block radius, angled from the sky)
    private void fireArrowCannon(Player shooter) {
        World world = shooter.getWorld();
        Location eyeLoc = shooter.getEyeLocation();
        Vector lookDir = eyeLoc.getDirection().normalize();

        RayTraceResult ray = world.rayTrace(
                eyeLoc,
                lookDir,
                150.0,
                FluidCollisionMode.NEVER,
                true,
                0.5,
                entity -> !entity.getUniqueId().equals(shooter.getUniqueId())
        );

        Location targetCenter;
        if (ray != null && ray.getHitPosition() != null) {
            targetCenter = ray.getHitPosition().toLocation(world);
        } else {
            targetCenter = eyeLoc.clone().add(lookDir.multiply(60.0));
        }

        // Slight horizontal offset in the sky so arrows descend at a realistic railgun angle
        Vector horizontalAngle = new Vector(-lookDir.getX(), 0, -lookDir.getZ());
        if (horizontalAngle.lengthSquared() < 0.001) {
            horizontalAngle = new Vector(0.25, 0, 0.15);
        } else {
            horizontalAngle.normalize().multiply(12.0); // 12 blocks offset over 45 blocks height (~15 degree angle)
        }

        UUID shooterUuid = shooter.getUniqueId();

        // Fire 4 staggered waves of 40 arrows (160 total) so invulnerability frames don't block totem pops
        new BukkitRunnable() {
            int wave = 0;

            @Override
            public void run() {
                if (wave >= 4) {
                    cancel();
                    return;
                }

                ThreadLocalRandom rng = ThreadLocalRandom.current();
                for (int i = 0; i < 40; i++) {
                    double angle = rng.nextDouble(0, Math.PI * 2);
                    double radius = Math.sqrt(rng.nextDouble()) * 5.0; // Uniform 5-block radius
                    double offsetX = Math.cos(angle) * radius;
                    double offsetZ = Math.sin(angle) * radius;

                    Location impactPoint = targetCenter.clone().add(offsetX, 0.0, offsetZ);
                    Location spawnPoint = impactPoint.clone().add(horizontalAngle.getX(), 45.0, horizontalAngle.getZ());

                    Vector velocity = impactPoint.toVector().subtract(spawnPoint.toVector()).normalize().multiply(6.5);

                    Arrow arrow = world.spawnArrow(spawnPoint, velocity, 6.5f, 0.4f);
                    arrow.setShooter(shooter);
                    arrow.setDamage(40.0);
                    arrow.setPierceLevel(4);
                    arrow.setCritical(true);
                    arrow.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
                    arrow.getPersistentDataContainer().set(cannonArrowOwnerKey, PersistentDataType.STRING, shooterUuid.toString());
                }

                wave++;
            }
        }.runTaskTimer(this, 0L, 2L);
    }

    // Prevent shooter from ever taking accidental damage from their own Arrow Cannon
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onCannonArrowDamage(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Arrow arrow)) return;
        String ownerRaw = arrow.getPersistentDataContainer().get(cannonArrowOwnerKey, PersistentDataType.STRING);
        if (ownerRaw == null) return;

        if (event.getEntity().getUniqueId().toString().equals(ownerRaw)) {
            event.setCancelled(true);
            arrow.remove();
        }
    }

    // Clean up cannon arrows immediately after landing so they don't lag the server
    @EventHandler
    public void onCannonArrowHit(ProjectileHitEvent event) {
        if (!(event.getEntity() instanceof Arrow arrow)) return;
        if (!arrow.getPersistentDataContainer().has(cannonArrowOwnerKey, PersistentDataType.STRING)) return;

        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (arrow.isValid()) {
                arrow.remove();
            }
        }, 5L);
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
                UUID rodUuid = UUID.fromString(key);
                UUID standUuid = UUID.fromString(dataConfig.getString("stasis." + key + ".stand"));
                String worldName = dataConfig.getString("stasis." + key + ".world");
                double x = dataConfig.getDouble("stasis." + key + ".x");
                double y = dataConfig.getDouble("stasis." + key + ".y");
                double z = dataConfig.getDouble("stasis." + key + ".z");

                World world = Bukkit.getWorld(worldName);
                if (world != null) {
                    Location loc = new Location(world, x, y, z);
                    loc.getChunk().addPluginChunkTicket(this);
                    activeStasis.put(rodUuid, new StasisData(standUuid, loc));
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
