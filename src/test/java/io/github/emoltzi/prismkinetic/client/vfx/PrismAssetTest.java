package io.github.emoltzi.prismkinetic.client.vfx;

import io.github.emoltzi.prismkinetic.client.geo.BedrockGeoLoader;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PrismAssetTest {
    static final Path ROOT=Path.of("src/main/resources/assets/prismkinetic");
    private EffectAsset parse(String json) throws IOException {
        try(var reader=Files.newBufferedReader(ROOT.resolve("geo/demo_fighter.geo.json"))) {
            var model=BedrockGeoLoader.parse(reader);
            return EffectAsset.read(new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)),
                    (id,path)->id.equals("demo_fighter") && model.hasPath(path));
        }
    }
    @Test void validatesSocketAndImmutableIndex() throws IOException {
        var asset=parse(Files.readString(ROOT.resolve("vfx/demo.json")));
        var index=AssetLibrary.index(Map.of(asset.id(),asset));
        assertSame(asset,index.weapons().get("prismkinetic:demo_fighter"));
        assertThrows(IOException.class,()->AssetLibrary.index(Map.of("a",asset,"b",asset)));
        assertThrows(UnsupportedOperationException.class,()->index.effects().clear());
    }
    @Test void invalidSchemaNumbersCostsAndFallbacksAreRejected() throws IOException {
        var json=Files.readString(ROOT.resolve("vfx/demo.json"));
        var track=parse(json).first(EffectAsset.Type.SPARK);
        assertEquals(track.seed(57),parse(json).first(EffectAsset.Type.SPARK).seed(57));
        assertNotEquals(track.seed(57),track.seed(58));
        for(String bad:List.of(json.replace("\"schema\": 1","\"schema\": 2"),json.replace("130","NaN"),
                json.replace("130","1e308"),json.replace("130","130.5"),json.replace("\"cut\"","\"ring\""),
                json.replace("authored_arc","cut"),json.replace("moon_edge","../evil.glsl"),
                json.replace("swing","confirmed_hit"),json.replace("[0, 240]","[250, 240]"),
                json.replace("[8, 24, 40]","[129, 24, 40]"),json.replace("point_light","script"),
                json.replace("tailMs","execute"),json.replace("\"schema\": 1","\"schema\": 1, \"schema\": 1"),
                json+" {}",json+" ".repeat(65537))) {
            assertNotEquals(json,bad);assertThrows(Exception.class,()->parse(bad));
        }
        assertThrows(IllegalArgumentException.class,()->EffectAsset.read(new ByteArrayInputStream(
                json.getBytes(StandardCharsets.UTF_8)),(m,p)->false));
    }
    @Test void shaderIncludesStayInsidePackagedVocabulary() {
        for(int version:new int[]{330,430}) for(String file:List.of("screen.vert","chip.vert","effect.vert",
                "chip.frag","effect.frag","down.frag","up.frag","combine.frag","impact.frag","heat.frag",
                "probe.frag","ripple.frag","stage_light.frag")) {
            String src=ShaderSource.read(file,version);
            assertTrue(src.startsWith("#version "+version+" core"));assertFalse(src.contains("#include"));
            assertTrue(src.contains("void main()"));
        }
        assertThrows(IllegalArgumentException.class,()->ShaderSource.read("../frame.glsl",330));
        assertThrows(IllegalArgumentException.class,()->ShaderSource.read("frame.glsl",450));
    }

    @Test void externalNamespaceAndDuplicateRegistration() throws IOException {
        String json=Files.readString(ROOT.resolve("vfx/demo.json")).replace("prismkinetic:demo","example:slash");
        var bytes=json.getBytes(StandardCharsets.UTF_8);
        AssetLibrary.register(new ByteArrayInputStream(bytes),(model,path)->path.endsWith("/right_socket"));
        var original=AssetLibrary.get("example:slash");
        assertNotNull(original);
        assertSame(original,AssetLibrary.weapon("example:demo_fighter"));
        assertThrows(IOException.class,()->AssetLibrary.register(new ByteArrayInputStream(bytes),(m,p)->true));
        assertSame(original,AssetLibrary.get("example:slash"));
    }
}
