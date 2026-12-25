package io.github.emoltzi.prismkinetic.client;

import io.github.emoltzi.prismkinetic.client.vfx.LightPool;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.framebuffer.VeilFramebuffers;
import foundry.veil.api.client.render.light.data.PointLightData;
import foundry.veil.api.client.render.light.renderer.LightRenderHandle;
import foundry.veil.api.client.render.light.renderer.LightRenderer;
import java.util.List;

/** Resolves only in an opted-in desktop client. Veil retains ownership of all GPU resources. */
final class VeilDriver implements VeilBridge.Driver {
    private final java.util.Map<Long,LightRenderHandle<PointLightData>> pool=new java.util.HashMap<>(8);
    private LightRenderer owner;
    @Override public void clear() {
        for(var handle:pool.values()) if(handle.isValid()) handle.free();
        pool.clear();owner=null;
    }
    @Override public int upload(List<LightPool.Intent> lamps) {
        var renderer=VeilRenderSystem.renderer();
        if(renderer==null || lamps.isEmpty()) { clear();return 0; }
        var target=renderer.getFramebufferManager().getFramebuffer(VeilFramebuffers.LIGHT);
        if(target==null || target.getId()<=0) { clear();return 0; }
        var next=renderer.getLightRenderer();
        if(next!=owner) { clear();owner=next; }
        int n=Math.min(5,lamps.size());
        var iter=pool.entrySet().iterator();
        while(iter.hasNext()) {
            var entry=iter.next();boolean keep=false;
            for(int i=0;i<n;i++) if(lamps.get(i).id()==entry.getKey()) { keep=true;break; }
            if(!keep || !entry.getValue().isValid()) {
                if(entry.getValue().isValid()) entry.getValue().free();
                iter.remove();
            }
        }
        int valid=0;
        for(int i=0;i<n;i++) {
            var l=lamps.get(i);var handle=pool.get(l.id());
            var light=handle==null?new PointLightData():handle.getLightData();
            light.setPosition(l.x(),l.y(),l.z()).setColor(l.color()).setBrightness(l.energy())
                    .setRadius(l.radius()).setOcclusionEnabled(false);
            if(handle==null) { handle=owner.addLight(light);pool.put(l.id(),handle); }
            else handle.markDirty();
            if(handle.isValid()) valid++;
        }
        return valid;
    }
}
