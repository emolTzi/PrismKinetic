package io.github.emoltzi.prismkinetic.client;

import io.github.emoltzi.prismkinetic.client.vfx.*;
import net.neoforged.fml.ModList;
import java.util.*;

final class VeilBridge {
    interface Driver {
        int upload(List<LightPool.Intent> lights);
        void clear();
    }
    static final boolean INSTALLED=ModList.get().isLoaded("veil");
    private static Driver driver;
    private static boolean failed;
    static boolean failed() { return failed; }
    static void clear() {
        if(driver!=null) {
            try { driver.clear(); } catch(RuntimeException | LinkageError ignored) {}
            driver=null;
        }
    }
    static void submit(LightPool pool) {
        if(!Prism.enabled(Capabilities.Feature.LIGHT) || pool.size()==0) { clear(); return; }
        try {
            if(driver==null) driver=(Driver)Class.forName(VeilBridge.class.getPackageName()+".VeilDriver")
                    .getDeclaredConstructor().newInstance();
            var lights=new ArrayList<LightPool.Intent>(pool.size());
            for(int i=0;i<pool.size();i++) if(Prism.budget().light(false)) lights.add(pool.get(i));
            driver.upload(lights);
        } catch(ReflectiveOperationException | RuntimeException | LinkageError ex) {
            failed=true;
            clear();
            Prism.caps.fail(Capabilities.Feature.LIGHT,ex.toString());
            com.mojang.logging.LogUtils.getLogger().warn("Prism disabled optional point lights",ex);
        }
    }
}
