package io.github.emoltzi.prismkinetic.client.geo;

import com.google.gson.*;
import io.github.emoltzi.prismkinetic.client.geo.BedrockAnimationLoader.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BedrockAnimationTest {
    private static final Path RES = Path.of("src/main/resources");
    private static final Path ASSETS = RES.resolve("assets/prismkinetic");
    @Test void boundariesMolangAndBlending() throws Exception {
        var clips = BedrockAnimationLoader.parse(new StringReader("""
            {"format_version":"1.8.0","animations":{
              "hold":{"loop":"hold_on_last_frame","bones":{"RIGHT-arm":{
                "rotation":{"1":{"pre":[90,0,0],"post":[180,0,0]},"0":[0,0,0]},
                "position":[2,4,6],"scale":2}}},
              "repeat":{"loop":true,"animation_length":1,"bones":{"head":{
                "rotation":["2+math.sin(query.anim_time*360)*3","math.cos(q.anim_time*360)","query.other"]}}},
              "once":{"loop":false,"bones":{"head":{"position":{"0":[0,0,0],
                "1":{"vector":[8,0,0],"lerp_mode":"catmullrom"},"2":[24,0,0]}}}}
            }}
            """));
        var hold = clips.get("hold");
        var loop = BedrockAnimationPlayer.sample(clips.get("repeat"),1.25f).get("head").rotation();
        assertEquals(5,loop.x(),.0001);
        assertEquals(0,loop.y(),.0001);
        assertEquals(0,loop.z());
        assertEquals(180,BedrockAnimationPlayer.sample(hold,2).get("RIGHT-arm").rotation().x());
        assertEquals(3,BedrockAnimationPlayer.sample(clips.get("once"),.5f).get("head").position().x());
        assertTrue(BedrockAnimationPlayer.sample(clips.get("once"),2.1f).isEmpty());
        try (var reader = Files.newBufferedReader(ASSETS.resolve("geo/demo_fighter.geo.json"))) {
            var rig = BedrockGeoLoader.parse(reader).bake();
            var arm = rig.bone("right_arm");
            assertSame(arm,rig.bone("RIGHT-arm"));
            var bind = arm.getInitialPose();
            rig.applyClip(hold,.5f,.5f);
            assertEquals(bind.xRot-Math.PI/8,arm.xRot,.0001);
            assertEquals(bind.x-1,arm.x);
            assertEquals(bind.y-2,arm.y);
            assertEquals(bind.z+3,arm.z);
            assertEquals(1.5f,arm.xScale);
            rig.animate(0,0,0,0,0,0);
            assertEquals(1f,arm.xScale);
            assertEquals(bind.xRot,arm.xRot);
        }
    }
}
