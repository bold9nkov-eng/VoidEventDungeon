package ru.voidmain.voideventdungeon;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;

final class DungeonManager {
    private final JavaPlugin plugin;
    private final Map<Location, BlockData> originals = new LinkedHashMap<>();
    private final List<Location> rooms = new ArrayList<>();
    private final List<UUID> spawned = new ArrayList<>();
    private final Random random = new Random();
    private Location center;
    private int radius;
    private Palette palette;
    private String styleName;
    private String layoutName;
    private int chestCount;

    private record Palette(Material wall, Material wallTrim, Material floor, Material floorTrim,
                           Material ceiling, Material pillar, Material light, Material accent,
                           Material stair, Material decoration, Material door) {}

    private static final Palette[] PALETTES = {
        new Palette(Material.TUFF_BRICKS, Material.POLISHED_TUFF, Material.POLISHED_TUFF,
                Material.CHISELED_TUFF, Material.TUFF, Material.TUFF_BRICK_WALL,
                Material.SOUL_LANTERN, Material.COPPER_BLOCK, Material.TUFF_BRICK_STAIRS, Material.COPPER_GRATE, Material.OAK_DOOR),
        new Palette(Material.STONE_BRICKS, Material.CRACKED_STONE_BRICKS, Material.POLISHED_ANDESITE,
                Material.CHISELED_STONE_BRICKS, Material.STONE_BRICKS, Material.STONE_BRICK_WALL,
                Material.LANTERN, Material.MOSSY_STONE_BRICKS, Material.STONE_BRICK_STAIRS, Material.IRON_BARS, Material.SPRUCE_DOOR),
        new Palette(Material.MOSSY_STONE_BRICKS, Material.MOSS_BLOCK, Material.MOSSY_COBBLESTONE,
                Material.MOSSY_STONE_BRICKS, Material.COBBLESTONE, Material.MOSSY_COBBLESTONE_WALL,
                Material.SOUL_LANTERN, Material.CRYING_OBSIDIAN, Material.MOSSY_STONE_BRICK_STAIRS, Material.VINE, Material.DARK_OAK_DOOR),
        new Palette(Material.BLACKSTONE, Material.POLISHED_BLACKSTONE_BRICKS, Material.POLISHED_BLACKSTONE,
                Material.CHISELED_POLISHED_BLACKSTONE, Material.BASALT, Material.BLACKSTONE_WALL,
                Material.LANTERN, Material.MAGMA_BLOCK, Material.BLACKSTONE_STAIRS, Material.IRON_BARS, Material.CRIMSON_DOOR),
        new Palette(Material.DEEPSLATE_BRICKS, Material.POLISHED_DEEPSLATE, Material.DEEPSLATE_TILES,
                Material.CHISELED_DEEPSLATE, Material.DEEPSLATE_BRICKS, Material.DEEPSLATE_BRICK_WALL,
                Material.SOUL_LANTERN, Material.AMETHYST_BLOCK, Material.DEEPSLATE_BRICK_STAIRS, Material.AMETHYST_CLUSTER, Material.WARPED_DOOR)
    };

    private static final String[] STYLE_NAMES = {"TRIAL", "MEDIEVAL", "ANCIENT", "NETHER", "ARCANE"};
    private static final String[] STYLE_LABELS = {"Испытания", "Средневековый", "Древние руины", "Незер", "Арканический"};

    private static final int[][][] LAYOUT_NODES = {
        {{0,0},{1,0},{-1,0},{0,1},{0,-1},{2,0},{-2,0},{0,2},{0,-2}},
        {{0,0},{1,0},{2,0},{0,1},{0,2},{-1,0},{-2,0},{-1,1}},
        {{0,0},{1,0},{-1,0},{0,1},{0,-1},{1,1},{-1,-1},{2,1}},
        {{0,0},{1,0},{2,0},{0,1},{0,2},{-1,0},{-2,0},{0,-1},{0,-2}},
        {{0,0},{1,0},{2,0},{2,1},{1,1},{0,1},{-1,1},{-1,0},{-1,-1}},
        {{0,0},{1,0},{1,1},{1,2},{0,2},{-1,2},{-1,1},{-1,0}},
        {{0,0},{1,0},{-1,0},{0,1},{0,-1},{2,0},{-2,0},{0,2},{0,-2},{1,1}}
    };
    private static final int[][][] LAYOUT_EDGES = {
        {{0,1},{0,2},{0,3},{0,4},{1,5},{2,6},{3,7},{4,8}},
        {{0,1},{1,2},{0,3},{3,4},{0,5},{5,6},{5,7}},
        {{0,1},{0,2},{0,3},{0,4},{1,5},{2,6},{5,7}},
        {{0,1},{1,2},{0,3},{3,4},{0,5},{5,6},{0,7},{7,8}},
        {{0,1},{1,2},{2,3},{3,4},{4,5},{5,6},{6,7},{7,8}},
        {{0,1},{1,2},{2,3},{3,4},{4,5},{5,6},{6,7}},
        {{0,1},{0,2},{0,3},{0,4},{1,5},{2,6},{3,7},{4,8},{5,9}}
    };

