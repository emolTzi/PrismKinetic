package io.github.emoltzi.prismkinetic.client;

import io.github.emoltzi.prismkinetic.client.vfx.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import java.io.*;
import java.util.function.BiPredicate;

/** Client-thread entry points. Positions are absolute world coordinates, colors are 0xRRGGBB. */
public final class PrismApi {
    private PrismApi() {}
    public static FrameBudget.Tier tier() { return Prism.tier(); }
    public static long poseMillis(int entityId) { return Prism.pose(entityId); }
    public static void freeze(int entityId,int millis) { Prism.clock.hold(entityId,Prism.cue(),millis); }

    /** Publish once per entity draw. Change swingId on each new swing. */
    public static void sweep(Entity actor,long swingId,Vec3 root,Vec3 tip,int color) {
        publish(actor,swingId,"blade",root,tip,color,130);
    }
    public static void sweep(Entity actor,long swingId,String assetId,int elapsedMs,Vec3 root,Vec3 tip) {
        var t=AssetLibrary.track(assetId,EffectAsset.Type.RIBBON);
        if(t!=null && elapsedMs>=t.start() && elapsedMs<t.end())
            publish(actor,swingId,assetId,root,tip,t.color(),t.tail());
    }
    private static void publish(Entity actor,long swing,String pair,Vec3 a,Vec3 b,int rgb,int tail) {
        if(Prism.shadow()) return;
        Prism.trails.publish(actor.getUUID(),actor.getId(),pair,swing,pair,actor.getX(),actor.getY(),actor.getZ(),
                a.x,a.y,a.z,b.x,b.y,b.z,rgb,tail);
    }
    public static void beam(Vec3 start,Vec3 end,int rgb) {
        Prism.effects.add(EffectAsset.Type.BEAM,start,end,rgb,.24,900);
    }
    public static void clash(Vec3 start,Vec3 end) {
        var center=start.lerp(end,.5);
        beam(start,center,0x37caff);
        beam(end,center,0xff614b);
        Prism.effects.add(EffectAsset.Type.INTERFERENCE,center,end,0xffdd88,.83,900);
    }
    public static void dome(Vec3 center,double radius,int rgb) {
        Prism.effects.add(EffectAsset.Type.DOME,center,center,rgb,radius,1800);
    }
    public static void fracture(Vec3 ground,int rgb) { Prism.effects.fracture(ground,rgb); }
    public static void impact(Vec3 at,int rgb) { Prism.effects.impact(at,rgb,55); }

    /** The caller retains stream ownership. The predicate validates model name and full bone path. */
    public static void register(InputStream json,BiPredicate<String,String> bones) throws IOException {
        AssetLibrary.register(json,bones);
    }
    /** Trigger confirmed_hit, cast or reaction tracks. Vector is the normal for hits, endpoint for casts. */
    public static boolean play(String id,String trigger,Vec3 at,Vec3 vector,long seed) {
        var effect=AssetLibrary.get(id);
        return effect!=null && Prism.effects.play(effect,trigger,at,vector,seed);
    }
}
