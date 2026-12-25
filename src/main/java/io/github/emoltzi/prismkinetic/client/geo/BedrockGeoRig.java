package io.github.emoltzi.prismkinetic.client.geo;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.emoltzi.prismkinetic.client.geo.BedrockGeoLoader.*;
import io.github.emoltzi.prismkinetic.client.geo.BedrockAnimationLoader.AnimationClip;
import java.util.*;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.model.pipeline.VertexConsumerWrapper;

/** Scratch pose shared by actors of one skin. Each actor retains a separate History. */
public final class BedrockGeoRig {
    private final ModelPart root;
    private final Axes axes;
    private final Map<String,List<Surface>> surfaces;
    private final Map<ModelPart.Cube, Surface> faces = new IdentityHashMap<>();
    private final Map<String,ModelPart> parts = new LinkedHashMap<>();
    private final Map<String,ModelPart> exact = new HashMap<>();
    private final Map<String,ModelPart> folded = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
    private final Map<String,ModelPart> resolved = new HashMap<>();
    private final List<ModelPart> wings = new ArrayList<>();
    private final List<ModelPart> poseParts;
    private final Set<ModelPart> strikingLinks = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Set<ModelPart> loadBearingLinks = Collections.newSetFromMap(new IdentityHashMap<>());
    private final ModelPart head, body, rightArm, leftArm, rightLeg, leftLeg, tail;

    private final Map<String,ModelPart[]> chains=new HashMap<>();
    private final Map<String,String> paths;
    public String path(String name) { return paths.get(name); }
    /** Endpoints on the leading face of the largest hand cube, in the bone's own rest coordinates. */
    public record HandSurface(String path,float x,float y,float z,float endX,float endY,float endZ) {}
    private final HandSurface handSurface;
    public HandSurface handSurface() { return handSurface; }
    private HandSurface measureHand() {
        for(String name:List.of("right_hand","hand_right","rightHand","right_arm_paw","right_arm")) {
            var part=exact.get(name);
            if(part==null) continue;
            // Remove the part's rest pose once. Keep any rotated, synthetic cube child below it.
            var local=new PoseStack();part.translateAndRotate(local);local.last().pose().invert();
            var result=new HandSurface[1];float[] volume={0};
            part.visit(local,(pose,key,index,box)->{
                if(!key.isEmpty() && !key.startsWith("/$cube")) return;
                float dx=box.maxX-box.minX,dy=box.maxY-box.minY,dz=box.maxZ-box.minZ;
                float score=dx*dy*dz;
                if(score<=volume[0] || !Float.isFinite(score)) return;
                boolean wing=name.equals("right_arm") && dx>dy;
                float x=(box.minX+box.maxX)/32,y=(box.minY+box.maxY)/32,z=box.minZ/16;
                var from=pose.pose().transformPosition(wing?box.minX/16:x,wing?y:box.minY/16,z,new org.joml.Vector3f());
                var to=pose.pose().transformPosition(wing?box.maxX/16:x,wing?y:box.maxY/16,z,new org.joml.Vector3f());
                volume[0]=score;
                result[0]=new HandSurface(path(name),from.x,from.y,from.z,to.x,to.y,to.z);
            });
            if(result[0]!=null) return result[0];
        }
        return null;
    }