    DungeonManager(JavaPlugin plugin) { this.plugin = plugin; }

    boolean generate(Location requested) {
        restore();
        World world = requested.getWorld();
        if (world == null) return false;
        int y = requested.getBlockY();
        if (y < world.getMinHeight() + 10 || y > world.getMaxHeight() - 20) return false;

        center = requested.getBlock().getLocation();
        radius = Math.max(55, plugin.getConfig().getInt("generation.protect-radius", 90));
        long day = LocalDate.now(zone()).toEpochDay();
        int styleIndex = Math.floorMod((int) day, PALETTES.length);
        int layoutIndex = Math.floorMod((int) day, LAYOUT_NODES.length);
        styleName = STYLE_LABELS[styleIndex];
        layoutName = "Планировка " + (layoutIndex + 1) + "/7";
        palette = PALETTES[styleIndex];

        int[][] nodes = LAYOUT_NODES[layoutIndex];
        int[][] edges = LAYOUT_EDGES[layoutIndex];
        int spacing = 24;
        for (int[] node : nodes) {
            Location room = center.clone().add(node[0] * spacing, 0, node[1] * spacing);
            if (!safeVolume(room, 9, 8)) {
                restore();
                return false;
            }
            rooms.add(room);
        }

        for (int[] edge : edges) {
            if (edge[0] < rooms.size() && edge[1] < rooms.size()
                    && !safeCorridor(rooms.get(edge[0]), rooms.get(edge[1]))) {
                restore();
                return false;
            }
        }
        for (Location room : rooms) buildRoom(room, 7);
        for (int[] edge : edges) {
            if (edge[0] < rooms.size() && edge[1] < rooms.size()) carveCorridor(rooms.get(edge[0]), rooms.get(edge[1]));
        }
        decorateRooms();
        return true;
    }

    private ZoneId zone() {
        try { return ZoneId.of(plugin.getConfig().getString("schedule.timezone", "Europe/Moscow")); }
        catch (Exception ignored) { return ZoneId.of("Europe/Moscow"); }
    }

    private boolean safeVolume(Location c, int r, int h) {
        World w = c.getWorld();
        for (int x = -r - 2; x <= r + 2; x++) for (int z = -r - 2; z <= r + 2; z++) {
            for (int y = -1; y <= h; y++) {
                Material m = w.getBlockAt(c.getBlockX()+x, c.getBlockY()+y, c.getBlockZ()+z).getType();
                if (!isNaturalTerrain(m)) return false;
            }
        }
        return true;
    }

    private boolean isNaturalTerrain(Material material) {
        if (material.isAir()) return true;
        String name = material.name();
        if (name.endsWith("_ORE")) return true;
        return name.equals("STONE") || name.equals("DEEPSLATE") || name.equals("TUFF")
                || name.equals("ANDESITE") || name.equals("DIORITE") || name.equals("GRANITE")
                || name.equals("DIRT") || name.equals("COARSE_DIRT") || name.equals("ROOTED_DIRT")
                || name.equals("GRAVEL") || name.equals("CLAY") || name.equals("CALCITE")
                || name.equals("DRIPSTONE_BLOCK") || name.equals("POINTED_DRIPSTONE")
                || name.equals("SAND") || name.equals("RED_SAND") || name.equals("SANDSTONE")
                || name.equals("RED_SANDSTONE") || name.equals("MUD") || name.equals("PACKED_MUD")
                || name.equals("MUDDY_MANGROVE_ROOTS") || name.equals("SNOW_BLOCK");
    }

