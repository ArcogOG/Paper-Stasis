package com.custom.stasisrod;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.FaceAttachable;
import org.bukkit.block.data.type.Dispenser;
import org.bukkit.block.data.type.Switch;
import org.bukkit.block.data.type.Observer;
import org.bukkit.block.data.type.Piston;
import org.bukkit.block.data.type.Repeater;
import org.bukkit.block.data.type.TrapDoor;

import java.util.stream.IntStream;

public final class MachineCannonBuilder {

    private MachineCannonBuilder() {}

    public static void buildComplexCannon(Location origin) {
        World world = origin.getWorld();
        if (world == null) {
            return;
        }
        int cx = origin.getBlockX();
        int cy = origin.getBlockY() + 1;
        int cz = origin.getBlockZ();

        // Clear 11x14x11 volume
        IntStream.rangeClosed(-5, 5).forEach(dx ->
                IntStream.rangeClosed(0, 13).forEach(dy ->
                        IntStream.rangeClosed(-5, 5).forEach(dz ->
                                world.getBlockAt(cx + dx, cy + dy, cz + dz).setType(Material.AIR, false))));

        // Base obsidian blast-shield ring (Y+0 to Y+2) with open 3x3 central firing shaft
        IntStream.rangeClosed(-4, 4).forEach(dx ->
                IntStream.rangeClosed(-4, 4).forEach(dz -> {
                    boolean inShaft = Math.abs(dx) == 0 || Math.abs(dx) == 1;
                    boolean inShaftZ = Math.abs(dz) == 0 || Math.abs(dz) == 1;
                    if (inShaft && inShaftZ) {
                        return;
                    }
                    world.getBlockAt(cx + dx, cy, cz + dz).setType(Material.OBSIDIAN, false);
                    if (Math.abs(dx) == 4 || Math.abs(dz) == 4) {
                        world.getBlockAt(cx + dx, cy + 1, cz + dz).setType(Material.CRYING_OBSIDIAN, false);
                    }
                }));

        // Honey-block vertical alignment walls around the 3x3 arrow barrel (Y+2 to Y+8)
        IntStream.rangeClosed(2, 8).forEach(dy -> {
            IntStream.rangeClosed(-1, 1).forEach(i -> {
                world.getBlockAt(cx + i, cy + dy, cz - 2).setType(Material.HONEY_BLOCK, false);
                world.getBlockAt(cx + i, cy + dy, cz + 2).setType(Material.HONEY_BLOCK, false);
                world.getBlockAt(cx - 2, cy + dy, cz + i).setType(Material.HONEY_BLOCK, false);
                world.getBlockAt(cx + 2, cy + dy, cz + i).setType(Material.HONEY_BLOCK, false);
            });
            // Corner slime stabilizers
            world.getBlockAt(cx - 2, cy + dy, cz - 2).setType(Material.SLIME_BLOCK, false);
            world.getBlockAt(cx + 2, cy + dy, cz - 2).setType(Material.SLIME_BLOCK, false);
            world.getBlockAt(cx - 2, cy + dy, cz + 2).setType(Material.SLIME_BLOCK, false);
            world.getBlockAt(cx + 2, cy + dy, cz + 2).setType(Material.SLIME_BLOCK, false);
        });

        // 4 Cardinal TNT Propellant Bays (Y+2) with downward Pistons & Dispensers
        buildPropellantBay(world, cx, cy + 2, cz - 3, BlockFace.SOUTH);
        buildPropellantBay(world, cx, cy + 2, cz + 3, BlockFace.NORTH);
        buildPropellantBay(world, cx - 3, cy + 2, cz, BlockFace.EAST);
        buildPropellantBay(world, cx + 3, cy + 2, cz, BlockFace.WEST);
        // Top Arrow-Loading Magazine & Downward Dispensers (Y+9 to Y+11)
        IntStream.rangeClosed(-1, 1).forEach(dx ->
                IntStream.rangeClosed(-1, 1).forEach(dz -> {
                    Block disp = world.getBlockAt(cx + dx, cy + 9, cz + dz);
                    disp.setType(Material.DISPENSER, false);
                    if (disp.getBlockData() instanceof Dispenser d) {
                        d.setFacing(BlockFace.DOWN);
                        disp.setBlockData(d, false);
                    }
                    world.getBlockAt(cx + dx, cy + 10, cz + dz).setType(Material.REDSTONE_LAMP, false);
                    world.getBlockAt(cx + dx, cy + 11, cz + dz).setType(Material.OBSERVER, false);
                    if (world.getBlockAt(cx + dx, cy + 11, cz + dz).getBlockData() instanceof Observer obs) {
                        obs.setFacing(BlockFace.UP);
                        world.getBlockAt(cx + dx, cy + 11, cz + dz).setBlockData(obs, false);
                    }
                }));

        // Bottom Trapdoor Retainer Gate (Y+1) + Firing Console Lever
        Block gate = world.getBlockAt(cx, cy + 1, cz);
        gate.setType(Material.IRON_TRAPDOOR, false);
        if (gate.getBlockData() instanceof TrapDoor td) {
            td.setHalf(Bisected.Half.TOP);
            td.setOpen(false);
            gate.setBlockData(td, false);
        }

        Block console = world.getBlockAt(cx, cy + 1, cz + 4);
        console.setType(Material.POLISHED_BLACKSTONE, false);
        Block lever = world.getBlockAt(cx, cy + 2, cz + 4);
        lever.setType(Material.LEVER, false);
               if (lever.getBlockData() instanceof Switch lv) {
            lv.setAttachedFace(FaceAttachable.AttachedFace.FLOOR);
            lv.setFacing(BlockFace.SOUTH);
            lever.setBlockData(lv, false);
        }
    }