    /** Push the complete path, including cube-less locators. Caller owns the surrounding push/pop. */
    public boolean socket(PoseStack stack,String path) {
        var chain=chains.get(path);
        if(chain==null) return false;
        root.translateAndRotate(stack);
        for(ModelPart part:chain) part.translateAndRotate(stack);
        return true;
    }
    /** Supply a model-to-world stack relative to origin (no camera view rotation).
     * Offsets are in baked bone coordinates, in blocks. The stack is unchanged. */
    public net.minecraft.world.phys.Vec3 worldSocket(PoseStack stack,String path,
            net.minecraft.world.phys.Vec3 origin,float x,float y,float z) {
        stack.pushPose();
        try {
            if(!socket(stack,path)) throw new IllegalArgumentException("unknown bone path "+path);
            var p=stack.last().pose().transformPosition(x,y,z,new org.joml.Vector3f());
            return origin.add(p.x,p.y,p.z);
        } finally { stack.popPose(); }
    }
    BedrockGeoRig(ModelPart root, Map<String,List<Surface>> table, Axes axes,Map<String,String> paths) {
        this.paths=paths;
        paths.forEach((name,path)->{
            String[] names=path.substring(1).split("/");
            ModelPart[] chain=new ModelPart[names.length];
            ModelPart part=root;
            for(int i=0;i<names.length;i++) chain[i]=part=part.getChild(names[i]);
            chains.put(path,chain);
            exact.put(name,part);
            folded.putIfAbsent(name,part);
        });
        handSurface=measureHand();
        this.axes=axes;
        surfaces=table;
        this.root = root;
        poseParts = root.getAllParts().toList();
        Set<ModelPart> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        root.visit(new PoseStack(), (pose,path,index,cube) -> {
            faces.put(cube,table.get(path).get(index));
            if (index != 0) return;
            ModelPart current = root;
            for (String name : path.substring(1).split("/")) {
                current = current.getChild(name);
                if (!seen.add(current) || name.startsWith("$cube")) continue;
                exact.put(name,current);
                folded.putIfAbsent(name,current);
                String key = normalize(name);
                parts.putIfAbsent(key,current);
                if (key.contains("wing") && !key.contains("wingtip") && !key.contains("wingclaw"))
                    wings.add(current);
            }
        });
        head = find("head","cranium","cabeza");
        body = find("body","torso","chest","waist","root");
        rightArm = find("rightarm","armr","rarm","armright","rightfrontleg","frontlegr");
        leftArm = find("leftarm","arml","larm","armleft","leftfrontleg","frontlegl");
        rightLeg = find("rightleg","legr","rleg","legright","rightbackleg","hindlegr");
        leftLeg = find("leftleg","legl","lleg","legleft","leftbackleg","hindlegl");
        tail = find("tail","tailbase","tail1","tail01","tailroot","cola");
        for(String side:List.of("right","left")) {
            strikingLinks.add(find(side+"arm","arm"+side));
            strikingLinks.add(find(side+"forearm","forearm"+side));
            loadBearingLinks.add(find(side+"leg","leg"+side));
            loadBearingLinks.add(find(side+"shin",side+"boot",side+"knee","shin"+side));
        }
    }

    private ModelPart find(String... keys) {
        for (String key : keys) if (parts.containsKey(key)) return parts.get(key);
        return null;
    }

    public ModelPart root() { return root; }

