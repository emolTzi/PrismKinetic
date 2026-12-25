package io.github.emoltzi.prismkinetic.client.geo;

import io.github.emoltzi.prismkinetic.client.geo.BedrockAnimationLoader.*;
import java.util.*;

/** Stateless playback. Missing channels stay null so overlays preserve the underlying pose. */
public final class BedrockAnimationPlayer {
    private BedrockAnimationPlayer() {}

    public record Transform(Vec rotation, Vec position, Vec scale) {}
    @FunctionalInterface public interface Sink { void accept(String name, Vec rotation, Vec position, Vec scale); }

    /** One stride per full revolution, independent of the source library's tempo. */
    static float cycleTime(AnimationClip clip,float radians) {
        double turns=radians/(2*Math.PI);
        return (float)((turns-Math.floor(turns))*clip.length());
    }

    public static Map<String, Transform> sample(AnimationClip clip, float seconds) {
        Map<String, Transform> pose = new LinkedHashMap<>();
        sample(clip, seconds, (name,r,p,s) -> pose.put(name,new Transform(r,p,s)));
        return pose;
    }

    public static void sample(AnimationClip clip, float seconds, Sink sink) {
        float t = Math.max(0,seconds);
        if (clip.length() > 0) {
            if (clip.loop() == Loop.LOOP) t %= clip.length();
            else if (clip.loop() == Loop.ONCE && t > clip.length()) return;
            else t = Math.min(t,clip.length());
        }
        for (var entry : clip.bones().entrySet()) {
            Bone b = entry.getValue();
            sink.accept(entry.getKey(), at(b.rotation(),t), at(b.position(),t), at(b.scale(),t));
        }
    }

    private static Vec at(Track track, float t) {
        if (track == null) return null;
        List<Frame> frames = track.frames;
        int lo = 0, hi = frames.size();
        while (lo < hi) {
            int mid = (lo+hi) >>> 1;
            if (frames.get(mid).time() <= t) lo = mid+1;
            else hi = mid;
        }
        if (lo == 0) return frames.getFirst().pre().at(t);
        Frame a = frames.get(lo-1);
        Vec from = a.post().at(t);
        if (lo == frames.size() || t == a.time() || a.mode().equals("step")) return from;
        Frame b = frames.get(lo);
        Vec to = b.pre().at(t);
        float u = (t-a.time())/(b.time()-a.time());
        if (a.mode().equals("catmullrom") || b.mode().equals("catmullrom")) {
            Vec prev = lo > 1 ? frames.get(lo-2).post().at(t) : from;
            Vec next = lo+1 < frames.size() ? frames.get(lo+1).pre().at(t) : to;
            return new Vec(cubic(prev.x(),from.x(),to.x(),next.x(),u),
                    cubic(prev.y(),from.y(),to.y(),next.y(),u), cubic(prev.z(),from.z(),to.z(),next.z(),u));
        }
        u = ease(b.mode(),u);
        return new Vec(from.x()+(to.x()-from.x())*u, from.y()+(to.y()-from.y())*u,
                from.z()+(to.z()-from.z())*u);
    }

    private static float cubic(float a,float b,float c,float d,float t) {
        return b + .5f*t*((c-a)+t*((2*a-5*b+4*c-d)+t*(3*(b-c)+d-a)));
    }

    private static float ease(String mode, float u) {
        return (float)switch (mode) {
            case "easeInOutSine" -> .5-.5*Math.cos(Math.PI*u);
            case "easeInSine" -> 1-Math.cos(Math.PI*u/2);
            case "easeOutSine" -> Math.sin(Math.PI*u/2);
            case "easeInCubic" -> u*u*u;
            case "easeInQuad" -> u*u;
            case "easeOutQuad" -> u*(2-u);
            case "easeOutExpo" -> 1-Math.pow(2,-10*u);
            case "easeInQuint" -> u*u*u*u*u;
            default -> u;
        };
    }
}
