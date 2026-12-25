package io.github.emoltzi.prismkinetic.client.vfx;

import static java.lang.Math.*;

/**
 * A closed, analytic capsule with a continuous normal field. A sphere uses the same
 * two hemispheres without the axial strip. All input is already camera relative.
 * Scratch holds two rings, including the duplicated UV seam, and belongs to the render thread.
 */
public final class VolumeMesh {
    public interface Sink {
        void energy(float x,float y,float z,float nx,float ny,float nz,float u,float v);
    }
    private static final int STRIDE=8, MAX=48, ROW=(MAX+1)*STRIDE;
    private final float[] rows=new float[2*ROW];
    private static final double[][] COS=new double[65][],SIN=new double[65][];
    static {
        for(int n=16;n<=64;n+=4) {
            COS[n]=new double[n+1];SIN[n]=new double[n+1];
            for(int i=0;i<n;i++) {
                COS[n][i]=cos(TAU*i/n);SIN[n][i]=sin(TAU*i/n);
            }
            COS[n][n]=1;
        }
    }
    public static double cosine(int n,int i) { return COS[n][i]; }
    public static double sine(int n,int i) { return SIN[n][i]; }

    /** Project the enclosing ball, accounting for off-axis perspective and the nearer rim. */
    public static double projected(double radius,double w,double focal,double pixelX,double pixelY) {
        if(!(w>radius+.04 && radius>=0 && focal>0) || !Double.isFinite(w+focal+pixelX+pixelY))
            return Double.POSITIVE_INFINITY;
        return radius*sqrt(focal*focal+(pixelX*pixelX+pixelY*pixelY)/(w*w))/(w-radius);
    }

    /** Keep the chord error under 0.6 px up to the original near-camera subdivision cap. */
    public static int slices(double pixels,int cap) {
        if(cap<16 || cap>64 || (cap&3)!=0) throw new IllegalArgumentException("circle cap");
        if(!Double.isFinite(pixels) || pixels<0) return cap;
        if(pixels<=.6) return 16;
        double n=PI/acos(1-.6/pixels);
        return n>=cap?cap:max(16,4*(int)ceil(.25*n));
    }
    private static int bands(int n,boolean sphere) {
        return sphere?(n>=36?10:n/4):min(6,n/4);
    }
    public static int faces(int n,boolean sphere) {
        if(n<16 || n>(sphere?36:MAX) || (n&3)!=0) throw new IllegalArgumentException("volume slices");
        return n*(2*bands(n,sphere)+(sphere?0:3));
    }
    private void send(Sink out,int i) {
        out.energy(rows[i],rows[i+1],rows[i+2],rows[i+3],rows[i+4],rows[i+5],rows[i+6],rows[i+7]);
    }

    /** Emit exactly faces(n,sphere) complete quads. The two extra rings carry the
     * end-on Fresnel ramp in the integer part of U, leaving the pole UVs untouched. */
    public void emit(Sink out,double x,double y,double z,double dx,double dy,double dz,
                     double radius,int n,boolean sphere) {
        faces(n,sphere);
        double length=sphere?0:sqrt(dx*dx+dy*dy+dz*dz);
        if(!(radius>0 && (sphere || length>0)) || !Double.isFinite(x+y+z+length+radius))
            throw new IllegalArgumentException("volume dimensions");
        double ax=sphere?0:dx/length,ay=sphere?1:dy/length,az=sphere?0:dz/length;
        // The same handedness as tangent(axis) followed by u.cross(axis) in VfxMesh.
        boolean vertical=abs(ay)>.93;
        double ux=vertical?0:-az,uy=vertical?az:0,uz=vertical?-ay:ax;
        double inv=1/sqrt(ux*ux+uy*uy+uz*uz);
        ux*=inv;uy*=inv;uz*=inv;
        double vx=uy*az-uz*ay,vy=uz*ax-ux*az,vz=ux*ay-uy*ax;
        double extent=length/radius,ramp=min(1.26,extent*.48);
        int bands=bands(n,sphere),row=0;
        double[] circleX=COS[n],circleY=SIN[n];
        for(int j=-bands;j<=bands+3;j++) {
            if(sphere && j>0 && j<=3) continue;
            boolean tip=j>=3,wall=j==1 || j==2;
            double angle=(tip?j-3:min(0,j))*PI/(2*bands);
            double h=sin(angle),r=(j==-bands || j==bands+3)?0:cos(angle);
            double t=switch(j) { case 1->ramp; case 2->extent-ramp; default->(tip?extent:0)+h; };
            double at=wall?t*radius:tip?length:0;
            double px=x+ax*at,py=y+ay*at,pz=z+az*at;
            int prev=ROW-row;
            for(int i=0;i<=n;i++) {
                double a=circleX[i]*r,b=circleY[i]*r;
                double nx=ax*h+ux*a+vx*b,ny=ay*h+uy*a+vy*b,nz=az*h+uz*a+vz*b;
                int k=row+i*STRIDE;
                rows[k]=(float)(px+nx*radius);rows[k+1]=(float)(py+ny*radius);rows[k+2]=(float)(pz+nz*radius);
                rows[k+3]=(float)nx;rows[k+4]=(float)ny;rows[k+5]=(float)nz;
                rows[k+6]=(float)(i/(double)n+(wall?2:0));rows[k+7]=(float)t;
                if(i!=0 && j!=-bands) {
                    int lower=prev+i*STRIDE;
                    send(out,lower-STRIDE);send(out,lower);send(out,k);send(out,k-STRIDE);
                }
            }
            row=prev;
        }
    }
}
