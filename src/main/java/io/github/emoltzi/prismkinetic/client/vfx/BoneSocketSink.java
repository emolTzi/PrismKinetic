package io.github.emoltzi.prismkinetic.client.vfx;

import java.util.UUID;

/** Values cross the adapter boundary by copy. Never retain a mutable rig or its stack. */
@FunctionalInterface
public interface BoneSocketSink {
    void publish(UUID actor,int entityId,String model,long action,String pair,
                 double x,double y,double z,double rootX,double rootY,double rootZ,
                 double tipX,double tipY,double tipZ,int rgb,int tailMs);
}
