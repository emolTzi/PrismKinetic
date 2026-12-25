package io.github.emoltzi.prismkinetic.client.vfx;

import static java.lang.Math.*;

/** Reusable conservative rectangle in normalized viewport coordinates. Near-plane crossings charge a full screen. */
public final class ProjectedArea {
    private double minX,minY,maxX,maxY;
    private boolean visible,behind;
    public ProjectedArea reset() {
        minX=minY=1;maxX=maxY=0;visible=behind=false;return this;
    }
    public void corner(double x,double y,double w) {
        if(!Double.isFinite(x+y+w) || w<=.04) { behind=true;return; }
        visible=true;
        double px=Math.clamp(.5+.5*x/w,0,1),py=Math.clamp(.5+.5*y/w,0,1);
        minX=min(minX,px);minY=min(minY,py);
        maxX=max(maxX,px);maxY=max(maxY,py);
    }
    public double screens() {
        if(!visible) return 0;
        return behind?1:max(0,maxX-minX)*max(0,maxY-minY);
    }
    public boolean charge(FrameBudget budget) {
        double area=screens();
        return area>0 && budget.decoration(area);
    }
}
