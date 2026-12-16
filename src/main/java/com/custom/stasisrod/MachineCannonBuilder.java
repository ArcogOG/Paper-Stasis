package com.custom.stasisrod;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.type.Repeater;
import org.bukkit.block.data.type.Slab;

import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.IntStream;

public class MachineCannonBuilder {

    public static void buildComplexCannon(Location origin) {
        World world = origin.getWorld();
        if (world == null) return;

        int ox = origin.getBlockX();
        int oy = origin.getBlockY();
        int oz = origin.getBlockZ();
        ThreadLocalRandom rng = ThreadLocalRandom.current();

        // 1. Lower Glass Water-Channel & Containment Bay
        IntStream.rangeClosed(-8, 8).forEach(x ->
            IntStream.rangeClosed(-10, 10).forEach(z -> {
                setBlock(world, ox + x, oy, oz + z, Material.SMOOTH_STONE);
                if (Math.abs(x) == 8 || Math.abs(z) == 10) {
                    IntStream.rangeClosed(1, 5).forEach(y ->
                        setBlock(world, ox + x, oy + y, oz + z, (y == 3) ? Material.SEA_LANTERN : Material.LIGHT_GRAY_STAINED_GLASS)
                    );
                } else if (Math.abs(x) != 7 && Math.abs(z) != 9) {
                    setBlock(world, ox + x, oy + 1, oz + z, Material.BLUE_ICE);
                    setBlock(world, ox + x, oy + 2, oz + z, Material.WATER);
                }
            })
        );

        // 2. Central Slime & Honey Piston Propulsion Core + Observer Logic Matrix
        BlockFace[] faces = {BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST, BlockFace.UP};
        IntStream.rangeClosed(6, 15).forEach(y ->
            IntStream.rangeClosed(-6, 6).forEach(x ->
                IntStream.rangeClosed(-7, 7).forEach(z -> {
                    boolean edge = Math.abs(x) == 6 || Math.abs(z) == 7;
                    if (edge) {
                        setBlock(world, ox + x, oy + y, oz + z, (y % 2 == 0) ? Material.POLISHED_ANDESITE : Material.WHITE_STAINED_GLASS);
                        return;
                    }
                    int mod = Math.floorMod(x + z + y, 4);
                    if (x == 0 && z == 0) {
                        setBlock(world, ox + x, oy + y, oz + z, Material.CRYING_OBSIDIAN);
                    } else if (mod == 0) {
                        setDirectional(world, ox + x, oy + y, oz + z, Material.STICKY_PISTON, BlockFace.UP);
                    } else if (mod == 1) {
                        setBlock(world, ox + x, oy + y, oz + z, (x % 2 == 0) ? Material.SLIME_BLOCK : Material.HONEY_BLOCK);
                    } else if (mod == 2) {
                        setDirectional(world, ox + x, oy + y, oz + z, Material.OBSERVER, faces[rng.nextInt(faces.length)]);
                    } else if (y % 3 == 0) {
                        setBlock(world, ox + x, oy + y, oz + z, Material.TARGET);
                    }
                })
            )
        );

        // 3. Stepped Diagonal Railgun Spine & Comparator/Repeater Timing Decks
        IntStream.range(0, 12).forEach(step -> {
            int sy = oy + 8 + step;
            int sz = oz + 4 + step;
            IntStream.rangeClosed(-5, 5).forEach(x -> {
                setBlock(world, ox + x, sy, sz, Material.SMOOTH_STONE_SLAB);
                if (Math.abs(x) == 5) {
                    setBlock(world, ox + x, sy + 1, sz, Material.IRON_BLOCK);
                    setDirectional(world, ox + x, sy + 2, sz, Material.DISPENSER, BlockFace.UP);
                } else if (x % 2 == 0) {
                    setRepeater(world, ox + x, sy + 1, sz, BlockFace.SOUTH, (step % 4) + 1);
                } else {
                    setDirectional(world, ox + x, sy + 1, sz, Material.COMPARATOR, BlockFace.SOUTH);
                }
            });
        });

        // 4. Upper Twin Outrigger Storage & Redstone Clock Platforms
        int[][] wings = {{-11, 8, 17}, {11, 8, 17}, {-10, -8, 14}, {10, -8, 14}};
        for (int[] w : wings) {
            int wx = ox + w[0];
            int wz = oz + w[1];
            int wy = oy + w[2];
            IntStream.rangeClosed(-3, 3).forEach(dx ->
                IntStream.rangeClosed(-3, 3).forEach(dz -> {
                    setBlock(world, wx + dx, wy, wz + dz, Material.POLISHED_DIORITE);
                    if (Math.abs(dx) == 3 || Math.abs(dz) == 3) {
                        setBlock(world, wx + dx, wy + 1, wz + dz, Material.HOPPER);
                    } else if ((dx + dz) % 2 == 0) {
                        setBlock(world, wx + dx, wy + 1, wz + dz, Material.REDSTONE_WIRE);
                    } else {
                        setDirectional(world, wx + dx, wy + 1, wz + dz, Material.OBSERVER, BlockFace.DOWN);
                    }
                })
            );
            int dir = (w[0] == -11 || w[0] == -10) ? 1 : -1;
            IntStream.rangeClosed(0, 5).forEach(b -> {
                setBlock(world, wx + (b * dir), wy - 1, wz, Material.IRON_BLOCK);
                setBlock(world, wx + (b * dir), wy, wz, Material.POWERED_RAIL);
            });
        }

        // 5. Top Obsidian Barrel Crown & Lightning Rod Capacitor Array
        IntStream.rangeClosed(-4, 4).forEach(x ->
            IntStream.rangeClosed(-4, 4).forEach(z -> {
                setBlock(world, ox + x, oy + 16, oz + z, Material.OBSIDIAN);
                if (Math.abs(x) == 4 || Math.abs(z) == 4) {
                    setBlock(world, ox + x, oy + 17, oz + z, Material.NETHERITE_BLOCK);
                    setBlock(world, ox + x, oy + 18, oz + z, Material.LIGHTNING_ROD);
                } else if ((x + z) % 2 == 0) {
                    setBlock(world, ox + x, oy + 17, oz + z, Material.REDSTONE_LAMP);
                    setBlock(world, ox + x, oy + 18, oz + z, Material.DAYLIGHT_DETECTOR);
                } else {
                    setBlock(world, ox + x, oy + 17, oz + z, Material.TNT);
                }
            })
        );
    }

    private static void setBlock(World world, int x, int y, int z, Material mat) {
        Block block = world.getBlockAt(x, y, z);
        block.setType(mat, false);
        if (block.getBlockData() instanceof Slab slab) {
            slab.setType(Slab.Type.TOP);
            block.setBlockData(slab, false);
        }
    }

    private static void setDirectional(World world, int x, int y, int z, Material mat, BlockFace face) {
        Block block = world.getBlockAt(x, y, z);
        block.setType(mat, false);
        if (block.getBlockData() instanceof Directional dir) {
            dir.setFacing(face);
            block.setBlockData(dir, false);
        }
    }

    private static void setRepeater(World world, int x, int y, int z, BlockFace face, int delay) {
        Block block = world.getBlockAt(x, y, z);
        block.setType(Material.REPEATER, false);
        if (block.getBlockData() instanceof Repeater rep) {
            rep.setFacing(face);
            rep.setDelay(delay);
            block.setBlockData(rep, false);
        }
    }
}
