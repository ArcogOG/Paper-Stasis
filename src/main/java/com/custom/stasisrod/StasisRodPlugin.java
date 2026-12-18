package com.custom.stasisrod;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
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
import org.bukkit.entity.WindCharge;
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
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;

public class StasisRodPlugin extends JavaPlugin implements Listener, CommandExecutor {

    private NamespacedKey rodIdKey;
    private NamespacedKey cannonRodKey;
    private NamespacedKey syncedCoordKey;
    private NamespacedKey breezeRodKey;
    private NamespacedKey machineGunRodKey;
    private NamespacedKey stasisNoRodKey;
    private NamespacedKey cannonArrowOwnerKey;
    private NamespacedKey shortDespawnArrowKey;
    private NamespacedKey standKey;

    private File dataFile;
    private YamlConfiguration dataConfig;
    private final Map<UUID, StasisData> activeStasis = new HashMap<>();
    private final Set<UUID> awaitingCoordInput = new HashSet<>();

    private record StasisData(UUID standUuid, Location location) {}

    @Override
    public void onEnable() {
        rodIdKey = new NamespacedKey(this, "stasis_rod_uuid");
        cannonRodKey = new NamespacedKey(this, "arrow_cannon_rod");
        syncedCoordKey = new NamespacedKey(this, "arrow_cannon_synced_coord");
        breezeRodKey = new NamespacedKey(this, "cannon_breeze_rod");
        machineGunRodKey = new NamespacedKey(this, "arrow_machine_gun_rod");
        stasisNoRodKey = new NamespacedKey(this, "stasis_no_rod");
        cannonArrowOwnerKey = new NamespacedKey(this, "arrow_cannon_owner");
        shortDespawnArrowKey = new NamespacedKey(this, "short_despawn_arrow");
        standKey = new NamespacedKey(this, "stasis_stand");

        loadData();

        getServer().getPluginManager().registerEvents(this, this);
        String[] cmds = {"stasis", "arrowcannon", "acsynccoord", "cannonbreeze", "arrowmachinegun", "stasisno", "cannonrename", "machinecannon", "stasisupdate"};
        for (String cmd : cmds) {
            if (getCommand(cmd) != null) {
                getCommand(cmd).setExecutor(this);
            }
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

        String cmd = command.getName().toLowerCase();

        if (cmd.equals("stasis")) {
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

        if (cmd.equals("arrowcannon")) {
            player.getInventory().addItem(createOneDurabilityRod(cannonRodKey));
            player.sendMessage(Component.text("You received Arrow Cannon Rod", NamedTextColor.GREEN));
            return true;
        }

        if (cmd.equals("cannonbreeze")) {
            player.getInventory().addItem(createOneDurabilityRod(breezeRodKey));
            return true;
        }

        if (cmd.equals("arrowmachinegun")) {
            player.getInventory().addItem(createOneDurabilityRod(machineGunRodKey));
            return true;
        }

        if (cmd.equals("stasisno")) {
            player.getInventory().addItem(createOneDurabilityRod(stasisNoRodKey));
            return true;
        }

        if (cmd.equals("cannonrename")) {
            if (args.length == 0) {
                player.sendMessage(Component.text("Usage: /cannonrename <name>", NamedTextColor.RED));
                return true;
            }
            ItemStack held = player.getInventory().getItemInMainHand();
            if (held.getType() == Material.AIR) {
                player.sendMessage(Component.text("Hold an item in your hand to rename it.", NamedTextColor.RED));
                return true;
            }
            String newName = String.join(" ", args);
            ItemMeta meta = held.getItemMeta();
            meta.displayName(Component.text(newName));
            held.setItemMeta(meta);
            return true;
        }

        if (cmd.equals("machinecannon")) {
            Location target = getLookTarget(player, 100.0);
            MachineCannonBuilder.buildComplexCannon(target);
            return true;
        }

        if (cmd.equals("stasisupdate")) {
            PluginUpdater.downloadUpdate(this, sender, getFile());
            return true;
        }

        if (cmd.equals("acsynccoord")) {
            ItemStack held = player.getInventory().getItemInMainHand();
            if (!isTaggedRod(held, cannonRodKey)) {
                player.sendMessage(Component.text("Hold an Arrow Cannon Rod in your main hand first.", NamedTextColor.RED));
                return true;
            }

            if (args.length == 3) {
                if (applyCoordsToRod(held, args[0], args[1], args[2])) {
                    player.sendMessage(Component.text("Arrow cannon synced", NamedTextColor.GREEN));
                } else {
                    player.sendMessage(Component.text("Invalid coordinates. Use numbers: x y z", NamedTextColor.RED));
                }
            } else {
                awaitingCoordInput.add(player.getUniqueId());
                player.sendMessage(Component.text("Type coordinates in chat (x y z) — hidden from other players:", NamedTextColor.YELLOW));
            }
            return true;
        }

        return false;
    }
    @EventHandler(priority = EventPriority.LOWEST)
    public void onPrivateCoordChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        if (!awaitingCoordInput.contains(player.getUniqueId())) return;

        event.setCancelled(true);
        awaitingCoordInput.remove(player.getUniqueId());

        String raw = PlainTextComponentSerializer.plainText().serialize(event.message()).trim();
        String[] parts = raw.replace(",", " ").trim().split("\\s+");

        Bukkit.getScheduler().runTask(this, () -> {
            ItemStack held = player.getInventory().getItemInMainHand();
            if (!isTaggedRod(held, cannonRodKey)) {
                player.sendMessage(Component.text("You must still be holding the Arrow Cannon Rod.", NamedTextColor.RED));
                return;
            }
            if (parts.length == 3 && applyCoordsToRod(held, parts[0], parts[1], parts[2])) {
                player.sendMessage(Component.text("Arrow cannon synced", NamedTextColor.GREEN));
            } else {
                player.sendMessage(Component.text("Invalid coordinates. Run /acsynccoord again.", NamedTextColor.RED));
            }
        });
    }

    private boolean applyCoordsToRod(ItemStack rod, String sx, String sy, String sz) {
        try {
            double x = Double.parseDouble(sx.replace(",", ""));
            double y = Double.parseDouble(sy.replace(",", ""));
            double z = Double.parseDouble(sz.replace(",", ""));
            ItemMeta meta = rod.getItemMeta();
            meta.getPersistentDataContainer().set(syncedCoordKey, PersistentDataType.STRING, x + ";" + y + ";" + z);
            rod.setItemMeta(meta);
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private ItemStack createOneDurabilityRod(NamespacedKey tagKey) {
        ItemStack rod = new ItemStack(Material.FISHING_ROD);
        ItemMeta meta = rod.getItemMeta();
        if (meta instanceof Damageable damageable) {
            damageable.setDamage(Material.FISHING_ROD.getMaxDurability() - 1);
        }
        if (tagKey != null) {
            meta.getPersistentDataContainer().set(tagKey, PersistentDataType.BYTE, (byte) 1);
        }
        rod.setItemMeta(meta);
        return rod;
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

    private boolean isTaggedRod(ItemStack item, NamespacedKey key) {
        if (item == null || item.getType() != Material.FISHING_ROD || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer().has(key, PersistentDataType.BYTE);
    }

    private boolean isAnyCustomRod(ItemStack item) {
        return getStasisRodId(item) != null
                || isTaggedRod(item, cannonRodKey)
                || isTaggedRod(item, breezeRodKey)
                || isTaggedRod(item, machineGunRodKey)
                || isTaggedRod(item, stasisNoRodKey);
    }

    private EquipmentSlot getHeldCustomRodSlot(Player player) {
        if (isAnyCustomRod(player.getInventory().getItemInMainHand())) return EquipmentSlot.HAND;
        if (isAnyCustomRod(player.getInventory().getItemInOffHand())) return EquipmentSlot.OFF_HAND;
        return null;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onProjectileLaunch(ProjectileLaunchEvent event) {
        if (!(event.getEntity() instanceof FishHook hook)) return;
        if (!(hook.getShooter() instanceof Player player)) return;

        EquipmentSlot slot = getHeldCustomRodSlot(player);
        if (slot == null) return;

        ItemStack rod = player.getInventory().getItem(slot);

        if (isTaggedRod(rod, stasisNoRodKey)) {
            consumeSingleUseRod(player, slot, rod);
            return;
        }

        if (isTaggedRod(rod, cannonRodKey)) {
            event.setCancelled(true);
            consumeSingleUseRod(player, slot, rod);

            String syncedRaw = rod.getItemMeta().getPersistentDataContainer().get(syncedCoordKey, PersistentDataType.STRING);
            if (syncedRaw != null) {
                String[] c = syncedRaw.split(";");
                Location target = new Location(player.getWorld(), Double.parseDouble(c[0]), Double.parseDouble(c[1]), Double.parseDouble(c[2]));
                fireArrowCannon(player, target, true);
            } else {
                fireArrowCannon(player, getLookTarget(player, 150.0), false);
            }
            return;
        }

        if (isTaggedRod(rod, breezeRodKey)) {
            event.setCancelled(true);
            consumeSingleUseRod(player, slot, rod);
            Location lockedTarget = getLookTarget(player, 150.0);
            Bukkit.getScheduler().runTaskLater(this, () -> fireCannonBreeze(player, lockedTarget), 10L);
            return;
        }

        if (isTaggedRod(rod, machineGunRodKey)) {
            event.setCancelled(true);
            consumeSingleUseRod(player, slot, rod);
            fireArrowMachineGun(player);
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
    private void consumeSingleUseRod(Player player, EquipmentSlot slot, ItemStack rod) {
        if (rod.getAmount() != 1) {
            rod.setAmount(rod.getAmount() - 1);
        } else {
            player.getInventory().setItem(slot, null);
        }
        player.playSound(player.getLocation(), Sound.ENTITY_ITEM_BREAK, 1.0f, 1.0f);
    }

    private Location getLookTarget(Player player, double maxDistance) {
        World world = player.getWorld();
        Location eyeLoc = player.getEyeLocation();
        Vector lookDir = eyeLoc.getDirection().normalize();
        RayTraceResult ray = world.rayTrace(eyeLoc, lookDir, maxDistance, FluidCollisionMode.NEVER, true, 0.5, entity -> !entity.getUniqueId().equals(player.getUniqueId()));
        return (ray != null && ray.getHitPosition() != null) ? ray.getHitPosition().toLocation(world) : eyeLoc.clone().add(lookDir.multiply(60.0));
    }

    private void fireArrowMachineGun(Player shooter) {
        UUID shooterUuid = shooter.getUniqueId();

        new BukkitRunnable() {
            int shots = 0;

            @Override
            public void run() {
                if (shots == 15 || !shooter.isOnline() || shooter.isDead()) {
                    cancel();
                    return;
                }

                World world = shooter.getWorld();
                Location eyeLoc = shooter.getEyeLocation();
                Vector dir = eyeLoc.getDirection().normalize();
                Location muzzleLoc = eyeLoc.clone().add(dir.clone().multiply(1.4));

                if (shots % 3 == 0) {
                    world.spawnParticle(Particle.GUST_EMITTER_SMALL, muzzleLoc, 1, 0.0, 0.0, 0.0, 0.0);
                    world.playSound(muzzleLoc, Sound.ENTITY_WIND_CHARGE_WIND_BURST, 1.0f, 1.0f);
                }

                Arrow arrow = world.spawnArrow(muzzleLoc, dir.clone().multiply(36.0), 36.0f, 0.0f);
                arrow.setShooter(shooter);
                arrow.setDamage(120.0);
                arrow.setPierceLevel(4);
                arrow.setCritical(true);
                arrow.setPickupStatus(AbstractArrow.PickupStatus.CREATIVE_ONLY);
                arrow.getPersistentDataContainer().set(cannonArrowOwnerKey, PersistentDataType.STRING, shooterUuid.toString());
                arrow.getPersistentDataContainer().set(shortDespawnArrowKey, PersistentDataType.BYTE, (byte) 1);

                shots++;
            }
        }.runTaskTimer(this, 0L, 7L);
    }

    private void fireCannonBreeze(Player shooter, Location center) {
        World world = center.getWorld();
        if (world == null) return;

        IntStream.range(0, 12).forEach(i -> {
            double angle = (Math.PI * 2 * i) / 12.0;
            double r = (i == 0) ? 0.0 : 2.2;
            Location spawnLoc = center.clone().add(Math.cos(angle) * r, 0.6, Math.sin(angle) * r);
            WindCharge wc = world.spawn(spawnLoc, WindCharge.class);
            wc.setShooter(shooter);
            wc.setVelocity(new Vector(0, -1.5, 0));
        });

        for (Entity entity : world.getNearbyEntities(center, 3.0, 3.0, 3.0)) {
            if (entity instanceof Player target) {
                double deltaY = Math.max(10.0, 319.0 - target.getLocation().getY());
                double launchVy = Math.min(10.0, Math.sqrt(deltaY) * 0.44 + 0.8);
                Vector current = target.getVelocity();
                target.setVelocity(new Vector(current.getX() * 0.2, launchVy, current.getZ() * 0.2));
            }
        }
    }

    private void fireArrowCannon(Player shooter, Location targetCenter, boolean synced) {
        World world = shooter.getWorld();
        Vector lookDir = shooter.getEyeLocation().getDirection().normalize();

        Vector horizontalAngle = new Vector(-lookDir.getX(), 0, -lookDir.getZ());
        if (Double.compare(horizontalAngle.lengthSquared(), 0.001) == -1) {
            horizontalAngle = new Vector(0.25, 0, 0.15);
        } else {
            horizontalAngle.normalize().multiply(6.0);
        }

        final Vector finalHorizontalAngle = horizontalAngle;
        UUID shooterUuid = shooter.getUniqueId();
        final double goldenAngle = Math.PI * (3.0 - Math.sqrt(5.0));

        final int arrowsPerWave = synced ? 150 : 75;
        final int coreCount = synced ? 100 : 50;
        final int outerCount = synced ? 50 : 25;
        final double coreRadius = synced ? 7.0 : 3.5;
        final double maxRadius = synced ? 10.0 : 5.0;

        new BukkitRunnable() {
            int wave = 0;

            @Override
            public void run() {
                if (wave == 3) {
                    cancel();
                    return;
                }

                IntStream.range(0, arrowsPerWave).forEach(i -> {
                    double radius;
                    if (Math.min(i, coreCount - 1) == i) {
                        radius = coreRadius * Math.sqrt((i + 0.5) / coreCount);
                    } else {
                        int outerIdx = i - coreCount;
                        double t = (outerIdx + 0.5) / outerCount;
                        radius = Math.sqrt(coreRadius * coreRadius + t * (maxRadius * maxRadius - coreRadius * coreRadius));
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
                });

                wave++;
            }
        }.runTaskTimer(this, 20L, 2L);
    }
    @EventHandler
    public void onCannonArrowHit(ProjectileHitEvent event) {
        if (!(event.getEntity() instanceof Arrow arrow)) return;
        if (!arrow.getPersistentDataContainer().has(cannonArrowOwnerKey, PersistentDataType.STRING)) return;

        long delay = arrow.getPersistentDataContainer().has(shortDespawnArrowKey, PersistentDataType.BYTE) ? 100L : 200L;
        Bukkit.getScheduler().runTaskLater(this, () -> { if (arrow.isValid()) arrow.remove(); }, delay);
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
            Bukkit.getScheduler().runTask(this, () -> { if (living.isValid() && !living.isDead()) living.setNoDamageTicks(0); });
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerFish(PlayerFishEvent event) {
        Player player = event.getPlayer();
        FishHook hook = event.getHook();
        String rawRodId = hook.getPersistentDataContainer().get(rodIdKey, PersistentDataType.STRING);
        if (rawRodId == null) return;

        UUID rodUuid;
        try { rodUuid = UUID.fromString(rawRodId); } catch (IllegalArgumentException e) { return; }

        PlayerFishEvent.State state = event.getState();
        if (state == PlayerFishEvent.State.REEL_IN || state == PlayerFishEvent.State.IN_GROUND
                || state == PlayerFishEvent.State.CAUGHT_ENTITY || state == PlayerFishEvent.State.CAUGHT_FISH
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
                Block plateBlock = Tag.PRESSURE_PLATES.isTagged(blockAt.getType()) ? blockAt
                        : (Tag.PRESSURE_PLATES.isTagged(blockBelow.getType()) ? blockBelow : null);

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
                        if (Double.compare(nearby.getLocation().distanceSquared(loc), 1.5) == -1) nearby.remove();
                    }
                }
            }
            boolean chunkStillUsed = activeStasis.values().stream()
                    .anyMatch(other -> other.location().getWorld().equals(loc.getWorld())
                            && other.location().getChunk().getX() == loc.getChunk().getX()
                            && other.location().getChunk().getZ() == loc.getChunk().getZ());
            if (!chunkStillUsed) loc.getChunk().removePluginChunkTicket(this);
        }
        saveData();
    }

    @EventHandler
    public void onStandDamage(EntityDamageEvent event) {
        if (event.getEntity().getPersistentDataContainer().has(standKey, PersistentDataType.BYTE)) event.setCancelled(true);
    }

    @EventHandler
    public void onStandInteract(PlayerInteractEntityEvent event) {
        if (event.getRightClicked().getPersistentDataContainer().has(standKey, PersistentDataType.BYTE)) event.setCancelled(true);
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
                World world = Bukkit.getWorld(dataConfig.getString("stasis." + key + ".world"));
                if (world != null) {
                    Location loc = new Location(world, dataConfig.getDouble("stasis." + key + ".x"), dataConfig.getDouble("stasis." + key + ".y"), dataConfig.getDouble("stasis." + key + ".z"));
                    loc.getChunk().addPluginChunkTicket(this);
                    activeStasis.put(rodUuid, new StasisData(standUuid, loc));
                }
            } catch (Exception ignored) {}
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
        try { dataConfig.save(dataFile); } catch (IOException e) { getLogger().warning("Failed to save stasis data: " + e.getMessage()); }
    }
}
