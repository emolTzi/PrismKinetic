package io.github.emoltzi.prismkinetic.client.vfx;

import static org.lwjgl.opengl.GL33C.*;
import java.util.HashMap;
import java.util.Map;

final class Program implements AutoCloseable {
    private final int id;
    private final Map<String,Integer> uniforms=new HashMap<>();
    Program(String vertex,String fragment,int version) {
        id=GpuLifetime.program();
        try {
            attach(GL_VERTEX_SHADER,vertex+".vert",version);
            attach(GL_FRAGMENT_SHADER,fragment+".frag",version);
            glLinkProgram(id);
            if(glGetProgrami(id,GL_LINK_STATUS)==GL_FALSE)
                throw new IllegalStateException(fragment+" "+glGetProgramInfoLog(id));
            int block=glGetUniformBlockIndex(id,"Frame");
            if(block!=GL_INVALID_INDEX) glUniformBlockBinding(id,block,0);
        } catch(RuntimeException e) { close();throw e; }
    }
    private void attach(int type,String name,int version) {
        int shader=glCreateShader(type);
        try {
            glShaderSource(shader,ShaderSource.read(name,version));glCompileShader(shader);
            if(glGetShaderi(shader,GL_COMPILE_STATUS)==GL_FALSE)
                throw new IllegalStateException(name+" "+glGetShaderInfoLog(shader));
            glAttachShader(id,shader);
        } finally { glDeleteShader(shader); }
    }
    void use() { glUseProgram(id); }
    int location(String name) { return uniforms.computeIfAbsent(name,n->glGetUniformLocation(id,n)); }
    void texture(String name,int unit,int texture) {
        glActiveTexture(GL_TEXTURE0+unit);glBindTexture(GL_TEXTURE_2D,texture);glUniform1i(location(name),unit);
    }
    @Override public void close() { GpuLifetime.releaseProgram(id); }
}
