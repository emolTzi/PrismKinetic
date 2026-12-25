package io.github.emoltzi.prismkinetic.client.vfx;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Includes refer only to packaged modules. Pack data can select a material, never shader source. */
public final class ShaderSource {
    private ShaderSource() {}
    public static String read(String name,int version) {
        if(version!=330 && version!=430) throw new IllegalArgumentException("version");
        StringBuilder out=new StringBuilder("#version "+version+" core\n");
        expand(name,new LinkedHashSet<>(),out);return out.toString();
    }
    private static void expand(String name,Set<String> stack,StringBuilder out) {
        if(!name.matches("[a-z_]+\\.(vert|frag|glsl)") || stack.size()>8 || !stack.add(name))
            throw new IllegalArgumentException("shader module "+name);
        try(var stream=ShaderSource.class.getResourceAsStream("/assets/prismkinetic/shaders/prism/"+name)) {
            if(stream==null) throw new FileNotFoundException(name);
            for(String line:new String(stream.readAllBytes(),StandardCharsets.UTF_8).split("\\R")) {
                if(line.startsWith("#include ")) expand(line.substring(9).trim(),stack,out);
                else out.append(line).append('\n');
            }
        } catch(IOException ex) { throw new UncheckedIOException(ex); }
        stack.remove(name);
    }
}