    private boolean safeCorridor(Location a, Location b) {
        int ax = a.getBlockX(), az = a.getBlockZ();
        int bx = b.getBlockX(), bz = b.getBlockZ();
        int dx = Integer.compare(bx, ax), dz = Integer.compare(bz, az);
        int x = ax + (dx != 0 ? dx * 7 : 0);
        int z = az + (dx == 0 && dz != 0 ? dz * 7 : 0);
        int endX = bx - (dz == 0 && dx != 0 ? dx * 7 : 0);
        int endZ = bz - (dz != 0 ? dz * 7 : 0);
        while (x != endX) {
            if (!safeTunnelColumn(x, z, true, a.getBlockY())) return false;
            x += Integer.compare(endX, x);
        }
        while (z != endZ) {
            if (!safeTunnelColumn(x, z, false, a.getBlockY())) return false;
            z += Integer.compare(endZ, z);
        }
        return safeTunnelColumn(endX, endZ, true, a.getBlockY());
    }

    private boolean safeTunnelColumn(int x, int z, boolean alongX, int y) {
        World world = center.getWorld();
        for (int width = -2; width <= 2; width++) {
            int bx = x + (alongX ? 0 : width);
            int bz = z + (alongX ? width : 0);
            for (int dy = -1; dy <= 3; dy++) {
                if (!isNaturalTerrain(world.getBlockAt(bx, y + dy, bz).getType())) return false;
            }
        }
        return true;
    }

    private void remember(Block block) {
        originals.putIfAbsent(block.getLocation(), block.getBlockData().clone());
    }

    private void set(Location location, Material material) {
        Block block = location.getBlock();
        remember(block);
        block.setType(material, false);
    }

    private void setData(Location location, String data) {
        Block block = location.getBlock();
        remember(block);
        try {
            block.setBlockData(Bukkit.createBlockData(data), false);
        } catch (IllegalArgumentException ignored) {
            block.setType(palette.stair(), false);
        }
    }

    private void buildRoom(Location c, int r) {
        World w = c.getWorld();
        for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
            set(c.clone().add(x, -1, z), (Math.abs(x) == r || Math.abs(z) == r) ? palette.floorTrim() : palette.floor());
            for (int y = 0; y <= 6; y++) {
                boolean wall = Math.abs(x) == r || Math.abs(z) == r;
                if (wall && y < 6) {
                    Material block = (y == 0 || y == 5 || Math.abs(x) == r && Math.abs(z) == r)
                            ? palette.wallTrim() : palette.wall();
                    set(c.clone().add(x, y, z), block);
                } else if (y == 6) {
                    set(c.clone().add(x, y, z), (x % 4 == 0 && z % 4 == 0) ? palette.accent() : palette.ceiling());
                } else {
                    set(c.clone().add(x, y, z), Material.AIR);
                }
            }
        }

        // Reinforced corner pillars, wall bands and ceiling ribs.
        for (int sx : new int[]{-1, 1}) for (int sz : new int[]{-1, 1}) {
            for (int y = 0; y <= 5; y++) set(c.clone().add(sx * (r-1), y, sz * (r-1)), palette.pillar());
        }
        for (int x = -r+2; x <= r-2; x += 4) {
            set(c.clone().add(x, 5, -r), palette.wallTrim());
            set(c.clone().add(x, 5, r), palette.wallTrim());
        }
        for (int z = -r+2; z <= r-2; z += 4) {
            set(c.clone().add(-r, 5, z), palette.wallTrim());
            set(c.clone().add(r, 5, z), palette.wallTrim());
        }

        // Four wall sconces and a central ceiling fixture.
        for (int x : new int[]{-4, 4}) {
            placeLight(c.clone().add(x, 3, -r+1));
            placeLight(c.clone().add(x, 3, r-1));
        }
        set(c.clone().add(0, 5, 0), palette.accent());
        set(c.clone().add(0, 4, 0), palette.light());

