package io.github.emoltzi.prismkinetic.client.geo;

import com.google.gson.*;
import java.io.*;
import java.util.*;
import java.util.function.DoubleUnaryOperator;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

/** Immutable shared clips. Times are seconds and rotations are Bedrock degrees. */
public final class BedrockAnimationLoader {
    private BedrockAnimationLoader() {}

    public enum Loop { ONCE, LOOP, HOLD }
    public record AnimationClip(String name, float length, Loop loop, Map<String, Bone> bones) {
        public AnimationClip { bones = Map.copyOf(bones); }
    }
    public record Bone(Track rotation, Track position, Track scale) {}
    public record Vec(float x, float y, float z) {}

    record VectorExpr(DoubleUnaryOperator x, DoubleUnaryOperator y, DoubleUnaryOperator z, float fallback) {
        Vec at(float time) {
            return new Vec(value(x,time), value(y,time), value(z,time));
        }
        private float value(DoubleUnaryOperator expr, float t) {
            float result = (float)expr.applyAsDouble(t);
            return Float.isFinite(result) ? result : fallback;
        }
    }
    record Frame(float time, VectorExpr pre, VectorExpr post, String mode) {}
    public static final class Track {
        final List<Frame> frames;
        private Track(Collection<Frame> frames) { this.frames = List.copyOf(frames); }
        private float end() { return frames.getLast().time(); }
    }

    public static Map<String, AnimationClip> load(ResourceManager resources, ResourceLocation file) throws IOException {
        try (Reader reader = resources.openAsReader(file)) { return parse(reader); }
    }

    public static Map<String, AnimationClip> parse(Reader reader) {
        return parse(JsonParser.parseReader(reader).getAsJsonObject());
    }

    public static Map<String, AnimationClip> parse(JsonObject document) {
        Map<String, AnimationClip> clips = new LinkedHashMap<>();
        document.getAsJsonObject("animations").entrySet().forEach(entry -> {
            JsonObject data = entry.getValue().getAsJsonObject();
            Map<String, Bone> bones = new LinkedHashMap<>();
            float end = 0;
            if (data.has("bones")) for (var item : data.getAsJsonObject("bones").entrySet()) {
                JsonObject b = item.getValue().getAsJsonObject();
                Bone bone = new Bone(track(b.get("rotation"),0), track(b.get("position"),0), track(b.get("scale"),1));
                bones.put(item.getKey(), bone);
                for (Track track : new Track[]{bone.rotation, bone.position, bone.scale})
                    if (track != null) end = Math.max(end, track.end());
            }
            float length = data.has("animation_length") ? data.get("animation_length").getAsFloat() : end;
            Loop loop = switch (string(data,"loop")) {
                case "true" -> Loop.LOOP;
                case "hold_on_last_frame" -> Loop.HOLD;
                default -> Loop.ONCE;
            };
            clips.put(entry.getKey(), new AnimationClip(entry.getKey(), length, loop, bones));
        });
        return Collections.unmodifiableMap(clips);
    }

    private static String string(JsonObject object, String key) {
        return object.has(key) ? object.get(key).getAsString() : "";
    }

    private static Track track(JsonElement value, float fallback) {
        if (value == null || value.isJsonNull()) return null;
        if (value.isJsonObject()) {
            JsonObject o = value.getAsJsonObject();
            if (!o.has("vector") && !o.has("pre") && !o.has("post")) {
                var sorted = new TreeMap<Float, Frame>();
                for (var entry : o.entrySet()) {
                    float time = Float.parseFloat(entry.getKey());
                    sorted.put(time, frame(time, entry.getValue(), fallback));
                }
                return sorted.isEmpty() ? null : new Track(sorted.values());
            }
        }
        return new Track(List.of(frame(0, value, fallback)));
    }

    private static Frame frame(float time, JsonElement value, float fallback) {
        JsonObject o = value.isJsonObject() ? value.getAsJsonObject() : null;
        JsonElement post = o == null ? value : o.has("post") ? o.get("post")
                : o.has("vector") ? o.get("vector") : o.get("pre");
        VectorExpr outgoing = vector(post, fallback);
        VectorExpr incoming = o != null && o.has("pre") ? vector(o.get("pre"),fallback) : outgoing;
        String mode = o == null ? "" : string(o, o.has("lerp_mode") ? "lerp_mode" : "easing");
        return new Frame(time, incoming, outgoing, mode);
    }

    private static VectorExpr vector(JsonElement v, float fallback) {
        if (v.isJsonObject()) v = v.getAsJsonObject().get("vector");
        if (!v.isJsonArray()) {
            var scalar = expression(v, fallback);
            return new VectorExpr(scalar, scalar, scalar, fallback);
        }
        JsonArray a = v.getAsJsonArray();
        return new VectorExpr(expression(a.get(0),fallback), expression(a.get(1),fallback),
                expression(a.get(2),fallback), fallback);
    }

    private static DoubleUnaryOperator expression(JsonElement value, float fallback) {
        try {
            if (value.getAsJsonPrimitive().isNumber()) {
                double constant = value.getAsDouble();
                return t -> constant;
            }
            MathParser parser = new MathParser(value.getAsString());
            var result = parser.sum();
            if (parser.index == parser.source.length()) return result;
        } catch (IllegalArgumentException ignored) {
            // Unsupported Molang leaves only this component at its neutral value.
        }
        return t -> fallback;
    }

    /** Compile a small arithmetic subset once; no scripting runtime or external query state. */
    private static final class MathParser {
        final String source;
        int index;
        MathParser(String source) { this.source = source.toLowerCase(Locale.ROOT).replaceAll("\\s+", ""); }

        boolean take(String token) {
            if (!source.startsWith(token, index)) return false;
            index += token.length();
            return true;
        }

        DoubleUnaryOperator sum() {
            var result = product();
            while (take("+") || take("-")) {
                double sign = source.charAt(index-1) == '+' ? 1 : -1;
                var left = result;
                var right = product();
                result = t -> left.applyAsDouble(t) + sign * right.applyAsDouble(t);
            }
            return result;
        }

        DoubleUnaryOperator product() {
            var result = atom();
            while (take("*") || take("/")) {
                boolean multiply = source.charAt(index-1) == '*';
                var left = result;
                var right = atom();
                result = multiply ? t -> left.applyAsDouble(t) * right.applyAsDouble(t)
                        : t -> left.applyAsDouble(t) / right.applyAsDouble(t);
            }
            return result;
        }

        DoubleUnaryOperator atom() {
            if (take("-")) { var value = atom(); return t -> -value.applyAsDouble(t); }
            if (take("+")) return atom();
            if (take("query.anim_time") || take("q.anim_time")) return t -> t;
            boolean sin = take("math.sin");
            boolean cos = !sin && take("math.cos");
            if (take("(")) {
                var arg = sum();
                if (!take(")")) throw new IllegalArgumentException();
                if (sin) return t -> Math.sin(Math.toRadians(arg.applyAsDouble(t)));
                if (cos) return t -> Math.cos(Math.toRadians(arg.applyAsDouble(t)));
                return arg;
            }
            if (sin || cos) throw new IllegalArgumentException();
            int start = index;
            while (index < source.length() && "0123456789.".indexOf(source.charAt(index)) >= 0) index++;
            double number = Double.parseDouble(source.substring(start,index));
            return t -> number;
        }
    }
}
