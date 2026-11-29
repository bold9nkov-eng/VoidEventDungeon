package ru.voidmain.voideventdungeon;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.*;

final class DungeonManager {
    private final JavaPlugin plugin;
    private final Map<Location, org.bukkit.block.data.BlockData> originals = new LinkedHashMap<>();
    private final List<Location> rooms = new ArrayList<>();
    private final List<UUID> spawned = new ArrayList<>();
    private Location center;
    private int radius;

    DungeonManager(JavaPlugin plugin) { this.plugin = plugin; }

    boolean generate(Location requested) {
        restore();
        World world = requested.getWorld();
        if (world == null) return false;
        int y = requested.getBlockY();
        if (y < world.getMinHeight()+8 || y > world.getMaxHeight()-16) return false;
        center = requested.getBlock().getLocation();
        radius = plugin.getConfig().getInt("generation.protect-radius", 90);
        Random random = new Random();
        int count = 7 + random.nextInt(4);
        int roomRadius = 5;
        for (int i=0;i<count;i++) {
            double angle = Math.PI*2*i/count;
            int x = center.getBlockX() + (i==0 ? 0 : (int)(Math.cos(angle)*(18+random.nextInt(12))));
            int z = center.getBlockZ() + (i==0 ? 0 : (int)(Math.sin(angle)*(18+random.nextInt(12))));
            Location room = new Location(world,x,y,z);
            if (!safeVolume(room, roomRadius, 5)) { restore(); return false; }
            rooms.add(room);
        }
        for (Location room : rooms) carveRoom(room, roomRadius);
        for (int i=1;i<rooms.size();i++) carveCorridor(rooms.get(i-1), rooms.get(i));
        decorate();
        return true;
    }

    private boolean safeVolume(Location c,int r,int h) {
        World w=c.getWorld();
        for(int x=-r-2;x<=r+2;x++) for(int z=-r-2;z<=r+2;z++) {
            for(int y=-1;y<=h;y++) {
                Material m=w.getBlockAt(c.getBlockX()+x,c.getBlockY()+y,c.getBlockZ()+z).getType();
                if(m==Material.BEDROCK || m==Material.WATER || m==Material.LAVA) return false;
            }
        }
        return true;
    }
    private void remember(Block b) { originals.putIfAbsent(b.getLocation(), b.getBlockData().clone()); }
    private void set(Location l,Material material) {
        Block b=l.getBlock(); remember(b); b.setType(material,false);
    }
    private void carveRoom(Location c,int r) {
        for(int x=-r;x<=r;x++) for(int z=-r;z<=r;z++) for(int y=-1;y<=5;y++) {
            Location l=c.clone().add(x,y,z);
            boolean edge=Math.abs(x)==r || Math.abs(z)==r || y==-1 || y==5;
            set(l,edge ? Material.DEEPSLATE_BRICKS : Material.AIR);
        }
        set(c.clone().add(0,5,0),Material.CHISELED_TUFF);
        set(c.clone().add(-r+1,0,-r+1),Material.SOUL_LANTERN);
        set(c.clone().add(r-1,0,r-1),Material.SOUL_LANTERN);
    }
    private void carveCorridor(Location a,Location b) {
        int x=a.getBlockX(), z=a.getBlockZ(), tx=b.getBlockX(), tz=b.getBlockZ();
        int y=a.getBlockY()+1;
        while(x!=tx) { carveTunnel(x,z,y); x+=Integer.compare(tx,x); }
        while(z!=tz) { carveTunnel(x,z,y); z+=Integer.compare(tz,z); }
    }
    private void carveTunnel(int x,int z,int y) {
        for(int dx=-2;dx<=2;dx++) for(int dy=-1;dy<=3;dy++) {
            Location l=new Location(center.getWorld(),x+dx,y+dy,z);
            set(l,dy==-1 || dy==3 ? Material.DEEPSLATE_BRICKS : Material.AIR);
        }
    }
    private void decorate() {
        for(Location room:rooms) {
            Location chest=room.clone().add(0,0,3);
            set(chest,Material.CHEST);
            if(chest.getBlock().getState() instanceof org.bukkit.block.Container container) {
                container.getInventory().addItem(new org.bukkit.inventory.ItemStack(Material.IRON_INGOT,2+new Random().nextInt(4)));
                container.update();
            }
            if(new Random().nextDouble()<0.45) {
                Entity mob=room.getWorld().spawnEntity(room.clone().add(2,0,0),org.bukkit.entity.EntityType.ZOMBIE);
                spawned.add(mob.getUniqueId());
            }
        }
    }
    Location getEntry() {
        if(rooms.isEmpty()) return center.clone().add(0,1,0);
        return rooms.get(0).clone().add(0.5,1,0.5);
    }
    Location findUnderground(World world,Random random) {
        int range=plugin.getConfig().getInt("schedule.search-radius",5000);
        int min=plugin.getConfig().getInt("schedule.min-y",-20), max=plugin.getConfig().getInt("schedule.max-y",25);
        for(int i=0;i<100;i++) {
            int x=world.getSpawnLocation().getBlockX()+random.nextInt(range*2+1)-range;
            int z=world.getSpawnLocation().getBlockZ()+random.nextInt(range*2+1)-range;
            int y=Math.max(world.getMinHeight()+10,Math.min(world.getMaxHeight()-20,min+random.nextInt(Math.max(1,max-min+1))));
            Location candidate=new Location(world,x,y,z);
            if(world.getBlockAt(x,y,z).getType().isAir() && world.getBlockAt(x,y-1,z).getType().isSolid()
                    && world.getBlockAt(x,y+6,z).getType().isSolid()) return candidate;
        }
        return null;
    }
    boolean isInside(Location l) {
        return center!=null && l.getWorld()!=null && l.getWorld().equals(center.getWorld())
                && l.distanceSquared(center)<=((double)radius*radius);
    }
    void restore() {
        for(var entry:originals.entrySet()) {
            if(entry.getKey().getWorld()!=null) entry.getKey().getBlock().setBlockData(entry.getValue(),false);
        }
        for(UUID id:spawned) {
            Entity entity=Bukkit.getEntity(id);
            if(entity!=null) entity.remove();
        }
        originals.clear(); rooms.clear(); spawned.clear(); center=null;
    }
}