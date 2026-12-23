package com.custom.stasisrod;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.EnderPearl;
import org.bukkit.entity.Entity;
import org.bukkit.entity.FishHook;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.WindCharge;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.IntStream;

public final class StasisRodPlugin extends JavaPlugin implements Listener {

    private NamespacedKey stasisRodUuidKey;
    private NamespacedKey rodTypeKey;
    private NamespacedKey ownerUuidKey;
    private NamespacedKey trustedFlagKey;
    private NamespacedKey syncedCoordKey;
    private NamespacedKey pearlTargetKey;
    private NamespacedKey cannonArrowOwnerKey;
    private NamespacedKey shortDespawnKey;

    private final Map<UUID, UUID> activeStands = new HashMap<>();
    private final Set<UUID> awaitingSyncChat = new HashSet<>();
    private final Set<UUID> activeCannonVictims = new HashSet<>();
    private File dataFile;
    private YamlConfiguration dataConfig;
    @Override
    public void onEnable() {
        stasisRodUuidKey = new NamespacedKey(this, "stasis_rod_uuid");
        rodTypeKey = new NamespacedKey(this, "custom_rod_type");
        ownerUuidKey = new NamespacedKey(this, "cannon_owner_uuid");
        trustedFlagKey = new NamespacedKey(this, "cannon_trusted");
        syncedCoordKey = new NamespacedKey(this, "arrow_cannon_synced_coord");
        pearlTargetKey = new NamespacedKey(this, "pearl_cannon_target");
        cannonArrowOwnerKey = new NamespacedKey(this, "cannon_arrow_owner");
        shortDespawnKey = new NamespacedKey(this, "short_despawn_arrow");

        Bukkit.getPluginManager().registerEvents(this, this);
        loadStasisData();
    }

    @Override
    public void onDisable() {
        saveStasisData();
    }

