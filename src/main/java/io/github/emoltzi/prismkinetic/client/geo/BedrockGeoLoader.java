package io.github.emoltzi.prismkinetic.client.geo;

import com.google.gson.*;
import java.io.*;
import java.util.*;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

/** Bedrock positions are absolute, with +Y up. Vanilla parts use parent-local pivots and feet at Y=24. */
public final class BedrockGeoLoader {
    private BedrockGeoLoader() {}

    public static BedrockGeoRig load(ResourceManager resources, ResourceLocation geo) throws IOException {
        try (Reader reader = resources.openAsReader(geo)) {
            return parse(JsonParser.parseReader(reader).getAsJsonObject(),0,Axes.DEFAULT).bake();
        }
    }

    public static Definition parse(Reader reader) {
        return parse(JsonParser.parseReader(reader).getAsJsonObject(), 0);
    }

    public static Definition parse(JsonObject document, int index) {
        return parse(document,index,Axes.DEFAULT);
    }

    // Convert before mapping Bedrock X/Y to vanilla, for both bind and clip rotations.
    public enum Axes {
        DEFAULT(1,1,1), EAST(1,1,-1), WEST(-1,-1,1), IMPORT(-1,1,-1);
        final int x,y,z;
        Axes(int x,int y,int z) { this.x=x; this.y=y; this.z=z; }
    }

    public static Definition parse(JsonObject document,int index,Axes axes) {
        JsonObject geometry = document.getAsJsonArray("minecraft:geometry").get(index).getAsJsonObject();
        JsonObject desc = geometry.getAsJsonObject("description");
        int w = desc.get("texture_width").getAsInt(), h = desc.get("texture_height").getAsInt();
        if (w <= 0 || h <= 0) throw new IllegalArgumentException("Invalid atlas dimensions");
        Builder builder = new Builder(w, h, axes);
        for (JsonElement element : geometry.getAsJsonArray("bones")) {
            JsonObject bone = element.getAsJsonObject();
            String name = bone.get("name").getAsString();
            if (name.isBlank() || name.contains("/") || builder.bones.put(name, bone) != null)
                throw new IllegalArgumentException("Invalid or duplicate bone " + name);
        }
        builder.bones.keySet().forEach(builder::build);
        var paths=new LinkedHashMap<String,String>();
        builder.bones.keySet().forEach(name -> paths.put(name,builder.built.get(name).path));
        return new Definition(LayerDefinition.create(builder.mesh, w, h), builder.faces, axes,Map.copyOf(paths));
    }

    /** Keep the UV table with the layer. Vanilla's CubeDefinition only stores integer box offsets. */
    public static final class Definition {
        private final LayerDefinition layer;
        private final Map<String, List<Surface>> faces;

        private final Axes axes;
        private final Map<String,String> paths;
        public boolean hasPath(String path) { return paths.containsValue(path); }
        private Definition(LayerDefinition layer, Map<String, List<Surface>> faces, Axes axes,Map<String,String> paths) {
            this.paths=paths;
            this.axes = axes;
            this.layer = layer;
            this.faces = faces;
        }

        public LayerDefinition layer() { return layer; }
        public BedrockGeoRig bake() { return new BedrockGeoRig(layer.bakeRoot(), faces, axes,paths); }
    }

    static final List<String> FACES=List.of("up", "down", "east", "north", "west", "south");
    record Surface(Face[] faces, float inflate, boolean hidden, String key) {}
    record Face(float u, float v, float du, float dv, boolean mirror) {}
    private record Part(PartDefinition part, String path, Vec pivot) {}
    private record Vec(float x, float y, float z) {
        static final Vec ZERO = new Vec(0, 0, 0);

        PartPose pose(Vec parent, Vec rot) {
            float rad = (float) Math.PI / 180;
            return PartPose.offsetAndRotation(parent.x-x, parent.y-y, z-parent.z,
                    -rot.x*rad, -rot.y*rad, rot.z*rad);
        }
    }

    private static float number(JsonObject obj, String key, float fallback) {
        return obj.has(key) ? obj.get(key).getAsFloat() : fallback;
    }

    private static Vec vec(JsonObject obj, String key) {
        if (!obj.has(key)) return Vec.ZERO;
        JsonArray a = obj.getAsJsonArray(key);
        return new Vec(at(a,0), at(a,1), at(a,2));
    }

    private static float at(JsonArray values, int i) {
        float f = values.get(i).getAsFloat();
        if (!Float.isFinite(f)) throw new IllegalArgumentException("Non-finite coordinate");
        return f;
    }

    private static final class Builder {
        // ModelPart.Cube.compile order after flipping X and Y into vanilla space.
        final int width, height;
        final MeshDefinition mesh = new MeshDefinition();
        final Map<String, JsonObject> bones = new LinkedHashMap<>();
        final Map<String, Part> built = new HashMap<>();
        final Map<JsonObject,String> keys=new IdentityHashMap<>();
        final Set<String> pending = new HashSet<>();
        final Map<String, List<Surface>> faces = new HashMap<>();