    private static String normalize(String name) {
        return name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]","");
    }

    /** Returns null for tracks targeting another skeleton. Cache misses as well as matches. */
    public ModelPart bone(String name) {
        ModelPart result = exact.get(name);
        if (result != null) return result;
        if (resolved.containsKey(name)) return resolved.get(name);
        // Empty locator bones are absent from the mesh visitor.
        for (ModelPart parent : poseParts) {
            if (parent.hasChild(name)) {
                result = parent.getChild(name);
                break;
            }
        }
        if (result == null) result = folded.get(name);
        if (result == null) {
            String key = normalize(name);
            if (!key.isEmpty()) result = parts.get(key);
        }
        resolved.put(name,result);
        return result;
    }

    public void resetPose() {
        poseParts.forEach(ModelPart::resetPose);
    }

    /** Sagittal support points in the ankle's bind frame. Includes boot bevels,
     * rotated soles and inflate, just like the final vertex support calculation. */
    float[] sole(ModelPart ankle) {
        var yz=new ArrayList<Float>();
        ankle.visit(new PoseStack(),(pose,path,i,c)->{
            var s=faces.get(c);
            if(s.hidden())return;
            float pad=s.inflate();
            var m=pose.pose();
            for(int k=0;k<8;k++) {
                float x=(k&1)==0?c.minX-pad:c.maxX+pad;
                float y=(k&2)==0?c.minY-pad:c.maxY+pad;
                float z=(k&4)==0?c.minZ-pad:c.maxZ+pad;
                yz.add(m.m01()*x+m.m11()*y+m.m21()*z+m.m31()*16-ankle.y);
                yz.add(m.m02()*x+m.m12()*y+m.m22()*z+m.m32()*16-ankle.z);
            }
        });
        float[] points=new float[yz.size()];
        for(int i=0;i<points.length;i++)points[i]=yz.get(i);
        return points;
    }

    /** Layer over the current pose, targeting bind-relative offsets in the geometry loader's axes. */
    public void applyClip(AnimationClip clip, float timeSeconds, float weight) {
        if (!(weight > 0)) return;
        float w = Math.min(1,weight);
        BedrockAnimationPlayer.sample(clip,timeSeconds,(name,r,p,s) -> {
            ModelPart part = bone(name);
            if (part == null) return;
            var bind = part.getInitialPose();
            if (r != null) {
                float rad = (float)(Math.PI/180);
                part.xRot += w*(bind.xRot-axes.x*r.x()*rad-part.xRot);
                part.yRot += w*(bind.yRot-axes.y*r.y()*rad-part.yRot);
                part.zRot += w*(bind.zRot+axes.z*r.z()*rad-part.zRot);
            }
            if (p != null) {
                part.x += w*(bind.x-p.x()-part.x);
                part.y += w*(bind.y-p.y()-part.y);
                part.z += w*(bind.z+p.z()-part.z);
            }
            if (s != null) {
                part.xScale += w*(s.x()-part.xScale);
                part.yScale += w*(s.y()-part.yScale);
                part.zScale += w*(s.z()-part.zScale);
            }
        });
    }

    /** Recoil offsets are relative to the live attack or stagger, never to the bind pose. */
    public void addClip(AnimationClip clip,float time,float weight) {
        addClip(clip,time,weight,1);
    }

    // The chest already carries both arms. During a strike, adding the full local recoil
    // to every descendant again can drive the grip through the head or the shield inward.
    void addClip(AnimationClip clip,float time,float weight,float secondary) {
        float strength=Math.clamp(weight,0,1);
        BedrockAnimationPlayer.sample(clip,time,(name,r,p,s)->{
            var part=bone(name);
            if(part==null)return;
            float w=strength*switch(name) {
                case "root","waist","body","chest" -> 1f;
                default -> secondary;
            };
            float rad=w*(float)(Math.PI/180);
            if(r!=null){part.xRot-=rad*axes.x*r.x();part.yRot-=rad*axes.y*r.y();part.zRot+=rad*axes.z*r.z();}
            if(p!=null){part.x-=w*p.x();part.y-=w*p.y();part.z+=w*p.z();}
            if(s!=null){
                part.xScale*=1+w*(s.x()-1);
                part.yScale*=1+w*(s.y()-1);
                part.zScale*=1+w*(s.z()-1);
            }
        });
    }

    /** Preserve a clear lane for each elbow as the upper arm swings above the
     * shoulder. The local roll that spreads a hanging arm folds a raised arm inward. */
    void clearance() {
        guardArm(rightArm);
        guardArm(leftArm);
    }
    private void guardArm(ModelPart arm) {
        float margin=.09f;
        if(arm==null)return;
        float side=Math.signum(arm.getInitialPose().x);
        if(side==0)return;
        float down=(float)Math.cos(arm.xRot), forward=-(float)Math.sin(arm.xRot);
        float outward=side*((float)Math.cos(arm.zRot)*(float)Math.sin(arm.yRot)*-forward
                -(float)Math.sin(arm.zRot)*down);
        float adjust=Math.max(0,margin-outward);
        if(axes==Axes.WEST && forward>0) {
            arm.yRot-=side*.16f*forward;
        }
        arm.zRot-=side*down*adjust;
        arm.yRot-=side*forward*adjust;
    }

    /** Per-entity history. A cached rig is shared by all actors wearing this skin. */
    public final class History {
        public final FlightMotion flight=new FlightMotion();
        private final float[] previous=new float[9*poseParts.size()];
        private final float[] drawn=new float[3*poseParts.size()];
        private float last=Float.NaN;
        private KineticFrame.State clockState;
        private int serverTick;
        private float subTick;
        private int cursor;
        private float blend, dt, pitchLimit, armLimit, legLimit, yawLimit, rollLimit;
        float across, forward=1, span=.72f;
        private double worldX,worldZ;
        private float phase,speed;
        private boolean moving;
        private float facing, pixels, adjustX, adjustZ;
        private float releaseX, releaseZ, releaseTime;
        private double fixedX,fixedZ;
        private ModelPart support;

        /** World displacement in the facing basis. Ignore teleports and suspended draws. */
        public float travel(double x,double z,float yaw,float age,float scale) {
            if(!(scale>0) || !Float.isFinite(scale)) throw new IllegalArgumentException("scale");
            facing=(float)Math.toRadians(yaw);
            pixels=16/scale;
            float elapsed=age-last;
            double dx=x-worldX,dz=z-worldZ;
            worldX=x;
            worldZ=z;
            double distance=Math.hypot(dx,dz);
            if(!(elapsed>=0 && elapsed<=5) || distance>1.1) {
                phase=speed=adjustX=adjustZ=releaseX=releaseZ=releaseTime=0;
                support=null;
                moving=false;
            } else if(elapsed>0) {
                float response=1-(float)Math.exp(-.95f*elapsed);
                speed+=response*(Math.clamp((float)distance/elapsed*13,0,1)-speed);
                  if(speed<.08f) {
                      // A stop can arrive anywhere in the stride. Restart with
                      // the nearer leg in swing so it can reach its next plant.
                      float half=(float)Math.PI;
                      phase=net.minecraft.util.Mth.positiveModulo(
                              Math.round((phase+1.1f)/half)*half-1.1f,2*half);
                      moving=false;
                  } else if(distance>.00001) {
                    double a=Math.toRadians(yaw);
                    float lateral=(float)((dx*Math.cos(a)+dz*Math.sin(a))/distance);
                    float ahead=(float)((dz*Math.cos(a)-dx*Math.sin(a))/distance);
                    across+=(moving?response:1)*(lateral-across);
                    forward+=(moving?response:1)*(ahead-forward);
                    moving=true;
                    var pelvis=bone("pelvis");
                    float height=pelvis==null?14:24-bone("root").getInitialPose().y-pelvis.getInitialPose().y;
                    float length=Math.max(.32f,(height-2)*scale/16);
                    float stride=Math.clamp((float)distance/elapsed*9.5f/length,.56f,1.1f);
                    span+=response*(stride-span);
                    phase=(phase+Math.min(.5f*elapsed,(float)(distance*Math.PI/(length*span))))%(float)(2*Math.PI);
                }
            }
            return phase;
        }

        public float speed() { return speed; }

        /** Entity data can arrive in the middle of a client tick. Combining the
         * server tick with the client's raw fraction directly rewinds the arm on
         * every local rollover. Advance only by elapsed render time and stop at
         * the end of the acknowledged tick if the next packet is late. */
        float animationPartial(KineticFrame frame,float age,float partial) {
            float elapsed=age-last;
            if(clockState==null || !(elapsed>=0 && elapsed<=5))subTick=partial;
            else if(clockState!=frame.base() || frame.tick()<serverTick)subTick=0;
            else subTick=Math.clamp(subTick+elapsed-(frame.tick()-serverTick),0,1);
            // Avoid cancellation error in age at a boundary for in-phase clocks.
            if(Math.abs(subTick-partial)<.0001f)subTick=partial;
            serverTick=frame.tick();
            clockState=frame.base();
            return subTick;
        }

        // Lock after filtering so filter lag and changes of facing cannot drag the
        // contact point. The anchor is in world space, including for scaled imports.
        void plant(ModelPart pelvis,ModelPart thigh,ModelPart shin,ModelPart ankle,float weight) {
            if(pixels==0)return; // no world coordinates supplied (offline clip preview)
            var base=bone("root");
            if(base==null)return;
            // Cover one tick of the fastest lateral lunge plus the toe roll.
            // This cap only moves the render origin, never a bone or the mob.
            float limit=Math.min(.21f*pixels*dt,4);
            float targetX=0,targetZ=0;
            if(weight*(1-flight.weight())>.58f && ankle!=null && shin!=null && thigh!=null && pelvis!=null) {
                var stack=new PoseStack();
                base.translateAndRotate(stack);
                pelvis.translateAndRotate(stack);
                thigh.translateAndRotate(stack);
                shin.translateAndRotate(stack);
                ankle.translateAndRotate(stack);
                var m=stack.last().pose();
                float x=m.m30()*16, z=m.m32()*16;
                float c=(float)Math.cos(facing),s=(float)Math.sin(facing);
                if(support!=ankle) {
                    support=ankle;
                    fixedX=worldX+(x*c+z*s)/pixels;
                    fixedZ=worldZ+(x*s-z*c)/pixels;
                }
                float dx=(float)(fixedX-worldX)*pixels,dz=(float)(fixedZ-worldZ)*pixels;
                float bound=Math.min(pixels/3,.625f*(shin.y+ankle.y));
                targetX=Math.clamp(dx*c+dz*s-x,-bound,bound);
                targetZ=Math.clamp(dx*s-dz*c-z,-bound,bound);
            } else {
                if(support!=null) {
                    support=null;
                    releaseX=adjustX;
                    releaseZ=adjustZ;
                    releaseTime=0;
                }
                // Ease out the previous support over the heel-to-toe transfer.
                releaseTime=Math.min(1,releaseTime+dt*.5f);
                float remaining=1-releaseTime*releaseTime*(3-2*releaseTime);
                targetX=releaseX*remaining;
                targetZ=releaseZ*remaining;
            }
            adjustX+=Math.clamp(targetX-adjustX,-limit,limit);
            adjustZ+=Math.clamp(targetZ-adjustZ,-limit,limit);
        }

        /** Model-space placement only. Keep the shared rig, its pose filter and the hit box independent. */
        public void place(PoseStack stack) {
            stack.translate(adjustX/16,0,adjustZ/16);
        }

        public boolean belongsTo(BedrockGeoRig rig) { return rig==BedrockGeoRig.this; }
        private float follow(float goal,float limit) {
            float old=previous[cursor];
            return previous[cursor++]=old+Math.clamp((goal-old)*blend,-limit*dt,limit*dt);
        }
        // Clearance depends on several axes. Limit its final combined output too.
        private float cap(float target,float limit) {
            float old=drawn[cursor];
            return drawn[cursor++]=old+Math.clamp(target-old,-limit*dt,limit*dt);
        }
        private float pitch(ModelPart p) {
            return strikingLinks.contains(p)?armLimit:loadBearingLinks.contains(p)?legLimit:pitchLimit;
        }
        void finish() {
            cursor=0;
            for(var part:poseParts) {
                part.xRot=cap(part.xRot,pitch(part));
                part.yRot=cap(part.yRot,yawLimit);
                part.zRot=cap(part.zRot,rollLimit);
            }
        }
        public void filter(float age) {
            filter(age,0);
        }
        // Permit the authored whip only inside the committed part of a blow. Both
        // passes share the same finite rates; clearance cannot bypass the last cap.
        void filter(float age,float impulse) {
            dt=age-last;
            last=age;
            if(!(dt>=0 && dt<=5)) dt=Float.POSITIVE_INFINITY;
            else dt=Math.min(dt,1);
            pitchLimit=.19f+.21f*impulse;
            armLimit=.19f+.49f*impulse;
            legLimit=.19f+.36f*impulse;
            yawLimit=.165f+.205f*impulse;
            rollLimit=.19f+.17f*impulse;
            float move=1.1f+1.65f*impulse;
            cursor=0;
            float normal=1-(1-impulse)*(float)Math.exp(-.84f*dt);
            float foot=1-(1-impulse)*(float)Math.exp(-2.1f*dt);
            for(var p:poseParts) {
                blend=(p==rightLeg || p==leftLeg)?foot:normal;
                p.xRot=follow(p.xRot,pitch(p));
                p.yRot=follow(p.yRot,yawLimit);
                p.zRot=follow(p.zRot,rollLimit);
                p.x=follow(p.x,move); p.y=follow(p.y,move); p.z=follow(p.z,move);
                p.xScale=follow(p.xScale,.12f); p.yScale=follow(p.yScale,.12f); p.zScale=follow(p.zScale,.12f);
            }
        }
    }

    /** Lowest oriented box corner after all layers, including rotated cubes and inflate.
     * Java model space is Y-down. Rendering subtracts the nominal 24px foot plane. */
    public float groundOffset() {
        return projectedBottom(root,new PoseStack())-1.5f;
    }

    /** Projection of the visible mesh under a joint, in the supplied parent frame. */
    float projectedBottom(ModelPart part,PoseStack stack) {
        float[] lowest={Float.NEGATIVE_INFINITY};
        part.visit(stack,(pose,path,index,c) -> {
            var surface=faces.get(c);
            if(surface.hidden())return;
            float pad=surface.inflate();
            var m=pose.pose();
            float x=m.m01(),y=m.m11(),z=m.m21();
            float bottom=m.m31()+(x*(x>=0?c.maxX+pad:c.minX-pad)
                    +y*(y>=0?c.maxY+pad:c.minY-pad)+z*(z>=0?c.maxZ+pad:c.minZ-pad))/16;
            lowest[0]=Math.max(lowest[0],bottom);
        });
        return Float.isFinite(lowest[0])?lowest[0]:1.5f;
    }

    /** Time in ticks, gait phase in radians, then gait weight and normalized action amounts. */
    public void animate(float ticks, float phase, float walk, float attack, float windup, float hurt) {
        resetPose();
        float breath = (float)Math.sin(ticks*.1f);
        float step = (float)Math.cos(phase)*walk;
        float strike = (float)Math.sin(Math.PI*attack);
        if (body != null) {
            body.y -= .18f*breath;
            body.xRot += .022f*breath + .10f*windup - .12f*hurt;
            body.yRot += .38f*(windup-strike);
        }
        if (head != null) head.xRot += .025f*breath - .08f*hurt;
        if (rightArm != null && (step!=0 || strike!=0 || windup!=0)) rightArm.xRot += -.36f*step - 1.25f*strike + .75f*windup;
        if (leftArm != null) leftArm.xRot += .36f*step - .35f*windup;
        if (rightLeg != null) rightLeg.xRot += .43f*step;
        if (leftLeg != null) leftLeg.xRot -= .43f*step;
        if (tail != null) tail.yRot += .24f*(float)Math.sin(.16f*ticks) + .25f*step;
        for (ModelPart wing : wings) {
            int side = wing.x < 0 ? -1 : 1;
            wing.zRot += side*(.24f*(float)Math.sin(ticks*.35f)+.35f*windup);
        }
    }

    public void render(PoseStack stack, MultiBufferSource buffers, ResourceLocation texture,
                       ResourceLocation glow, int light, int overlay) {
        renderPass(stack,buffers.getBuffer(RenderType.entityCutoutNoCull(texture)),light,overlay);
        if (glow != null)
            renderPass(stack,buffers.getBuffer(RenderType.eyes(glow)),LightTexture.FULL_BRIGHT,OverlayTexture.NO_OVERLAY);
    }

    public void renderPass(PoseStack stack, VertexConsumer output, int light, int overlay) {
        renderPass(stack,output,light,overlay,-1);
    }

    public void renderPass(PoseStack stack, VertexConsumer output, int light, int overlay, int color) {
        renderPass(stack,output,light,overlay,color,Expression.NORMAL,false);
    }

    private final Map<Surface,Face[][]> expressionFaces=new IdentityHashMap<>();

    public void expressions(java.io.Reader layout) {
        var entries=Expression.read(layout);
        expressionFaces.clear();
        // Client optimizers may intern identical ModelPart cubes. Their authored
        // UVs still differ. Bind and draw by the full hierarchy and local index.
        for(var list:surfaces.values())for(var surface:list){
            if(surface.hidden())continue;
            for(int side=0;side<surface.faces().length;side++){
                var source=surface.faces()[side];
                if(source==null)continue;
                Face[] slots=entries.remove(surface.key()+"/"+BedrockGeoLoader.FACES.get(side));
                if(slots==null)continue;
                var table=expressionFaces.computeIfAbsent(surface,k->new Face[slots.length][]);
                for(int state=0;state<slots.length;state++){
                    Face f=slots[state];
                    if(f==null)continue;
                    if(table[state]==null)table[state]=new Face[6];
                    table[state][side]=source.mirror()?new Face(f.u(),f.v(),f.du(),f.dv(),true):f;
                }
            }
        }
        if(expressionFaces.isEmpty() || !entries.isEmpty()){
            expressionFaces.clear();
            throw new IllegalArgumentException("Expression surfaces differ from model");
        }
    }

    public void renderPass(PoseStack stack, VertexConsumer output, int light, int overlay, int color,
                           Expression expression, boolean patch) {
        FaceConsumer sink = new FaceConsumer(output);
        sink.patch=patch;
        root.visit(stack,(pose,path,index,cube) -> {
            var surface=surfaces.get(path).get(index);
            if(surface.hidden())return;
            var slots=expression==Expression.NORMAL?null:expressionFaces.get(surface);
            sink.replacement=slots==null?null:slots[expression.ordinal()-1];
            if(patch && sink.replacement==null)return;
            sink.table = surface.faces();
            sink.vertex = 0;
            cube.compile(pose,sink,light,overlay,color);
        });
    }

    /** Remap vanilla's six quads without reflection, retaining its winding, pose and normals. */
    private static final class FaceConsumer extends VertexConsumerWrapper {
        Face[] table;
        Face[] replacement;
        boolean patch;
        int vertex;

        FaceConsumer(VertexConsumer output) { super(output); }

        @Override
        public void addVertex(float x,float y,float z,int color,float u,float v,int overlay,
                              int light,float nx,float ny,float nz) {
            int side=vertex / 4;
            Face face = table[side];
            int corner = vertex++ & 3;
            if (face == null || patch!=(replacement!=null && replacement[side]!=null)) return;
            if(patch)face=replacement[side];
            if (face.mirror()) corner = 3-corner;
            float s = face.u() + ((corner == 0 || corner == 3) ? face.du() : 0);
            float t = face.v() + (corner >= 2 ? face.dv() : 0);
            parent.addVertex(x,y,z,color,s,t,overlay,light,nx,ny,nz);
        }
    }
}
