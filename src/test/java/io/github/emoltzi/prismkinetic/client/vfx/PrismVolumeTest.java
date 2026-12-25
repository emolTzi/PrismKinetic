package io.github.emoltzi.prismkinetic.client.vfx;

import org.junit.jupiter.api.Test;
import java.util.*;
import static java.lang.Math.*;
import static org.junit.jupiter.api.Assertions.*;

class PrismVolumeTest {
    private record V(float x,float y,float z,float nx,float ny,float nz,float u,float v) {}
    private static List<V> collect(VolumeMesh mesh,double dx,double dy,double dz,double r,int n,boolean sphere) {
        var vertices=new ArrayList<V>();
        mesh.emit((x,y,z,nx,ny,nz,u,t)->vertices.add(new V(x,y,z,nx,ny,nz,u,t)),
                .25,-.5,-3,dx,dy,dz,r,n,sphere);
        return vertices;
    }
    @Test void impactGridKeepsDesktopDetailAndBoundsTheMeasuredMobileRenderer() {
        String mobile="Intel(R) RaptorLake-S Mobile Graphics Controller";
        assertEquals(12,ImpactWindow.divisor(1920,1080,mobile));
        assertEquals(5,ImpactWindow.divisor(1920,1080,"NVIDIA GeForce RTX 5060 Laptop GPU"));
        assertEquals(5,ImpactWindow.divisor(1920,1080,"Intel(R) Arc(TM) A770 Graphics"));
        assertEquals(5,ImpactWindow.divisor(1920,1080,null));
        assertEquals(1,ImpactWindow.divisor(144,96,mobile));
        assertEquals(24,ImpactWindow.divisor(2160,3840,mobile));
        assertThrows(IllegalArgumentException.class,()->ImpactWindow.divisor(0,1080,mobile));
    }
    @Test void chordErrorIsBoundedUntilTheOriginalCap() {
        for(int cap:new int[]{36,48,64}) {
            int previous=0;
            for(double r=.001;r<4096;r*=1.013) {
                int n=VolumeMesh.slices(r,cap);
                assertTrue(n>=16 && n<=cap && n%4==0 && n>=previous);
                if(n<cap) assertTrue(r*(1-cos(PI/n))<=.60000001);
                previous=n;
            }
            assertEquals(cap,previous);
            assertEquals(cap,VolumeMesh.slices(Double.NaN,cap));
            assertEquals(cap,VolumeMesh.slices(Double.POSITIVE_INFINITY,cap));
        }
        assertEquals(16,VolumeMesh.slices(0,48));
        assertTrue(VolumeMesh.slices(32,48)<48);
        assertThrows(IllegalArgumentException.class,()->VolumeMesh.slices(2,45));
    }
    @Test void nearPlaneAndOffAxisViewsUseConservativeBounds() {
        double r=.36,w=7,f=864;
        assertEquals(r*f/(w-r),VolumeMesh.projected(r,w,f,0,0),1e-10);
        double bound=VolumeMesh.projected(r,w,f,1350,-720);
        assertTrue(bound>VolumeMesh.projected(r,w,f,0,0));
        for(int pitch=-90;pitch<=90;pitch+=3) for(int yaw=0;yaw<360;yaw+=5) {
            double a=toRadians(yaw),b=toRadians(pitch);
            double depth=w+r*sin(b);
            double dx=(1350+f*r*cos(b)*cos(a))/depth-1350/w;
            double dy=(-720+f*r*cos(b)*sin(a))/depth+720/w;
            assertTrue(hypot(dx,dy)<=bound+1e-10);
        }
        assertEquals(48,VolumeMesh.slices(VolumeMesh.projected(1,.2,864,0,0),48));
        assertEquals(48,VolumeMesh.slices(VolumeMesh.projected(1,Double.NaN,864,0,0),48));
    }
    @Test void completeQuadsCloseAtBothPolesAndTheUvSeam() {
        var mesh=new VolumeMesh();
        for(boolean sphere:new boolean[]{false,true}) for(int n=16;n<=(sphere?36:48);n+=4) {
            var vertices=collect(mesh,0,sphere?0:2,0,.25,n,sphere);
            assertEquals(4*VolumeMesh.faces(n,sphere),vertices.size());
            assertEquals(-.75,vertices.getFirst().y,1e-6);
            assertEquals(sphere?-.25:1.75,vertices.getLast().y,1e-6);
            for(int base=0;base<vertices.size();base+=4*n) {
                var a=vertices.get(base);
                var b=vertices.get(base+4*n-3);
                assertEquals(a.x,b.x,0);assertEquals(a.y,b.y,0);assertEquals(a.z,b.z,0);
                assertEquals(a.nx,b.nx,0);assertEquals(a.ny,b.ny,0);assertEquals(a.nz,b.nz,0);
                assertEquals(1,b.u-a.u,0);
                assertEquals(a.v,b.v,0);
            }
            assertEquals(sphere?0:8L*n,vertices.stream().filter(p->p.u>=2).count());
        }
        assertEquals(36*20,VolumeMesh.faces(36,true));
        assertEquals(48*15,VolumeMesh.faces(48,false));
        assertThrows(IllegalArgumentException.class,()->VolumeMesh.faces(52,false));
        assertThrows(IllegalArgumentException.class,()->collect(mesh,0,0,0,.4,24,false));
    }
    @Test void normalsStayUnitLengthAndReachExactlyOneRadius() {
        var mesh=new VolumeMesh();
        for(double[] v:new double[][]{{0,0,0},{1,0,0},{0,1,0},{0,-1,0},{1,6,-2},{-3,1,-2},{.004,0,0}}) {
            double dx=v[0],dy=v[1],dz=v[2],len2=dx*dx+dy*dy+dz*dz;
            var vertices=collect(mesh,dx,dy,dz,.38,24,len2==0);
            for(var p:vertices) {
                assertEquals(1,p.nx*p.nx+p.ny*p.ny+p.nz*p.nz,2e-6);
                double x=p.x-.25,y=p.y+.5,z=p.z+3;
                double t=len2==0?0:clamp((x*dx+y*dy+z*dz)/len2,0,1);
                assertEquals(.38*p.nx,x-t*dx,2e-6);
                assertEquals(.38*p.ny,y-t*dy,2e-6);
                assertEquals(.38*p.nz,z-t*dz,2e-6);
                assertTrue(Float.isFinite(p.u+p.v) && p.u>=0 && p.u<=3);
            }
        }
    }
}
