package io.github.emoltzi.prismkinetic.client.vfx;

import com.google.gson.*;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.BiPredicate;

/** Executable behavior is deliberately confined to this vocabulary. No shader paths or scripts. */
public record EffectAsset(String id,String model,String bone,boolean secondary,Map<String,Offset> sockets,List<Track> tracks) {
    public record Offset(float x,float y,float z) {}
    public enum Type { RIBBON, RING, SPARK, CHIP, POINT_LIGHT, IMPACT, INTERFERENCE, DOME, BEAM }
    public record Track(String id,String on,Type type,int start,int end,int tail,String root,String tip,
                        String material,int color,float from,float radius,List<Integer> counts,String fallback,boolean core) {
        public int count(FrameBudget.Tier tier) { return counts.get(tier.ordinal()); }
        public long seed(long instance) { return ParticlePool.mix(instance^((long)id.hashCode()<<32)^type.ordinal()); }
    }
    public EffectAsset { sockets=Map.copyOf(sockets);tracks=List.copyOf(tracks); }
    public Track first(Type type) { for(Track t:tracks) if(t.type==type) return t; return null; }
    private static void require(boolean value,String name) {
        if(!value) throw new IllegalArgumentException("Prism asset: "+name);
    }
    private static JsonElement element(JsonReader in,int depth) throws IOException {
        require(depth<=10,"nesting");
        return switch(in.peek()) {
            case BEGIN_OBJECT -> {
                in.beginObject(); JsonObject o=new JsonObject();
                while(in.hasNext()) {
                    String name=in.nextName();require(!o.has(name),"duplicate "+name);
                    o.add(name,element(in,depth+1));
                }
                in.endObject();yield o;
            }
            case BEGIN_ARRAY -> {
                in.beginArray();JsonArray a=new JsonArray();
                while(in.hasNext()) { require(a.size()<32,"array length"); a.add(element(in,depth+1)); }
                in.endArray();yield a;
            }
            case NUMBER -> new JsonPrimitive(in.nextDouble());
            case STRING -> new JsonPrimitive(in.nextString());
            default -> throw new IllegalArgumentException("Prism asset value at "+in.getPath());
        };
    }
    private static void fields(JsonObject o,String names) {
        var keys=Set.of(names.split(" "));
        for(String key:o.keySet()) require(keys.contains(key),"unknown "+key);
    }
    private static String text(JsonObject o,String name) {
        require(o.has(name) && o.get(name).isJsonPrimitive() && o.getAsJsonPrimitive(name).isString(),name);
        return o.get(name).getAsString();
    }
    private static int integer(JsonElement e,int min,int max) {
        double n=number(e,min,max); require(n==Math.rint(n),"integer");return (int)n;
    }
    private static double number(JsonElement e,double min,double max) {
        require(e!=null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isNumber(),"number");
        double n=e.getAsDouble();require(n>=min && n<=max,"range");return n;
    }
    private static JsonArray array(JsonObject o,String key,int n) {
        require(o.has(key) && o.get(key).isJsonArray() && o.getAsJsonArray(key).size()==n,key);
        return o.getAsJsonArray(key);
    }
    private static String name(String s) { require(s.matches("[a-z][a-z0-9_]{0,63}"),s);return s; }
    public static EffectAsset read(InputStream stream,BiPredicate<String,String> boneExists) throws IOException {
        byte[] bytes=stream.readNBytes(65537);
        require(bytes.length<=65536,"64 KiB");
        JsonObject asset;
        try(var reader=new JsonReader(new InputStreamReader(new ByteArrayInputStream(bytes),StandardCharsets.UTF_8.newDecoder()))) {
            asset=element(reader,0).getAsJsonObject(); require(reader.peek()==JsonToken.END_DOCUMENT,"trailing data");
        }
        fields(asset,"schema id seed slot model bone sockets tracks");
        integer(asset.get("schema"),1,1);
        String id=text(asset,"id");require(id.matches("[a-z0-9_.-]+:[a-z][a-z0-9_]{0,63}"),id);
        require(text(asset,"seed").equals("instance"),"seed");
        String slot=asset.has("slot")?text(asset,"slot"):"primary";
        require(slot.equals("primary") || slot.equals("secondary"),"slot");
        String model="",bone="";
        var sockets=new HashMap<String,Offset>();
        if(asset.has("model") || asset.has("bone") || asset.has("sockets")) {
            model=name(text(asset,"model"));bone=text(asset,"bone");
            require(bone.matches("(/[A-Za-z0-9_.-]+){1,48}") && boneExists.test(model,bone),"bone "+bone);
            require(asset.has("sockets") && asset.get("sockets").isJsonObject(),"sockets");
            for(var entry:asset.getAsJsonObject("sockets").entrySet()) {
                var o=entry.getValue().getAsJsonObject();fields(o,"offsetPx");
                var a=array(o,"offsetPx",3);
                sockets.put(name(entry.getKey()),new Offset((float)-number(a.get(0),-256,256)/16,
                        (float)-number(a.get(1),-256,256)/16,(float)number(a.get(2),-256,256)/16));
            }
        }
        var ids=new HashSet<String>();var tracks=new ArrayList<Track>();
        int[] cost=new int[3],chips=new int[3],vertices=new int[3];
        require(asset.has("tracks") && asset.get("tracks").isJsonArray(),"tracks");
        for(var node:asset.getAsJsonArray("tracks")) {
            var o=node.getAsJsonObject();
            String key=name(text(o,"id")),on=text(o,"on"),priority=text(o,"priority");
            require(ids.add(key),"duplicate track "+key);
            require(priority.equals("core") || priority.equals("detail"),"priority");
            Type type=Type.valueOf(text(o,"type").toUpperCase(Locale.ROOT));
            boolean ribbon=type==Type.RIBBON;
            String trigger=switch(type) {
                case RIBBON -> "swing"; case BEAM,DOME -> "cast"; case INTERFERENCE -> "reaction";
                default -> "confirmed_hit";
            };
            require(on.equals(trigger) && text(o,"clock").equals(ribbon?"pose":"cue"),"trigger or clock");
            String base="id on clock type priority color ";
            fields(o,base+switch(type) {
                case RIBBON -> "pair windowMs tailMs material fallback";
                case RING -> "at axis durationMs radiusBlocks curve";
                case CHIP,SPARK -> "at durationMs counts";
                case POINT_LIGHT -> "at durationMs radiusBlocks requires fallback";
                case IMPACT -> "at durationMs fallback";
                case DOME,BEAM,INTERFERENCE -> "durationMs radiusBlocks material fallback";
            });
            int color=0x87e9ff;
            if(o.has("color")) {
                String hex=text(o,"color");require(hex.matches("#[A-Fa-f0-9]{6}"),"color");
                color=Integer.parseInt(hex.substring(1),16);
            }
            int start=0,end=0,tail=0;float from=0,radius=0;
            String root="",tip="",material="",fallback="";
            List<Integer> counts=List.of(0,0,0);
            if(!ribbon) end=integer(o.get("durationMs"),1,10000);
            if(on.equals("confirmed_hit")) require(text(o,"at").equals("event.hit"),"at");
            switch(type) {
                case RIBBON -> {
                    var pair=array(o,"pair",2);root=pair.get(0).getAsString();tip=pair.get(1).getAsString();
                    require(sockets.containsKey(root) && sockets.containsKey(tip) && !sockets.get(root).equals(sockets.get(tip)),"pair");
                    var w=array(o,"windowMs",2);start=integer(w.get(0),0,9999);end=integer(w.get(1),start+1,10000);
                    tail=integer(o.get("tailMs"),100,160);material="moon_edge";fallback="authored_arc";
                }
                case RING -> {
                    require(text(o,"axis").equals("event.normal") && text(o,"curve").equals("ease_out_cubic"),"ring");
                    var r=array(o,"radiusBlocks",2);from=(float)number(r.get(0),0,32);radius=(float)number(r.get(1),from,32);
                }
                case SPARK,CHIP -> {
                    var n=array(o,"counts",3);
                    counts=List.of(integer(n.get(0),0,128),integer(n.get(1),0,512),integer(n.get(2),0,1024));
                }
                case POINT_LIGHT -> {
                    require(text(o,"requires").equals("veilLight"),"requires");fallback="local_glow";
                    radius=(float)number(o.get("radiusBlocks"),.1,48);
                }
                case IMPACT -> { require(end>=33 && end<=66,"impact"); fallback="radial_lines"; }
                case BEAM,DOME,INTERFERENCE -> {
                    material=switch(type) { case DOME->"fresnel_dome";case BEAM->"axial_flow";default->"ion_seam"; };
                    fallback="atlas";radius=(float)number(o.get("radiusBlocks"),.01,48);
                }
            }
            // Fallbacks are terminal built-ins, never references to another track.
            if(!fallback.isEmpty()) require(text(o,"fallback").equals(fallback),"fallback");
            if(!material.isEmpty()) require(text(o,"material").equals(material),"material");
            for(var tier:FrameBudget.Tier.values()) {
                int i=tier.ordinal(),n=counts.get(i);
                cost[i]+=n;
                if(type==Type.CHIP) chips[i]+=n;
                vertices[i]+=switch(type) {
                    case SPARK -> n*6; case CHIP -> n*36; case RIBBON -> (16+16*i)*16;
                    case RING -> 256; case POINT_LIGHT -> 4; case IMPACT -> 128; default -> i==0?256:4096;
                };
                require(cost[i]<=tier.particles && chips[i]<=tier.rocks && vertices[i]<=tier.vertices,"cost "+tier);
            }
            tracks.add(new Track(key,on,type,start,end,tail,root,tip,material,color,from,radius,counts,fallback,priority.equals("core")));
        }
        require(!tracks.isEmpty(),"empty tracks");
        if(asset.has("slot")) require(tracks.stream().anyMatch(t->t.type()==Type.RIBBON),"weapon slot without ribbon");
        return new EffectAsset(id,model,bone,slot.equals("secondary"),sockets,tracks);
    }
}