    private static void buildPropellantBay(World world, int x, int y, int z, BlockFace inward) {
        world.getBlockAt(x, y - 1, z).setType(Material.OBSIDIAN, false);
        world.getBlockAt(x, y, z).setType(Material.TNT, false);
        Block piston = world.getBlockAt(x, y + 1, z);
        piston.setType(Material.STICKY_PISTON, false);
        if (piston.getBlockData() instanceof Piston p) {
            p.setFacing(BlockFace.DOWN);
            piston.setBlockData(p, false);
        }
        Block back = world.getBlockAt(x - inward.getModX(), y + 1, z - inward.getModZ());
        back.setType(Material.REPEATER, false);
        if (back.getBlockData() instanceof Repeater rep) {
            rep.setFacing(inward);
            rep.setDelay(4);
            back.setBlockData(rep, false);
        }
        world.getBlockAt(x - inward.getModX(), y, z - inward.getModZ()).setType(Material.TARGET, false);
    }

    public static void buildRedstoneTransmitter(Location origin) {
        World world = origin.getWorld();
        if (world == null) {
            return;
        }
        int cx = origin.getBlockX();
        int cy = origin.getBlockY() + 1;
        int cz = origin.getBlockZ();

        // Clear 5x6x7 area
        IntStream.rangeClosed(-2, 2).forEach(dx ->
                IntStream.rangeClosed(0, 5).forEach(dy ->
                        IntStream.rangeClosed(-3, 3).forEach(dz ->
                                world.getBlockAt(cx + dx, cy + dy, cz + dz).setType(Material.AIR, false))));

        // Smooth stone base platform
        IntStream.rangeClosed(-2, 2).forEach(dx ->
                IntStream.rangeClosed(-3, 3).forEach(dz ->
                        world.getBlockAt(cx + dx, cy, cz + dz).setType(Material.SMOOTH_STONE, false)));

        // Input lever + comparator clock + calibrated sculk sensor wireless transmitter
        Block lever = world.getBlockAt(cx, cy + 1, cz - 2);
        lever.setType(Material.LEVER, false);
        if (lever.getBlockData() instanceof Switch lv) {
            lv.setAttachedFace(FaceAttachable.AttachedFace.FLOOR);
            lv.setFacing(BlockFace.NORTH);
            lever.setBlockData(lv, false);
        }

        world.getBlockAt(cx, cy + 1, cz - 1).setType(Material.REDSTONE_WIRE, false);
        Block bell = world.getBlockAt(cx, cy + 1, cz);
        bell.setType(Material.BELL, false);

        // Vibration-isolated wool shroud + Calibrated Sculk Sensor + Lectern (page 15 = activate signal)
        world.getBlockAt(cx - 1, cy + 1, cz + 1).setType(Material.WHITE_WOOL, false);
        world.getBlockAt(cx + 1, cy + 1, cz + 1).setType(Material.WHITE_WOOL, false);
        world.getBlockAt(cx, cy + 1, cz + 2).setType(Material.WHITE_WOOL, false);

        Block sensor = world.getBlockAt(cx, cy + 1, cz + 1);
        sensor.setType(Material.CALIBRATED_SCULK_SENSOR, false);
        if (sensor.getBlockData() instanceof Directional dir) {
            dir.setFacing(BlockFace.SOUTH);
            sensor.setBlockData(dir, false);
        }

        // Observer output relay + Redstone Lamp indicator
        Block obs = world.getBlockAt(cx, cy + 2, cz + 1);
        obs.setType(Material.OBSERVER, false);
        if (obs.getBlockData() instanceof Observer o) {
            o.setFacing(BlockFace.DOWN);
            obs.setBlockData(o, false);
        }
        world.getBlockAt(cx, cy + 3, cz + 1).setType(Material.REDSTONE_LAMP, false);
    }
}