        // A distinct architectural feature in every room.
        int type = rooms.size() % 7;
        switch (type) {
            case 1 -> buildStairFeature(c);
            case 2 -> buildPillarHall(c);
            case 3 -> buildAltar(c);
            case 4 -> buildLibrary(c);
            case 5 -> buildArchFeature(c);
            case 6 -> buildDoorRoom(c);
            default -> buildFloorPattern(c);
        }
    }

    private void placeLight(Location at) {
        set(at, palette.light());
        if (palette.light() == Material.LANTERN || palette.light() == Material.SOUL_LANTERN) {
            set(at.clone().add(0, 1, 0), palette.decoration() == Material.IRON_BARS ? Material.IRON_BARS : palette.wallTrim());
        }
    }

    private void buildFloorPattern(Location c) {
        for (int i = -3; i <= 3; i++) {
            set(c.clone().add(i, -0.0, 0), Math.abs(i) == 3 ? palette.accent() : palette.floorTrim());
            set(c.clone().add(0, 0, i), Math.abs(i) == 3 ? palette.accent() : palette.floorTrim());
        }
    }

    private void buildStairFeature(Location c) {
        for (int i = 0; i < 5; i++) {
            Location step = c.clone().add(-4 + i, i, -3);
            setData(step, "minecraft:" + palette.stair().getKey().getKey()
                    + "[facing=east,half=bottom,shape=straight,waterlogged=false]");
            set(step.clone().add(0, 1, 0), Material.AIR);
        }
        for (int y = 0; y < 5; y++) {
            set(c.clone().add(3, y, -3), palette.pillar());
            set(c.clone().add(3, y, -2), palette.pillar());
        }
        placeLight(c.clone().add(3, 4, -2));
    }

    private void buildPillarHall(Location c) {
        for (int x : new int[]{-3, 3}) for (int z : new int[]{-3, 3}) {
            for (int y = 0; y <= 4; y++) set(c.clone().add(x, y, z), palette.pillar());
            set(c.clone().add(x, 5, z), palette.accent());
        }
        for (int x : new int[]{-3, 3}) for (int z : new int[]{-3, 3}) placeLight(c.clone().add(x, 3, z));
    }

    private void buildAltar(Location c) {
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
            if (Math.abs(x) == 2 || Math.abs(z) == 2) set(c.clone().add(x, 0, z), palette.wallTrim());
        }
        set(c.clone().add(0, 0, 0), palette.accent());
        set(c.clone().add(0, 1, 0), Material.CRYING_OBSIDIAN);
        set(c.clone().add(0, 2, 0), palette.light());
        for (int x : new int[]{-2,2}) for (int z : new int[]{-2,2}) {
            set(c.clone().add(x, 0, z), palette.pillar());
            placeLight(c.clone().add(x, 2, z));
        }
    }

    private void buildLibrary(Location c) {
        for (int x : new int[]{-5, 5}) for (int z = -3; z <= 3; z++) {
            set(c.clone().add(x, 0, z), Material.BOOKSHELF);
            set(c.clone().add(x, 1, z), Material.BOOKSHELF);
            if (z % 2 == 0) set(c.clone().add(x, 2, z), palette.wallTrim());
        }
        set(c.clone().add(-5, 3, 0), palette.light());
        set(c.clone().add(5, 3, 0), palette.light());
    }

    private void buildArchFeature(Location c) {
        for (int side : new int[]{-1, 1}) {
            for (int y = 0; y <= 4; y++) set(c.clone().add(side * 3, y, 0), palette.pillar());
            set(c.clone().add(side * 2, 4, 0), palette.wallTrim());
            set(c.clone().add(side, 5, 0), palette.wallTrim());
        }
        set(c.clone().add(0, 5, 0), palette.accent());
        placeLight(c.clone().add(0, 3, 0));
    }

    private void buildDoorRoom(Location c) {
        // A real two-block-high door set into an interior partition.
        for (int x = -4; x <= 4; x++) {
            if (x == 0) continue;
            for (int y = 0; y <= 3; y++) set(c.clone().add(x, y, 2), y == 3 ? palette.wallTrim() : palette.wall());
        }
        String key = palette.door().getKey().getKey();
        setData(c.clone().add(0, 0, 2), "minecraft:" + key
                + "[facing=north,half=lower,hinge=left,open=false,powered=false]");
        setData(c.clone().add(0, 1, 2), "minecraft:" + key
                + "[facing=north,half=upper,hinge=left,open=false,powered=false]");
        for (int x : new int[]{-4, 4}) {
            for (int y = 0; y <= 4; y++) set(c.clone().add(x, y, 2), palette.pillar());
            placeLight(c.clone().add(x, 3, 1));
        }
        set(c.clone().add(0, 4, 2), palette.accent());
    }

    private void carveCorridor(Location a, Location b) {
        int ax = a.getBlockX(), az = a.getBlockZ();
        int bx = b.getBlockX(), bz = b.getBlockZ();
        int dx = Integer.compare(bx, ax), dz = Integer.compare(bz, az);
        // Start and finish at the room walls, not through the room centres.
        int x = ax + (dx != 0 ? dx * 7 : 0);
        int z = az + (dx == 0 && dz != 0 ? dz * 7 : 0);
        int endX = bx - (dz == 0 && dx != 0 ? dx * 7 : 0);
        int endZ = bz - (dz != 0 ? dz * 7 : 0);
        int y = a.getBlockY();

        while (x != endX) {
            carveTunnel(x, z, y, true);
            x += Integer.compare(endX, x);
        }
        while (z != endZ) {
            carveTunnel(x, z, y, false);
            z += Integer.compare(endZ, z);
        }
        carveTunnel(endX, endZ, y, true);
    }

    private void carveTunnel(int x, int z, int y, boolean alongX) {
        World world = center.getWorld();
        for (int width = -1; width <= 1; width++) {
            int bx = x + (alongX ? 0 : width);
            int bz = z + (alongX ? width : 0);
            set(new Location(world, bx, y - 1, bz), palette.floor());
            set(new Location(world, bx, y + 3, bz), palette.ceiling());
            set(new Location(world, bx, y, bz), Material.AIR);
            set(new Location(world, bx, y + 1, bz), Material.AIR);
            set(new Location(world, bx, y + 2, bz), Material.AIR);
        }
        for (int side : new int[]{-2, 2}) {
            int bx = x + (alongX ? 0 : side);
            int bz = z + (alongX ? side : 0);
            for (int dy = 0; dy <= 2; dy++) set(new Location(world, bx, y + dy, bz), palette.wall());
        }
        // Wall torches every few blocks; the 3x3 walking clearance stays unobstructed.
        if (Math.floorMod(x + z, 9) == 0) {
            if (alongX) {
                setData(new Location(world, x, y + 2, z - 2), "minecraft:wall_torch[facing=south]");
                setData(new Location(world, x, y + 2, z + 2), "minecraft:wall_torch[facing=north]");
            } else {
                setData(new Location(world, x - 2, y + 2, z), "minecraft:wall_torch[facing=east]");
                setData(new Location(world, x + 2, y + 2, z), "minecraft:wall_torch[facing=west]");
            }
        }
    }

    private void decorateRooms() {
        int min = plugin.getConfig().getInt("generation.chest-min", 6);
        int max = plugin.getConfig().getInt("generation.chest-max", 10);
        chestCount = Math.max(1, Math.min(rooms.size(), min + random.nextInt(Math.max(1, max - min + 1))));
        List<Location> chestSpots = new ArrayList<>();
        for (int i = 0; i < rooms.size(); i++) {
            Location room = rooms.get(i);
            // Wall torches, floor trim and small props vary from room to room.
            if (i % 2 == 0) {
                set(room.clone().add(-5, 0, 0), palette.decoration());
                set(room.clone().add(5, 0, 0), palette.decoration());
            }
            if (i < chestCount) {
                int[][] spots = {{-4, -4},{4, -4},{-4, 4},{4, 4},{0, -5},{0, 5}};
                int[] spot = spots[(i * 3 + 1) % spots.length];
                Location chest = room.clone().add(spot[0], 0, spot[1]);
                // Keep the chest clear of the wall and leave a walkable approach.
                chestSpots.add(chest);
            }
            if (random.nextDouble() < 0.72) {
                Location mobAt = room.clone().add(random.nextInt(5)-2, 0, random.nextInt(5)-2);
                Entity mob = room.getWorld().spawnEntity(mobAt, random.nextBoolean() ? EntityType.ZOMBIE : EntityType.SKELETON);
                spawned.add(mob.getUniqueId());
                mob.setCustomName("§5Страж данжа");
                mob.setCustomNameVisible(false);
            }
        }
        for (Location chest : chestSpots) fillChest(chest);
    }

    private void fillChest(Location location) {
        set(location, Material.CHEST);
        if (!(location.getBlock().getState() instanceof Container container)) return;
        var inventory = container.getInventory();
        int slots = 5 + random.nextInt(5);
        List<ItemStack> pool = new ArrayList<>(List.of(
                new ItemStack(Material.IRON_INGOT, 2 + random.nextInt(5)),
                new ItemStack(Material.GOLD_INGOT, 1 + random.nextInt(4)),
                new ItemStack(Material.COOKED_BEEF, 3 + random.nextInt(6)),
                new ItemStack(Material.ARROW, 8 + random.nextInt(17)),
                new ItemStack(Material.EXPERIENCE_BOTTLE, 2 + random.nextInt(5)),
                new ItemStack(Material.GOLDEN_APPLE, 1),
                new ItemStack(Material.DIAMOND, 1 + random.nextInt(2)),
                new ItemStack(Material.EMERALD, 2 + random.nextInt(5)),
                new ItemStack(Material.ENDER_PEARL, 1 + random.nextInt(3)),
                new ItemStack(Material.GOLDEN_CARROT, 2 + random.nextInt(5))
        ));
        Collections.shuffle(pool, random);
        for (int i = 0; i < slots && i < pool.size(); i++) inventory.setItem(random.nextInt(inventory.getSize()), pool.get(i));
        double maceChance = plugin.getConfig().getDouble("loot.legendary-mace-chance-per-chest", 0.012);
        if (plugin.getConfig().getBoolean("loot.mace.enabled", true) && random.nextDouble() < maceChance) {
            inventory.addItem(createLegendaryMace());
        }
        container.update(true, false);
    }

    private ItemStack createLegendaryMace() {
        ItemStack mace = new ItemStack(Material.MACE);
        var meta = mace.getItemMeta();
        meta.displayName(net.kyori.adventure.text.minimessage.MiniMessage.miniMessage().deserialize(
                plugin.getConfig().getString("loot.mace.name", "<light_purple><bold>Небесный раскол</bold></light_purple>")));
        List<net.kyori.adventure.text.Component> lore = new ArrayList<>();
        for (String line : plugin.getConfig().getStringList("loot.mace.lore")) {
            lore.add(net.kyori.adventure.text.minimessage.MiniMessage.miniMessage().deserialize(line));
        }
        if (!lore.isEmpty()) meta.lore(lore);
        meta.addEnchant(org.bukkit.enchantments.Enchantment.WIND_BURST,
                plugin.getConfig().getInt("loot.mace.wind-burst-level", 10), true);
        meta.addEnchant(org.bukkit.enchantments.Enchantment.UNBREAKING,
                plugin.getConfig().getInt("loot.mace.unbreaking-level", 3), true);
        mace.setItemMeta(meta);
        return mace;
    }

    Location getEntry() {
        if (rooms.isEmpty()) return center == null ? null : center.clone().add(0.5, 1, 0.5);
        return rooms.get(0).clone().add(0.5, 1, 0.5);
    }

    Location findUnderground(World world, Random random) {
        int range = plugin.getConfig().getInt("schedule.search-radius", 5000);
        int min = plugin.getConfig().getInt("schedule.min-y", -20);
        int max = plugin.getConfig().getInt("schedule.max-y", 25);
        for (int i = 0; i < 150; i++) {
            int x = world.getSpawnLocation().getBlockX() + random.nextInt(range * 2 + 1) - range;
            int z = world.getSpawnLocation().getBlockZ() + random.nextInt(range * 2 + 1) - range;
            int y = Math.max(world.getMinHeight() + 10, Math.min(world.getMaxHeight() - 20,
                    min + random.nextInt(Math.max(1, max - min + 1))));
            Location candidate = new Location(world, x, y, z);
            if (world.getBlockAt(x, y, z).getType().isAir()
                    && world.getBlockAt(x, y - 1, z).getType().isSolid()
                    && world.getBlockAt(x, y + 7, z).getType().isSolid()) return candidate;
        }
        return null;
    }

    boolean isInside(Location location) {
        return center != null && location.getWorld() != null && location.getWorld().equals(center.getWorld())
                && location.distanceSquared(center) <= (double) radius * radius;
    }

    String getStyleName() { return styleName == null ? "—" : styleName; }
    String getLayoutName() { return layoutName == null ? "—" : layoutName; }
    int getChestCount() { return chestCount; }

    void restore() {
        for (Map.Entry<Location, BlockData> entry : originals.entrySet()) {
            if (entry.getKey().getWorld() != null) entry.getKey().getBlock().setBlockData(entry.getValue(), false);
        }
        for (UUID id : spawned) {
            Entity entity = Bukkit.getEntity(id);
            if (entity != null) entity.remove();
        }
        originals.clear();
        rooms.clear();
        spawned.clear();
        center = null;
        chestCount = 0;
    }
}