        final Axes axes;
        Vec rotation(JsonObject element) {
            Vec r=vec(element,"rotation");
            return new Vec(r.x*axes.x,r.y*axes.y,r.z*axes.z);
        }
        Builder(int width, int height, Axes axes) {
            this.axes=axes;
            this.width = width;
            this.height = height;
        }

        Part build(String name) {
            if (built.containsKey(name)) return built.get(name);
            JsonObject b = bones.get(name);
            if (b == null || !pending.add(name)) throw new IllegalArgumentException("Missing or cyclic parent " + name);
            Part parent = b.has("parent") ? build(b.get("parent").getAsString())
                    : new Part(mesh.getRoot(), "", new Vec(0,24,0));
            Vec pivot = vec(b,"pivot");
            String path = parent.path + "/" + name;
            CubeListBuilder boxes = CubeListBuilder.create();
            List<JsonObject> rotated = new ArrayList<>();
            int ordinal=0;
            if (b.has("cubes")) for (JsonElement e : b.getAsJsonArray("cubes")) {
                JsonObject cube = e.getAsJsonObject();
                keys.put(cube,name+"/"+ordinal++);
                if (cube.has("rotation")) rotated.add(cube);
                else add(boxes, path, pivot, b, cube);
            }
            PartDefinition def = parent.part.addOrReplaceChild(name, boxes, pivot.pose(parent.pivot, rotation(b)));
            int i = 0;
            for (JsonObject cube : rotated) {
                String child;
                do child = "$cube" + i++; while (bones.containsKey(child));
                Vec center = cube.has("pivot") ? vec(cube,"pivot") : pivot;
                CubeListBuilder one = CubeListBuilder.create();
                add(one, path+"/"+child, center, b, cube);
                def.addOrReplaceChild(child, one, center.pose(pivot, rotation(cube)));
            }
            Part result = new Part(def, path, pivot);
            built.put(name, result);
            pending.remove(name);
            return result;
        }

        void add(CubeListBuilder boxes, String path, Vec pivot, JsonObject bone, JsonObject cube) {
            Vec o = vec(cube,"origin"), s = vec(cube,"size");
            if (s.x < 0 || s.y < 0 || s.z < 0) throw new IllegalArgumentException("Negative size in "+path);
            float inflate = number(cube,"inflate",number(bone,"inflate",0));
            boolean mirror = cube.has("mirror") ? cube.get("mirror").getAsBoolean()
                    : bone.has("mirror") && bone.get("mirror").getAsBoolean();
            JsonElement uv = cube.get("uv");
            JsonArray box = uv.isJsonArray() ? uv.getAsJsonArray() : null;
            boxes.texOffs(box == null ? 0 : (int)at(box,0), box == null ? 0 : (int)at(box,1))
                    .mirror(mirror).addBox(pivot.x-o.x-s.x, pivot.y-o.y-s.y, o.z-pivot.z,
                            s.x,s.y,s.z,new CubeDeformation(inflate));
            Face[] table = new Face[6];
            if (box != null) {
                // Bedrock uses integral texel spans even for fractional model dimensions.
                float x = (int)s.x, y = (int)s.y, z = (int)s.z, u = at(box,0), v = at(box,1);
                if (x*z != 0) {
                    table[0] = face(u+z,v,x,z,mirror);
                    table[1] = face(u+z+x,v+z,x,-z,mirror);
                }
                if (y*z != 0) {
                    table[2] = face(u,v+z,z,y,mirror);
                    table[4] = face(u+z+x,v+z,z,y,mirror);
                }
                if (x*y != 0) {
                    table[3] = face(u+z,v+z,x,y,mirror);
                    table[5] = face(u+2*z+x,v+z,x,y,mirror);
                }
            } else {
                for (int i = 0; i < 6; i++) {
                    JsonObject f = uv.getAsJsonObject().getAsJsonObject(FACES.get(i));
                    if (f == null) continue;
                    JsonArray start = f.getAsJsonArray("uv"), size = f.getAsJsonArray("uv_size");
                    float du = size != null ? at(size,0) : i == 2 || i == 4 ? s.z : s.x;
                    float dv = size != null ? at(size,1) : i < 2 ? s.z : s.y;
                    table[i] = face(at(start,0),at(start,1),du,dv,mirror);
                }
            }
            faces.computeIfAbsent(path, k -> new ArrayList<>()).add(new Surface(table,inflate,
                    bone.has("neverRender") && bone.get("neverRender").getAsBoolean(),keys.get(cube)));
        }

        Face face(float u, float v, float du, float dv, boolean mirror) {
            if (Math.min(u,u+du) < -.001f || Math.min(v,v+dv) < -.001f
                    || Math.max(u,u+du) > width+.001f || Math.max(v,v+dv) > height+.001f)
                throw new IllegalArgumentException("UV outside "+width+"x"+height+" at "+u+","+v+" size "+du+","+dv);
            return new Face(u/width,v/height,du/width,dv/height,mirror);
        }
    }
}
