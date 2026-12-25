package io.github.emoltzi.prismkinetic.client.vfx;

import io.github.emoltzi.prismkinetic.client.geo.BedrockGeoLoader;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import java.io.*;
import java.util.*;

/** Commit a complete validated generation on the reload apply thread. */
public final class AssetLibrary {
    private AssetLibrary() {}
    record Index(Map<String,EffectAsset> effects,Map<String,EffectAsset> weapons,Map<String,EffectAsset> offhands) {}
    private static volatile Index current=new Index(Map.of(),Map.of(),Map.of());
    public static EffectAsset get(String key) { return current.effects.get(key); }
    public static EffectAsset weapon(String model) { return current.weapons.get(model); }
    public static EffectAsset offhand(String model) { return current.offhands.get(model); }
    public static EffectAsset.Track track(String key,EffectAsset.Type type) {
        var asset=get(key);return asset==null?null:asset.first(type);
    }
    static Index index(Map<String,EffectAsset> next) throws IOException {
        Map<String,EffectAsset> weapons=new HashMap<>(),offhands=new HashMap<>();
        for(var asset:next.values()) {
            if(asset.first(EffectAsset.Type.RIBBON)==null) continue;
            var slots=asset.secondary()?offhands:weapons;
            if(slots.put(modelKey(asset),asset)!=null)
                throw new IOException("duplicate weapon binding "+asset.model()+" at "+asset.bone());
        }
        for(var second:offhands.values()) {
            var first=weapons.get(modelKey(second));
            if(first==null || first.bone().equals(second.bone()))
                throw new IOException("invalid secondary binding "+second.model());
        }
        return new Index(Map.copyOf(next),Map.copyOf(weapons),Map.copyOf(offhands));
    }
    private static String modelKey(EffectAsset asset) {
        return asset.id().split(":")[0]+":"+asset.model();
    }

    private static final Map<String,EffectAsset> registered=new HashMap<>();

    /** A registered default survives reload. A resource pack may override it by ID. */
    public static synchronized void register(InputStream json,java.util.function.BiPredicate<String,String> bones) throws IOException {
        var asset=EffectAsset.read(json,bones);
        var next=new HashMap<>(current.effects);
        if(next.putIfAbsent(asset.id(),asset)!=null) throw new IOException("duplicate effect "+asset.id());
        current=index(next);
        registered.put(asset.id(),asset);
    }

    public static synchronized void reload(ResourceManager resources) {
        var next=new HashMap<>(registered);
        Map<ResourceLocation,BedrockGeoLoader.Definition> models=new HashMap<>();
        try {
            var files=resources.listResources("vfx",id->id.getNamespace().equals("prismkinetic") && id.getPath().endsWith(".json"));
            var custom=resources.listResources("prismkinetic/vfx",id->id.getPath().endsWith(".json"));
            if(files.size()+custom.size()>128) throw new IOException("too many VFX assets");
            var seen=new HashSet<String>();
            for(var folder:List.of(files,custom)) for(var entry:folder.entrySet()) {
                var path=entry.getKey();
                String ns=path.getNamespace();
                try(var stream=entry.getValue().open()) {
                    var asset=EffectAsset.read(stream,(model,bone)->models.computeIfAbsent(
                        ResourceLocation.fromNamespaceAndPath(ns,"geo/"+model+".geo.json"),geo->{
                            try(var reader=resources.openAsReader(geo)) { return BedrockGeoLoader.parse(reader); }
                            catch(IOException ex) { throw new UncheckedIOException(ex); }
                        }).hasPath(bone));
                    String prefix=folder==files?"vfx/":"prismkinetic/vfx/";
                    String expected=ns+":"+path.getPath().substring(prefix.length(),path.getPath().length()-5);
                    if(!asset.id().equals(expected) || !seen.add(expected)) throw new IOException("invalid id at "+path);
                    next.put(expected,asset);
                }
            }
            current=index(next);
        } catch(IOException | RuntimeException failure) {
            com.mojang.logging.LogUtils.getLogger().warn("Prism keeps previous VFX assets",failure);
        }
    }
}
