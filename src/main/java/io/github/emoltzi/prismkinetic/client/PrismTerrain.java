package io.github.emoltzi.prismkinetic.client;

import io.github.emoltzi.prismkinetic.client.vfx.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.world.phys.Vec3;
import static io.github.emoltzi.prismkinetic.client.Prism.mc;

/** Sample only loaded block columns, once per event. Never force a chunk load or modify terrain. */
final class PrismTerrain implements VoxelTrace.Grid {
    private final int yBase;
    private final Map<Long,List<VoxelTrace.Box>> cache=new HashMap<>();
    private PrismTerrain(double y) { yBase=(int)Math.floor(y); }
    @Override public List<VoxelTrace.Box> boxes(int x,int z) {
        long key=((long)x<<32)^(z&0xffffffffL);
        var result=cache.get(key);
        if(result!=null) return result;
        var level=mc.level;
        if(level==null) return List.of();
        var chunk=level.getChunkSource().getChunkNow(x>>4,z>>4);
        if(chunk==null) return List.of();
        result=new ArrayList<>(5);
        for(int y=yBase-3;y<=yBase+2;y++) {
            var pos=new BlockPos(x,y,z);
            var state=chunk.getBlockState(pos);
            if(state.isAir()) continue;
            for(var box:state.getCollisionShape(level,pos).toAabbs()) result.add(
                    new VoxelTrace.Box(x+box.minX,y+box.minY,z+box.minZ,x+box.maxX,y+box.maxY,z+box.maxZ));
        }
        cache.put(key,result);
        return result;
    }
    record Contact(Vec3 point,TextureAtlasSprite sprite,List<VoxelTrace.Segment> cracks) {}
    static Contact sample(Vec3 p,long seed,double reach,boolean lite) {
        if(mc.level==null) return null;
        var grid=new PrismTerrain(p.y);
        double y=VoxelTrace.floor(grid,p.x,p.y,p.z);
        if(!Double.isFinite(y)) return null;
        var pos=BlockPos.containing(p.x,y-.001,p.z);
        var chunk=mc.level.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4);
        if(chunk==null) return null;
        var state=chunk.getBlockState(pos);
        if(state.isAir()) return null;
        var sprite=mc.getBlockRenderer().getBlockModel(state).getParticleIcon(net.neoforged.neoforge.client.model.data.ModelData.EMPTY);
        var segments=new ArrayList<VoxelTrace.Segment>();
        int n=lite?5:10;
        for(int i=0;i<n;i++) {
            double angle=Math.PI*2*(i+.73*ParticlePool.random(seed+i))/n;
            VoxelTrace.fracture(grid,p.x,y,p.z,angle,reach*(.54+.46*ParticlePool.random(seed-i-1)),
                    ParticlePool.mix(seed+i),!lite || i%2==0,segments);
        }
        return new Contact(new Vec3(p.x,y+.04,p.z),sprite,List.copyOf(segments));
    }
}
