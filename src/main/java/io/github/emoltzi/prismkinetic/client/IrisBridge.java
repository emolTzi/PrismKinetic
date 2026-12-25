package io.github.emoltzi.prismkinetic.client;

import net.neoforged.fml.ModList;
import io.github.emoltzi.prismkinetic.client.vfx.Capabilities.Pack;

final class IrisBridge {
    private static java.lang.invoke.MethodHandle irisPack;
    private static boolean irisInstalled;
    private static java.lang.invoke.MethodHandle shadow;
    static Pack packState() {
        if(!irisInstalled) return Pack.ABSENT;
        if(irisPack==null) return Pack.UNKNOWN;
        try { return (boolean)irisPack.invokeExact()?Pack.ON:Pack.OFF; }
        catch(Throwable failure) {
            irisPack=null;
            com.mojang.logging.LogUtils.getLogger().warn("Prism SAFE, Iris state unavailable",failure);
            return Pack.UNKNOWN;
        }
    }
    static boolean shadowPass() {
        if(shadow==null) return false;
        try { return (boolean)shadow.invokeExact(); }
        catch(Throwable failure) { shadow=null;irisPack=null;return false; }
    }
    static boolean activePack() { return packState().external(); }
    static void probe() {
        // Only the public API is optional. No injection into the shader pack or terrain pipeline.
        irisInstalled=ModList.get().isLoaded("iris");
        if(irisInstalled) {
            try {
                Class<?> api=Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                irisPack=java.lang.invoke.MethodHandles.publicLookup().unreflect(api.getMethod("isShaderPackInUse"))
                    .bindTo(api.getMethod("getInstance").invoke(null));
                try {
                    shadow=java.lang.invoke.MethodHandles.publicLookup().unreflect(api.getMethod("isRenderingShadowPass"))
                            .bindTo(api.getMethod("getInstance").invoke(null));
                } catch(NoSuchMethodException ignored) {}
            } catch(ReflectiveOperationException | LinkageError absent) {
                com.mojang.logging.LogUtils.getLogger().warn("Cannot query the Iris pack state",absent);
            }
        }
    }
}
