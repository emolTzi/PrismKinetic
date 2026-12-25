package io.github.emoltzi.prismkinetic.client.vfx;

import java.nio.ByteBuffer;
import static org.lwjgl.system.MemoryUtil.*;
import static org.lwjgl.opengl.GL33C.*;

/** Orphan on upload, replay the same VBO. The CPU slab grows only when the quality tier changes. */
final class StreamBuffer implements AutoCloseable {
    static final int STRIDE=16*Float.BYTES, INSTANCE=12*Float.BYTES;
    private final int vao=GpuLifetime.array(),buffer=GpuLifetime.buffer(),stride;
    private final boolean separateBinding=org.lwjgl.opengl.GL.getCapabilities().OpenGL43;
    private final boolean dsa=org.lwjgl.opengl.GL.getCapabilities().OpenGL45;
    private ByteBuffer bytes;
    private int count;
    StreamBuffer(int capacity,boolean instances) {
        stride=instances?INSTANCE:STRIDE;
        try {
            bytes=memAlloc(capacity*stride);GpuLifetime.slab(bytes.capacity());
            glBindVertexArray(vao);glBindBuffer(GL_ARRAY_BUFFER,buffer);
            int[] sizes=instances?new int[]{4,4,4}:new int[]{3,3,4,3,3};
            if(separateBinding) {
                org.lwjgl.opengl.GL43C.glBindVertexBuffer(0,buffer,0L,stride);
                if(instances) org.lwjgl.opengl.GL43C.glVertexBindingDivisor(0,1);
            }
            int offset=0;
            for(int i=0;i<sizes.length;i++) {
                glEnableVertexAttribArray(i);
                if(separateBinding) {
                    org.lwjgl.opengl.GL43C.glVertexAttribFormat(i,sizes[i],GL_FLOAT,false,offset*4);
                    org.lwjgl.opengl.GL43C.glVertexAttribBinding(i,0);
                } else {
                    glVertexAttribPointer(i,sizes[i],GL_FLOAT,false,stride,(long)offset*4);
                    if(instances) glVertexAttribDivisor(i,1);
                }
                offset+=sizes[i];
            }
        } catch(RuntimeException | Error failure) {
            abandon();GpuLifetime.releaseArray(vao);GpuLifetime.releaseBuffer(buffer);throw failure;
        }
    }
    void clear() { bytes.clear();count=0; }
    boolean room(int n) { return n>=0 && n<=bytes.remaining()/stride; }
    int count() { return count; }
    private void rgb(int color) { bytes.putFloat(((color>>16)&255)/255f).putFloat(((color>>8)&255)/255f).putFloat((color&255)/255f); }
    void vertex(float x,float y,float z,float nx,float ny,float nz,int color,float alpha,float u,float v,int mode,int second) {
        bytes.putFloat(x).putFloat(y).putFloat(z).putFloat(nx).putFloat(ny).putFloat(nz);
        rgb(color);bytes.putFloat(alpha).putFloat(u).putFloat(v).putFloat(mode);rgb(second);count++;
    }
    void instance(float x,float y,float z,float size,float spin,int color,float u0,float v0,float u1,float v1) {
        bytes.putFloat(x).putFloat(y).putFloat(z).putFloat(size).putFloat(u0).putFloat(v0).putFloat(u1).putFloat(v1);
        rgb(color);bytes.putFloat(spin);count++;
    }
    void upload(FrameBudget ledger) {
        if(count==0) return;
        if(dsa) org.lwjgl.opengl.GL45C.glNamedBufferData(buffer,bytes.flip(),GL_STREAM_DRAW);
        else {
            glBindBuffer(GL_ARRAY_BUFFER,buffer);
            glBufferData(GL_ARRAY_BUFFER,bytes.flip(),GL_STREAM_DRAW);
        }
        ledger.upload((long)count*stride);
    }
    void draw() {
        glBindVertexArray(vao);
        if(stride==INSTANCE) glDrawArraysInstanced(GL_TRIANGLES,0,36,count);
        else glDrawArrays(GL_TRIANGLES,0,count);
    }
    void abandon() {
        if(bytes!=null) { GpuLifetime.slab(-bytes.capacity());memFree(bytes);bytes=null; }
    }
    @Override public void close() {
        if(bytes!=null) { abandon();GpuLifetime.releaseArray(vao);GpuLifetime.releaseBuffer(buffer); }
    }
}
