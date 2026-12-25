package io.github.emoltzi.prismkinetic.client.vfx;

import org.lwjgl.opengl.GL;
import static org.lwjgl.opengl.GL33C.*;

/** Paired timestamps, never a blocking query or a nested TIME_ELAPSED target. */
public final class FrameTimer implements AutoCloseable {
    private final int[] queries=new int[16];
    private final long[] ids=new long[8];
    private int cursor,using=-1;
    private boolean supported,checked;
    private long cpu,frame,lastGpu=-1,lastFrame=-1;
    public void start(long frameId) {
        frame=frameId;using=-1;lastGpu=lastFrame=-1;
        if(!checked) {
            checked=true;
            supported=GL.getCapabilities().OpenGL33 && glGetQueryi(GL_TIMESTAMP,GL_QUERY_COUNTER_BITS)>=32;
            if(supported) glGenQueries(queries);
        }
        if(supported) {
            int i=cursor;
            if(ids[i]!=0 && glGetQueryObjecti(queries[i*2+1],GL_QUERY_RESULT_AVAILABLE)!=0) {
                lastGpu=glGetQueryObjectui64(queries[i*2+1],GL_QUERY_RESULT)-glGetQueryObjectui64(queries[i*2],GL_QUERY_RESULT);
                lastFrame=ids[i];ids[i]=0;
            }
            if(ids[i]==0) {
                using=i;glQueryCounter(queries[i*2],GL_TIMESTAMP);
                cursor=(cursor+1)&7;
            }
        }
        cpu=System.nanoTime();
    }
    public long end() {
        long elapsed=System.nanoTime()-cpu;
        if(using>=0) {
            glQueryCounter(queries[using*2+1],GL_TIMESTAMP);ids[using]=frame;using=-1;
        }
        return elapsed;
    }
    public boolean supported() { return supported; }
    public long gpu() { return lastGpu; }
    public long gpuFrame() { return lastFrame; }
    public void abandon() {
        checked=supported=false;cursor=0;using=-1;lastGpu=lastFrame=-1;
        java.util.Arrays.fill(queries,0);java.util.Arrays.fill(ids,0);
    }
    @Override public void close() { if(supported) glDeleteQueries(queries);abandon(); }
}
