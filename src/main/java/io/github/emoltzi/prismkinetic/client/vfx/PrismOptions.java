package io.github.emoltzi.prismkinetic.client.vfx;

import java.nio.file.*;
import java.io.*;
import java.util.*;

/** Local only. JVM flags override the saved client file for smoke and fallback runs. */
public record PrismOptions(String quality,boolean safe,boolean bloom,boolean distortion,boolean lights,
                           boolean diagnostics,boolean impact,boolean enabled) {
    public static PrismOptions load(Path file) {
        Properties properties=new Properties();
        try {
            if(Files.isRegularFile(file)) {
                try(var input=Files.newBufferedReader(file)) { properties.load(input); }
            } else {
                Files.createDirectories(file.getParent());
                Files.writeString(file,"# PrismKinetic Prism. quality = auto | safe | standard | flagship\n"+
                        "quality=auto\nsafeMode=false\nbloom=true\ndistortion=true\nlights=true\n"+
                        "diagnostics=false\nimpact=true\nenabled=true\n",StandardOpenOption.CREATE_NEW);
            }
        } catch(IOException | IllegalArgumentException ex) {
            com.mojang.logging.LogUtils.getLogger().warn("Prism client options unavailable",ex);
        }
        String q=System.getProperty("prismkinetic.prism.quality",properties.getProperty("quality","auto")).trim().toLowerCase(Locale.ROOT);
        if(!Set.of("auto","standard","flagship","safe").contains(q)) q="safe";
        return new PrismOptions(q,flag(properties,"safeMode",false),flag(properties,"bloom",true),
                flag(properties,"distortion",true),flag(properties,"lights",true),flag(properties,"diagnostics",false),
                flag(properties,"impact",true),flag(properties,"enabled",true));
    }
    private static boolean flag(Properties props,String name,boolean defaultValue) {
        return Boolean.parseBoolean(System.getProperty("prismkinetic.prism."+name,props.getProperty(name,""+defaultValue)).trim());
    }
}
