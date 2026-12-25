package io.github.emoltzi.prismkinetic.client.vfx;

import static org.lwjgl.opengl.GL33C.*;

/** Counts only Prism's private OpenGL names. Host targets, host shaders and Veil stay with their owners. */
final class GpuLifetime {
    private GpuLifetime() {}
    private static int names,textures,targets,programs,buffers,arrays;
    private static long direct;
    static boolean check;
    static int texture() { int id=glGenTextures();if(id!=0) { textures++;names++; }return id; }
    static int framebuffer() { int id=glGenFramebuffers();if(id!=0) { targets++;names++; }return id; }
    static int program() { int id=glCreateProgram();if(id!=0) { programs++;names++; }return id; }
    static int buffer() { int id=glGenBuffers();if(id!=0) { buffers++;names++; }return id; }
    static int array() { int id=glGenVertexArrays();if(id!=0) { arrays++;names++; }return id; }
    static void slab(int bytes) { direct+=bytes; }
    static long bytes() { return direct; }
    static int names() { return names; }
    private static void gone(int id,boolean present) {
        names--;
        if(present) com.mojang.logging.LogUtils.getLogger().error("Prism GL lifetime leak for name {}",id);
    }
    static void releaseTexture(int id) {
        if(id==0) return;
        glDeleteTextures(id);textures--;gone(id,check && glIsTexture(id));
    }
    static void releaseFramebuffer(int id) {
        if(id==0) return;
        glDeleteFramebuffers(id);targets--;gone(id,check && glIsFramebuffer(id));
    }
    static void releaseProgram(int id) {
        if(id==0) return;
        glDeleteProgram(id);programs--;
        // A currently bound program is deleted on unbind. GL_DELETE_STATUS marks that legal case.
        gone(id,check && glIsProgram(id) && glGetProgrami(id,GL_DELETE_STATUS)!=GL_TRUE);
    }
    static void releaseBuffer(int id) {
        if(id==0) return;
        glDeleteBuffers(id);buffers--;gone(id,check && glIsBuffer(id));
    }
    static void releaseArray(int id) {
        if(id==0) return;
        glDeleteVertexArrays(id);arrays--;gone(id,check && glIsVertexArray(id));
    }
    static void lostContext() { names=textures=targets=programs=buffers=arrays=0;direct=0; }
    static void report(long generation,int before) {
        if(names!=0 || textures!=0 || targets!=0 || programs!=0 || buffers!=0 || arrays!=0 || direct!=0)
            com.mojang.logging.LogUtils.getLogger().error(
                    "Prism GL lifetime leak generation={} names={} programs={} buffers={} vao={} textures={} targets={} direct={}",
                    generation,names,programs,buffers,arrays,textures,targets,direct);
        if(check && before>0) com.mojang.logging.LogUtils.getLogger().info(
                "PRISM_RELEASE generation={} before={} after={} direct={}",generation,before,names,direct);
    }
}
