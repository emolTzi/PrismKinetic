package io.github.emoltzi.prismkinetic.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.emoltzi.prismkinetic.client.geo.*;
import io.github.emoltzi.prismkinetic.client.vfx.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import java.io.IOException;
import java.util.Map;

/** A local mannequin. No entity registration, texture or world changes. */
final class DemoFighter {
    private final KineticPoseSolver solver;
    private final BedrockGeoRig.History history;
    private final PoseStack model=new PoseStack();
    private final Vec3 origin;
    private final long start;

    DemoFighter(Vec3 origin) throws IOException {
        this.origin=origin;
        start=Prism.cue();
        var rig=BedrockGeoLoader.load(Prism.mc.getResourceManager(),
                ResourceLocation.parse("prismkinetic:geo/demo_fighter.geo.json"));
        solver=new KineticPoseSolver(new KineticRigSpec() {
            @Override public Style style(KineticFrame.State state,boolean flying) { return Style.CUT; }
        },rig,Map.of());
        history=rig.new History();
    }

    boolean update(long now) {
        long elapsed=now-start;
        if(elapsed>=1800) return false;
        float age=elapsed/50f;
        int tick=(int)age-18;
        var state=tick<16?KineticFrame.State.ATTACK_HEAVY:KineticFrame.State.IDLE;
        var motion=new KineticFrame(state,tick,18,0,0);
        solver.sample(history,motion,age,history.travel(origin.x,origin.z,0,age,1),0,age-(int)age);
        model.setIdentity();
        model.translate(0,1.5+solver.rig().groundOffset(),0);
        model.scale(1,-1,1);
        history.place(model);
        var asset=AssetLibrary.get("prismkinetic:demo");
        if(asset!=null && solver.rig().path("right_socket").equals(asset.bone()) && asset.first(EffectAsset.Type.RIBBON)!=null) {
            var track=asset.first(EffectAsset.Type.RIBBON);
            var a=point(asset,track.root());
            var b=point(asset,track.tip());
            int ms=(int)elapsed-730;
            if(ms>=track.start() && ms<track.end())
                Prism.trails.publish(new java.util.UUID(0,start),0,asset.model(),start,"preview",
                        origin.x,origin.y,origin.z,a.x,a.y,a.z,b.x,b.y,b.z,track.color(),track.tail());
        }
        return true;
    }
    private Vec3 point(EffectAsset asset,String key) {
        var offset=asset.sockets().get(key);
        return solver.rig().worldSocket(model,asset.bone(),origin,offset.x(),offset.y(),offset.z());
    }
    void draw(PrismMesh mesh) {
        var corners=new Vec3[8];
        solver.rig().root().visit(model,(pose,path,index,box)->{
            for(int i=0;i<8;i++) {
                var p=new Vector3f((i&1)==0?box.minX:box.maxX,(i&2)==0?box.minY:box.maxY,(i&4)==0?box.minZ:box.maxZ);
                pose.pose().transformPosition(p.div(16));
                corners[i]=origin.add(p.x,p.y,p.z);
            }
            for(int bit=1;bit<=4;bit*=2) for(int j=0;j<8;j++) if((j&bit)==0)
                mesh.line(corners[j],corners[j|bit],.008,path.contains("right_")?0xffba5c:0x64eaff,.95);
        });
    }
}