    private ItemStack createStasisRod() {
        ItemStack rod = new ItemStack(Material.FISHING_ROD);
        ItemMeta meta = rod.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text("Stasis Rod", NamedTextColor.AQUA, TextDecoration.BOLD)
                    .decoration(TextDecoration.ITALIC, false));
            meta.lore(Arrays.asList(
                    Component.text("Cast onto a pressure plate to hold it down.", NamedTextColor.GRAY)
                            .decoration(TextDecoration.ITALIC, false),
                    Component.text("Made by Arcog", NamedTextColor.DARK_GRAY)
                            .decoration(TextDecoration.ITALIC, false)
            ));
            meta.setUnbreakable(true);
            meta.getPersistentDataContainer().set(stasisRodUuidKey, PersistentDataType.STRING, UUID.randomUUID().toString());
            rod.setItemMeta(meta);
        }
        return rod;
    }

    private ItemStack createOneDurabilityRod(String type, UUID owner) {
        ItemStack rod = new ItemStack(Material.FISHING_ROD);
        ItemMeta meta = rod.getItemMeta();
        if (meta instanceof Damageable dmg) {
            dmg.setDamage(Material.FISHING_ROD.getMaxDurability() - 1);
            PersistentDataContainer pdc = dmg.getPersistentDataContainer();
            pdc.set(rodTypeKey, PersistentDataType.STRING, type);
            if (owner != null) {
                pdc.set(ownerUuidKey, PersistentDataType.STRING, owner.toString());
            }
            rod.setItemMeta(dmg);
        }
        return rod;
    }

    private boolean isAuthorizedUser(Player player, PersistentDataContainer pdc) {
        if (pdc.getOrDefault(trustedFlagKey, PersistentDataType.BYTE, (byte) 0) == (byte) 1) {
            return true;
        }
        String ownerStr = pdc.get(ownerUuidKey, PersistentDataType.STRING);
        return ownerStr == null || ownerStr.equals(player.getUniqueId().toString());
    }

    private void snapRod(Player player, EquipmentSlot hand) {
        if (hand == EquipmentSlot.OFF_HAND) {
            player.getInventory().setItemInOffHand(null);
        } else {
            player.getInventory().setItemInMainHand(null);
        }
        player.playSound(player.getLocation(), Sound.ENTITY_ITEM_BREAK, 1.0f, 1.0f);
    }
    @EventHandler(priority = EventPriority.HIGH)
    public void onRightClick(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        ItemStack item = event.getItem();
        if (item == null || item.getType() != Material.FISHING_ROD || !item.hasItemMeta()) {
            return;
        }
        Player player = event.getPlayer();
        PersistentDataContainer pdc = item.getItemMeta().getPersistentDataContainer();

        if (pdc.has(stasisRodUuidKey, PersistentDataType.STRING)) {
            UUID rodId = UUID.fromString(pdc.get(stasisRodUuidKey, PersistentDataType.STRING));
            if (activeStands.containsKey(rodId)) {
                event.setCancelled(true);
                removeStasisStand(rodId);
                player.sendMessage(Component.text("Stasis plate released.", NamedTextColor.YELLOW));
            }
            return;
        }

        String type = pdc.get(rodTypeKey, PersistentDataType.STRING);
        if (type == null || type.equals("stasisno")) {
            return;
        }
        event.setCancelled(true);
        snapRod(player, event.getHand());
        if (!isAuthorizedUser(player, pdc)) {
            return;
        }
        switch (type) {
            case "arrowcannon" -> triggerArrowCannon(player, pdc.get(syncedCoordKey, PersistentDataType.STRING));
            case "cannonbreeze" -> triggerCannonBreeze(player);
            case "arrowmachinegun" -> triggerArrowMachineGun(player);
            case "pearlcannon" -> triggerPearlCannon(player, pdc.get(pearlTargetKey, PersistentDataType.STRING));
            default -> { }
        }
    }

    @EventHandler
    public void onPlayerFish(PlayerFishEvent event) {
        ItemStack rod = event.getPlayer().getInventory().getItemInMainHand();
        EquipmentSlot hand = EquipmentSlot.HAND;
        if (rod.getType() != Material.FISHING_ROD) {
            rod = event.getPlayer().getInventory().getItemInOffHand();
            hand = EquipmentSlot.OFF_HAND;
        }
        if (rod.getType() != Material.FISHING_ROD || !rod.hasItemMeta()) {
            return;
        }
        PersistentDataContainer pdc = rod.getItemMeta().getPersistentDataContainer();
        if (pdc.has(stasisRodUuidKey, PersistentDataType.STRING)) {
            UUID rodId = UUID.fromString(pdc.get(stasisRodUuidKey, PersistentDataType.STRING));
            if (event.getState() == PlayerFishEvent.State.FISHING) {
                trackBobber(event.getHook(), rodId);
            } else {
                removeStasisStand(rodId);
            }
            return;
        }
        if ("stasisno".equals(pdc.get(rodTypeKey, PersistentDataType.STRING))
                && event.getState() != PlayerFishEvent.State.FISHING) {
            snapRod(event.getPlayer(), hand);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCannonArrowDamage(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof AbstractArrow arrow)) {
            return;
        }
        String ownerStr = arrow.getPersistentDataContainer().get(cannonArrowOwnerKey, PersistentDataType.STRING);
        if (ownerStr == null) {
            return;
        }
        if (event.getEntity().getUniqueId().toString().equals(ownerStr)) {
            event.setCancelled(true);
            return;
        }
        if (event.getEntity() instanceof LivingEntity living) {
            living.setNoDamageTicks(0);
            Bukkit.getScheduler().runTask(this, () -> living.setNoDamageTicks(0));
            if (living instanceof Player victim) {
                UUID id = victim.getUniqueId();
                activeCannonVictims.add(id);
                Bukkit.getScheduler().runTask(this, () -> activeCannonVictims.remove(id));
            }
        }
    }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCannonArmorDamage(PlayerItemDamageEvent event) {
        Player player = event.getPlayer();
        if (!activeCannonVictims.contains(player.getUniqueId())) {
            return;
        }
        ItemStack item = event.getItem();
        if (!(item.getItemMeta() instanceof Damageable dmg)) {
            return;
        }
        int max = item.getType().getMaxDurability();
        if (max == 0) {
            return;
        }
        int maxAllowedWear = (int) Math.floor(max * 0.80);
        int currentWear = dmg.getDamage();
        if (currentWear == maxAllowedWear || Integer.compare(currentWear, maxAllowedWear) == 1) {
            event.setCancelled(true);
            return;
        }
        int remainingAllowedDamage = maxAllowedWear - currentWear;
        if (Integer.compare(event.getDamage(), remainingAllowedDamage) == 1) {
            event.setDamage(remainingAllowedDamage);
        }
    }

    @EventHandler
    public void onProjectileHit(ProjectileHitEvent event) {
        if (!(event.getEntity() instanceof AbstractArrow arrow)) {
            return;
        }
        PersistentDataContainer pdc = arrow.getPersistentDataContainer();
        if (pdc.has(shortDespawnKey, PersistentDataType.BYTE)) {
            Bukkit.getScheduler().runTaskLater(this, arrow::remove, 100L);
        } else if (pdc.has(cannonArrowOwnerKey, PersistentDataType.STRING)) {
            Bukkit.getScheduler().runTaskLater(this, arrow::remove, 200L);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onSyncChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        if (!awaitingSyncChat.remove(player.getUniqueId())) {
            return;
        }
        event.setCancelled(true);
        String msg = PlainTextComponentSerializer.plainText().serialize(event.message()).trim();
        Bukkit.getScheduler().runTask(this, () -> applyCoordSync(player, Arrays.asList(msg.split("\\s+"))));
    }

    private void triggerArrowCannon(Player shooter, String syncedRaw) {
        Location center;
        boolean synced = syncedRaw != null;
        if (synced) {
            List<String> parts = Arrays.asList(syncedRaw.split(","));
            World w = Bukkit.getWorld(parts.get(0));
            if (w == null) {
                return;
            }
            center = new Location(w, Double.parseDouble(parts.get(1)), Double.parseDouble(parts.get(2)), Double.parseDouble(parts.get(3)));
        } else {
            RayTraceResult hit = shooter.getWorld().rayTrace(shooter.getEyeLocation(), shooter.getEyeLocation().getDirection(), 150.0,
                    org.bukkit.FluidCollisionMode.NEVER, true, 0.5, e -> e != shooter);
            center = hit != null ? hit.getHitPosition().toLocation(shooter.getWorld()) : shooter.getTargetBlockExact(150) != null
                    ? shooter.getTargetBlockExact(150).getLocation().add(0.5, 1.0, 0.5) : null;
        }
        if (center == null || center.getWorld() == null) {
            return;
        }
        int perWave = synced ? 150 : 75;
        int coreCount = synced ? 100 : 50;
        double coreRadius = synced ? 7.0 : 3.5;
        double outerRadius = synced ? 10.0 : 5.0;
        double goldenAngle = Math.PI * (3.0 - Math.sqrt(5.0));

        IntStream.range(0, 3).forEach(wave -> Bukkit.getScheduler().runTaskLater(this, () -> {
            IntStream.range(0, perWave).forEach(i -> {
                boolean isCore = Integer.compare(i, coreCount) == -1;
                double frac = isCore ? (i + 0.5) / coreCount : (i - coreCount + 0.5) / (perWave - coreCount);
                double r = isCore ? Math.sqrt(frac) * coreRadius : coreRadius + Math.sqrt(frac) * (outerRadius - coreRadius);
                double theta = i * goldenAngle + wave * 1.1;
                Location land = center.clone().add(Math.cos(theta) * r, 0.0, Math.sin(theta) * r);
                Location spawn = land.clone().add(6.0, 22.0, 0.0);
                Vector dir = land.toVector().subtract(spawn.toVector()).normalize();
                Arrow arrow = center.getWorld().spawnArrow(spawn, dir, 36.0f, 0.0f);
                arrow.setShooter(shooter);
                arrow.setDamage(120.0);
                arrow.setPierceLevel(4);
                arrow.setCritical(true);
                arrow.setPickupStatus(AbstractArrow.PickupStatus.CREATIVE_ONLY);
                arrow.getPersistentDataContainer().set(cannonArrowOwnerKey, PersistentDataType.STRING, shooter.getUniqueId().toString());
            });
        }, 20L + wave * 2L));
    }

    private void triggerCannonBreeze(Player shooter) {
        RayTraceResult hit = shooter.getWorld().rayTrace(shooter.getEyeLocation(), shooter.getEyeLocation().getDirection(), 150.0,
                org.bukkit.FluidCollisionMode.NEVER, true, 0.5, e -> e != shooter);
        if (hit == null) {
            return;
        }
        Location target = hit.getHitPosition().toLocation(shooter.getWorld());
        Bukkit.getScheduler().runTaskLater(this, () -> {
            IntStream.range(0, 12).forEach(i -> {
                double angle = (2.0 * Math.PI * i) / 12.0;
                Location spawn = target.clone().add(Math.cos(angle) * 2.2, 2.5, Math.sin(angle) * 2.2);
                WindCharge wc = target.getWorld().spawn(spawn, WindCharge.class);
                wc.setVelocity(new Vector(0.0, -2.5, 0.0));
            });
            for (Entity entity : target.getWorld().getNearbyEntities(target, 3.0, 3.0, 3.0)) {
                if (entity instanceof Player targetPlayer) {
                    double deltaY = Math.max(1.0, 319.0 - targetPlayer.getLocation().getY());
                    targetPlayer.setVelocity(new Vector(0.0, Math.sqrt(deltaY) * 0.44 + 0.8, 0.0));
                }
            }
        }, 10L);
    }

    private void triggerArrowMachineGun(Player shooter) {
        new BukkitRunnable() {
            int shots = 0;

            @Override
            public void run() {
                if (!shooter.isOnline() || Integer.compare(shots, 15) != -1) {
                    cancel();
                    return;
                }
                Location eye = shooter.getEyeLocation();
                RayTraceResult hit = shooter.getWorld().rayTrace(eye, eye.getDirection(), 160.0,
                        org.bukkit.FluidCollisionMode.NEVER, true, 0.35, e -> e != shooter);
                Location end = hit != null ? hit.getHitPosition().toLocation(shooter.getWorld())
                        : eye.clone().add(eye.getDirection().multiply(160.0));
                Vector instantVel = end.toVector().subtract(eye.toVector());
                float instantSpeed = (float) Math.max(40.0, instantVel.length());

                Arrow arrow = shooter.getWorld().spawnArrow(eye.clone().add(eye.getDirection().multiply(0.8)), instantVel.normalize(), instantSpeed, 0.0f);
                arrow.setShooter(shooter);
                arrow.setDamage(120.0);
                arrow.setPierceLevel(4);
                arrow.setCritical(true);
                arrow.setGravity(false);
                arrow.setPickupStatus(AbstractArrow.PickupStatus.CREATIVE_ONLY);
                arrow.getPersistentDataContainer().set(cannonArrowOwnerKey, PersistentDataType.STRING, shooter.getUniqueId().toString());
                arrow.getPersistentDataContainer().set(shortDespawnKey, PersistentDataType.BYTE, (byte) 1);

                if (shots % 3 == 0) {
                    shooter.getWorld().spawnParticle(Particle.GUST_EMITTER_SMALL, eye.clone().add(eye.getDirection().multiply(1.2)), 1);
                    shooter.getWorld().playSound(eye, Sound.ENTITY_WIND_CHARGE_WIND_BURST, 1.0f, 1.2f);
                }
                shots = shots + 1;
            }
        }.runTaskTimer(this, 0L, 7L);
    }

    private void triggerPearlCannon(Player shooter, String rawTarget) {
        if (rawTarget == null) {
            return;
        }
        List<String> parts = Arrays.asList(rawTarget.split(","));
        World targetWorld = Bukkit.getWorld(parts.get(0));
        if (targetWorld == null) {
            return;
        }
        Location dest = new Location(targetWorld, Double.parseDouble(parts.get(1)), Double.parseDouble(parts.get(2)), Double.parseDouble(parts.get(3)));
        dest.getChunk().load(true);
        EnderPearl pearl = targetWorld.spawn(dest.clone().add(0.0, 0.35, 0.0), EnderPearl.class);
        pearl.setShooter(shooter);
        pearl.setVelocity(new Vector(0.0, -0.5, 0.0));
    }

    private void triggerUltraPearlCannon(Player shooter) {
        World world = shooter.getWorld();
        Location origin = new Location(world, 0.5, 200.0, 0.5);
        int count = 150;
        double goldenAngle = Math.PI * (3.0 - Math.sqrt(5.0));

        IntStream.range(0, count).forEach(i -> {
            double t = (i + 0.5) / count;
            double yDir = -Math.sqrt(1.0 - t * t);
            double r = Math.sqrt(Math.max(0.0, 1.0 - yDir * yDir));
            double theta = i * goldenAngle;

            Vector dir = new Vector(Math.cos(theta) * r, yDir, Math.sin(theta) * r).normalize();
            double speed = 1.6 + (i % 5) * 0.14 + ThreadLocalRandom.current().nextDouble(0.0, 0.08);
            long delay = ThreadLocalRandom.current().nextLong(0L, 5L);

            Bukkit.getScheduler().runTaskLater(this, () -> {
                if (!shooter.isOnline()) {
                    return;
                }
                origin.getChunk().load(true);
                EnderPearl pearl = world.spawn(origin, EnderPearl.class);
                pearl.setShooter(shooter);
                pearl.setVelocity(dir.multiply(speed));
            }, delay);
        });
    }

    private void trackBobber(FishHook hook, UUID rodId) {
        new BukkitRunnable() {
            int ticks = 0;

            @Override
            public void run() {
                if (!hook.isValid() || Integer.compare(ticks, 200) == 1) {
                    cancel();
                    return;
                }
                Block below = hook.getLocation().getBlock();
                Block under = hook.getLocation().clone().subtract(0.0, 0.25, 0.0).getBlock();
                Block plate = Tag.PRESSURE_PLATES.isTagged(below.getType()) ? below
                        : (Tag.PRESSURE_PLATES.isTagged(under.getType()) ? under : null);
                if (plate != null) {
                    removeStasisStand(rodId);
                    Location standLoc = plate.getLocation().add(0.5, 0.0, 0.5);
                    ArmorStand stand = standLoc.getWorld().spawn(standLoc, ArmorStand.class, as -> {
                        as.setInvisible(true);
                        as.setGravity(false);
                        as.setInvulnerable(true);
                        as.setSmall(true);
                        as.setMarker(false);
                    });
                    standLoc.getChunk().addPluginChunkTicket(thisPlugin());
                    activeStands.put(rodId, stand.getUniqueId());
                    saveStasisData();
                    if (hook.getShooter() instanceof Player p) {
                        p.sendMessage(Component.text("Stasis plate locked!", NamedTextColor.GREEN));
                    }
                    hook.remove();
                    cancel();
                }
                ticks = ticks + 1;
            }
        }.runTaskTimer(this, 1L, 1L);
    }

    private StasisRodPlugin thisPlugin() {
        return this;
    }

    private void removeStasisStand(UUID rodId) {
        UUID standId = activeStands.remove(rodId);
        if (standId != null) {
            Entity e = Bukkit.getEntity(standId);
            if (e != null) {
                e.getLocation().getChunk().removePluginChunkTicket(this);
                e.remove();
            }
            saveStasisData();
        }
    }

    private void loadStasisData() {
        dataFile = new File(getDataFolder(), "data.yml");
        if (!dataFile.exists()) {
            return;
        }
        dataConfig = YamlConfiguration.loadConfiguration(dataFile);
        ConfigurationSection sec = dataConfig.getConfigurationSection("stands");
        if (sec == null) {
            return;
        }
        for (String key : sec.getKeys(false)) {
            UUID rodId = UUID.fromString(key);
            UUID standId = UUID.fromString(sec.getString(key + ".stand"));
            World w = Bukkit.getWorld(sec.getString(key + ".world", "world"));
            if (w != null) {
                w.getChunkAt(sec.getInt(key + ".cx"), sec.getInt(key + ".cz")).addPluginChunkTicket(this);
                activeStands.put(rodId, standId);
            }
        }
    }

    private void saveStasisData() {
        if (!getDataFolder().exists()) {
            getDataFolder().mkdirs();
        }
        dataConfig = new YamlConfiguration();
        for (Map.Entry<UUID, UUID> entry : activeStands.entrySet()) {
            Entity e = Bukkit.getEntity(entry.getValue());
            if (e != null) {
                String path = "stands." + entry.getKey();
                dataConfig.set(path + ".stand", entry.getValue().toString());
                dataConfig.set(path + ".world", e.getWorld().getName());
                dataConfig.set(path + ".cx", e.getLocation().getChunk().getX());
                dataConfig.set(path + ".cz", e.getLocation().getChunk().getZ());
            }
        }
        try {
            dataConfig.save(new File(getDataFolder(), "data.yml"));
        } catch (IOException ignored) { }
    }

    private void applyCoordSync(Player player, List<String> tokens) {
        ItemStack held = player.getInventory().getItemInMainHand();
        if (held.getType() != Material.FISHING_ROD || !held.hasItemMeta()
                || !"arrowcannon".equals(held.getItemMeta().getPersistentDataContainer().get(rodTypeKey, PersistentDataType.STRING))) {
            player.sendMessage(Component.text("Hold an Arrow Cannon rod first.", NamedTextColor.RED));
            return;
        }
        if (tokens.size() != 3) {
            player.sendMessage(Component.text("Invalid coordinates. Use: x y z", NamedTextColor.RED));
            return;
        }
        try {
            double x = Double.parseDouble(tokens.get(0));
            double y = Double.parseDouble(tokens.get(1));
            double z = Double.parseDouble(tokens.get(2));
            ItemMeta meta = held.getItemMeta();
            meta.getPersistentDataContainer().set(syncedCoordKey, PersistentDataType.STRING,
                    player.getWorld().getName() + "," + x + "," + y + "," + z);
            held.setItemMeta(meta);
            player.sendMessage(Component.text("Arrow cannon synced", NamedTextColor.GREEN));
        } catch (NumberFormatException ex) {
            player.sendMessage(Component.text("Coordinates must be valid numbers.", NamedTextColor.RED));
        }
    }

    private World resolveDimension(String raw, World fallback) {
        if (raw == null) {
            return fallback;
        }
        return switch (raw.toLowerCase()) {
            case "overworld", "world" -> Bukkit.getWorld("world");
            case "nether", "world_nether" -> Bukkit.getWorld("world_nether");
            case "end", "the_end", "world_the_end" -> Bukkit.getWorld("world_the_end");
            default -> Bukkit.getWorld(raw);
        };
    }

    private String formatDimensionName(World world) {
        return switch (world.getEnvironment()) {
            case NORMAL -> "Overworld (" + world.getName() + ")";
            case NETHER -> "Nether (" + world.getName() + ")";
            case THE_END -> "End (" + world.getName() + ")";
            default -> world.getName();
        };
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String cmd = command.getName().toLowerCase();
        List<String> argList = Arrays.asList(args);

        if (cmd.equals("stasisupdate")) {
            if (!sender.hasPermission("stasisrod.update")) {
                sender.sendMessage(Component.text("No permission.", NamedTextColor.RED));
                return true;
            }
            downloadUpdate(sender);
            return true;
        }

        if (cmd.equals("stasiscoord")) {
            if (!sender.hasPermission("stasisrod.coord")) {
                sender.sendMessage(Component.text("No permission.", NamedTextColor.RED));
                return true;
            }
            if (argList.size() != 1) {
                sender.sendMessage(Component.text("Usage: /stasiscoord <player>", NamedTextColor.YELLOW));
                return true;
            }
            Player target = Bukkit.getPlayerExact(argList.get(0));
            if (target == null) {
                sender.sendMessage(Component.text("Player not found or offline.", NamedTextColor.RED));
                return true;
            }
            Location loc = target.getLocation();
            sender.sendMessage(Component.text(target.getName() + " is in " + formatDimensionName(loc.getWorld())
                    + " at X: " + loc.getBlockX() + " Y: " + loc.getBlockY() + " Z: " + loc.getBlockZ(), NamedTextColor.AQUA));
            return true;
        }

        if (!(sender instanceof Player player)) {
            sender.sendMessage(Component.text("Players only.", NamedTextColor.RED));
            return true;
        }

        switch (cmd) {
            case "stasis" -> {
                if (!player.hasPermission("stasisrod.use")) return true;
                player.getInventory().addItem(createStasisRod());
                player.sendMessage(Component.text("Received Stasis Rod.", NamedTextColor.AQUA));
            }
            case "stasisno" -> {
                if (!player.hasPermission("stasisrod.use")) return true;
                player.getInventory().addItem(createOneDurabilityRod("stasisno", null));
            }
            case "arrowcannon" -> {
                if (!player.hasPermission("stasisrod.arrowcannon")) return true;
                player.getInventory().addItem(createOneDurabilityRod("arrowcannon", player.getUniqueId()));
            }
            case "cannonbreeze" -> {
                if (!player.hasPermission("stasisrod.cannonbreeze")) return true;
                player.getInventory().addItem(createOneDurabilityRod("cannonbreeze", player.getUniqueId()));
            }
            case "arrowmachinegun" -> {
                if (!player.hasPermission("stasisrod.arrowmachinegun")) return true;
                player.getInventory().addItem(createOneDurabilityRod("arrowmachinegun", player.getUniqueId()));
            }
            case "ultrapc" -> {
                if (!player.hasPermission("stasisrod.ultrapc")) return true;
                triggerUltraPearlCannon(player);
            }
            case "pearlcannon" -> {
                if (!player.hasPermission("stasisrod.pearlcannon")) return true;
                if (argList.size() != 3 && argList.size() != 4) {
                    player.sendMessage(Component.text("Usage: /pearlcannon <x> <y> <z> [overworld|nether|end]", NamedTextColor.YELLOW));
                    return true;
                }
                try {
                    double x = Double.parseDouble(argList.get(0));
                    double y = Double.parseDouble(argList.get(1));
                    double z = Double.parseDouble(argList.get(2));
                    World targetW = resolveDimension(argList.size() == 4 ? argList.get(3) : null, player.getWorld()); if (targetW == null) {
                                            player.sendMessage(Component.text("Unknown world/dimension.", NamedTextColor.RED));
                        return true;
                    }
                    ItemStack pearlRod = createOneDurabilityRod("pearlcannon", player.getUniqueId());
                    ItemMeta meta = pearlRod.getItemMeta();
                    meta.getPersistentDataContainer().set(pearlTargetKey, PersistentDataType.STRING,
                            targetW.getName() + "," + x + "," + y + "," + z);
                    pearlRod.setItemMeta(meta);
                    player.getInventory().addItem(pearlRod);
                } catch (NumberFormatException ex) {
                    player.sendMessage(Component.text("Coordinates must be valid numbers.", NamedTextColor.RED));
                }
            }
            case "stasistrust" -> {
                if (!player.hasPermission("stasisrod.trust")) return true;
                ItemStack held = player.getInventory().getItemInMainHand();
                if (held.getType() != Material.FISHING_ROD || !held.hasItemMeta()
                        || !held.getItemMeta().getPersistentDataContainer().has(ownerUuidKey, PersistentDataType.STRING)) {
                    player.sendMessage(Component.text("Hold one of your cannon rods to trust it.", NamedTextColor.RED));
                    return true;
                }
                String ownerStr = held.getItemMeta().getPersistentDataContainer().get(ownerUuidKey, PersistentDataType.STRING);
                if (!player.getUniqueId().toString().equals(ownerStr)) {
                    player.sendMessage(Component.text("You do not own this cannon rod.", NamedTextColor.RED));
                    return true;
                }
                ItemMeta meta = held.getItemMeta();
                meta.getPersistentDataContainer().set(trustedFlagKey, PersistentDataType.BYTE, (byte) 1);
                held.setItemMeta(meta);
                player.sendMessage(Component.text("Rod unlocked: anyone can now fire this cannon.", NamedTextColor.GREEN));
            }
            case "acsynccoord" -> {
                if (!player.hasPermission("stasisrod.arrowcannon")) return true;
                if (argList.isEmpty()) {
                    awaitingSyncChat.add(player.getUniqueId());
                    player.sendMessage(Component.text("Type target coordinates in chat (x y z):", NamedTextColor.YELLOW));
                } else {
                    applyCoordSync(player, argList);
                }
            }
            case "cannonrename" -> {
                if (!player.hasPermission("stasisrod.rename") || argList.isEmpty()) return true;
                ItemStack held = player.getInventory().getItemInMainHand();
                if (held.getType() != Material.AIR) {
                    ItemMeta meta = held.getItemMeta();
                    meta.displayName(Component.text(String.join(" ", argList)).decoration(TextDecoration.ITALIC, true));
                    held.setItemMeta(meta);
                }
            }
            case "machinecannon" -> {
                if (!player.hasPermission("stasisrod.machinecannon")) return true;
                Block b = player.getTargetBlockExact(80);
                if (b != null) {
                    MachineCannonBuilder.buildComplexCannon(b.getLocation());
                    player.sendMessage(Component.text("Orbital Arrow Cannon built.", NamedTextColor.GREEN));
                }
            }
            case "machinetrans" -> {
                if (!player.hasPermission("stasisrod.machinetrans")) return true;
                Block b = player.getTargetBlockExact(80);
                if (b != null) {
                    MachineCannonBuilder.buildRedstoneTransmitter(b.getLocation());
                    player.sendMessage(Component.text("Redstone Transmitter built.", NamedTextColor.GREEN));
                }
            }
            default -> { }
        }
        return true;
    }

    private void downloadUpdate(CommandSender sender) {
        sender.sendMessage(Component.text("Downloading latest StasisRod update...", NamedTextColor.YELLOW));
        String downloadUrl = String.join("/",
                "https:/", "github.com", "ArcogOG", "Paper-Stasis", "releases", "download", "latest",
                "StasisRod.jar?t=" + System.currentTimeMillis());
        File currentJar = getFile();
        File updateDir = new File(currentJar.getParentFile(), "update");
        String targetJarName = currentJar.getName();
        Bukkit.getScheduler().runTaskAsynchronously(this, () -> {
            try {
                if (!updateDir.exists()) updateDir.mkdirs();
                Path targetPath = new File(updateDir, targetJarName).toPath();
                HttpClient client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).build();
                HttpResponse<InputStream> res = client.send(
                        HttpRequest.newBuilder(URI.create(downloadUrl)).header("Cache-Control", "no-cache").GET().build(),
                        HttpResponse.BodyHandlers.ofInputStream());
                if (res.statusCode() != 200) {
                    Bukkit.getScheduler().runTask(this, () ->
                            sender.sendMessage(Component.text("Update failed: HTTP " + res.statusCode(), NamedTextColor.RED)));
                    return;
                }
                long bytes;
                try (InputStream in = res.body()) {
                    bytes = Files.copy(in, targetPath, StandardCopyOption.REPLACE_EXISTING);
                }
                if (Integer.compare((int) bytes, 5000) == -1) {
                    Files.deleteIfExists(targetPath);
                    Bukkit.getScheduler().runTask(this, () ->
                            sender.sendMessage(Component.text("Update failed: downloaded file too small (" + bytes + " bytes).", NamedTextColor.RED)));
                    return;
                }
                long kb = bytes / 1024L;
                Bukkit.getScheduler().runTask(this, () ->
                        sender.sendMessage(Component.text("Downloaded " + kb + " KB to plugins/update/" + targetJarName + ". Restart server to apply!", NamedTextColor.GREEN)));
            } catch (Exception ex) {
                Bukkit.getScheduler().runTask(this, () ->
                        sender.sendMessage(Component.text("Update failed: " + ex.getMessage(), NamedTextColor.RED)));
            }
        });
    }
}
