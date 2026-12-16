package com.custom.stasisrod;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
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
import org.bukkit.entity.LivingEntity;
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
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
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

public class StasisRodPlugin extends JavaPlugin implements Listener, CommandExecutor {

    private NamespacedKey rodIdKey;
    private NamespacedKey cannonRodKey;
    private NamespacedKey cannonArrowOwnerKey;
    private NamespacedKey standKey;

    private File dataFile;
    private YamlConfiguration dataConfig;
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
                    Component.text("Single-use orbital arrow railgun.", NamedTextColor.GRAY)
                            .decoration(TextDecoration.ITALIC, false),
                    Component.text("Right-click to call a strike on your target.", NamedTextColor.GRAY)
                            .decoration(TextDecoration.ITALIC, false),
                    Component.empty(),
                    Component.text("Made by Arcog", NamedTextColor.DARK_GRAY)
                            .decoration(TextDecoration.ITALIC, false)
            ));
            if (meta instanceof Damageable damageable) {
                damageable.setDamage(Material.FISHING_ROD.getMaxDurability() - 1);
            }
            meta.getPersistentDataContainer().set(cannonRodKey, PersistentDataType.BYTE, (byte) 1);
            cannonRod.setItemMeta(meta);

            player.getInventory().addItem(cannonRod);
            player.sendMessage(Component.text("You received Arrow Cannon Rod", NamedTextColor.GREEN));
            return true;
        }

        return false;
    }

    private UUID getStasisRodId(ItemStack item) {
        if (item == null || item.getType() != Material.FISHING_ROD || !item.hasItemMeta()) return null;
        String raw = item.getItemMeta().getPersistentDataContainer().get(rodIdKey, PersistentDataType.STRING);
        if (raw == null) return null;
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private boolean isArrowCannonRod(ItemStack item) {
        if (item == null || item.getType() != Material.FISHING_ROD || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer().has(cannonRodKey, PersistentDataType.BYTE);
    }

    private EquipmentSlot getHeldCustomRodSlot(Player player) {
        ItemStack main = player.getInventory().getItemInMainHand();
        if (getStasisRodId(main) != null || isArrowCannonRod(main)) return EquipmentSlot.HAND;
        ItemStack off = player.getInventory().getItemInOffHand();
        if (getStasisRodId(off) != null || isArrowCannonRod(off)) return EquipmentSlot.OFF_HAND;
        return null;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onProjectileLaunch(ProjectileLaunchEvent event) {
        if (!(event.getEntity() instanceof FishHook hook)) return;
        if (!(hook.getShooter() instanceof Player player)) return;

        EquipmentSlot slot = getHeldCustomRodSlot(player);
        if (slot == null) return;

        ItemStack rod = player.getInventory().getItem(slot);

        if (isArrowCannonRod(rod)) {
            event.setCancelled(true);
            if (rod.getAmount() > 1) {
                rod.setAmount(rod.getAmount() - 1);
            } else {
                player.getInventory().setItem(slot, null);
            }
            player.playSound(player.getLocation(), Sound.ENTITY_ITEM_BREAK, 1.0f, 1.0f);
            fireArrowCannon(player);
            return;
        }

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
                if (!hook.isValid() || hook.isDead() || !player.isOnline() || activeStasis.containsKey(rodUuid)) {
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

        Location targetCenter = (ray != null && ray.getHitPosition() != null)
                ? ray.getHitPosition().toLocation(world)
                : eyeLoc.clone().add(lookDir.multiply(60.0));

        Vector horizontalAngle = new Vector(-lookDir.getX(), 0, -lookDir.getZ());
        if (horizontalAngle.lengthSquared() < 0.001) {
            horizontalAngle = new Vector(0.25, 0, 0.15);
        } else {
            horizontalAngle.normalize().multiply(6.0);
        }

        final Vector finalHorizontalAngle = horizontalAngle;
        UUID shooterUuid = shooter.getUniqueId();
        final double goldenAngle = Math.PI * (3.0 - Math.sqrt(5.0));

        new BukkitRunnable() {
            int wave = 0;

            @Override
            public void run() {
                if (wave >= 3) {
                    cancel();
                    return;
                }

                for (int i = 0; i < 75; i++) {
                    double radius;
                    if (i < 50) {
                        radius = 3.5 * Math.sqrt((i + 0.5) / 50.0);
                    } else {
                        int outerIdx = i - 50;
                        double t = (outerIdx + 0.5) / 25.0;
                        radius = Math.sqrt(3.5 * 3.5 + t * (5.0 * 5.0 - 3.5 * 3.5));
                    }

                    double theta = (i + wave * 23) * goldenAngle;
                    double offsetX = Math.cos(theta) * radius;
                    double offsetZ = Math.sin(theta) * radius;

                    Location impactPoint = targetCenter.clone().add(offsetX, 0.0, offsetZ);
                    Location spawnPoint = impactPoint.clone().add(finalHorizontalAngle.getX(), 22.0, finalHorizontalAngle.getZ());

                    Vector velocity = impactPoint.toVector().subtract(spawnPoint.toVector()).normalize().multiply(36.0);

                    Arrow arrow = world.spawnArrow(spawnPoint, velocity, 36.0f, 0.05f);
                    arrow.setShooter(shooter);
                    arrow.setDamage(120.0);
                    arrow.setPierceLevel(4);
                    arrow.setCritical(true);
                    arrow.setPickupStatus(AbstractArrow.PickupStatus.CREATIVE_ONLY);
                    arrow.getPersistentDataContainer().set(cannonArrowOwnerKey, PersistentDataType.STRING, shooterUuid.toString());
                }

                wave++;
            }
        }.runTaskTimer(this, 20L, 2L);
    }

    @EventHandler
    public void onCannonArrowHit(ProjectileHitEvent event) {
        if (!(event.getEntity() instanceof Arrow arrow)) return;
        if (!arrow.getPersistentDataContainer().has(cannonArrowOwnerKey, PersistentDataType.STRING)) return;

        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (arrow.isValid()) {
                arrow.remove();
            }
        }, 200L);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onCannonArrowDamage(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Arrow arrow)) return;
        String ownerRaw = arrow.getPersistentDataContainer().get(cannonArrowOwnerKey, PersistentDataType.STRING);
        if (ownerRaw == null) return;

        if (event.getEntity().getUniqueId().toString().equals(ownerRaw)) {
            event.setCancelled(true);
            arrow.remove();
            return;
        }

        if (event.getEntity() instanceof LivingEntity living) {
            living.setNoDamageTicks(0);
            Bukkit.getScheduler().runTask(this, () -> {
                if (living.isValid() && !living.isDead()) {
                    living.setNoDamageTicks(0);
                }
            });
        }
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
        if (!dataFile.exists()) return;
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
        if (dataFile == null) dataFile = new File(getDataFolder(), "data.yml");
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
