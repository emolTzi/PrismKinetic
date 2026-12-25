package io.github.emoltzi.prismkinetic.client.geo;


import com.google.gson.*;
import java.io.Reader;
import java.util.*;
import static io.github.emoltzi.prismkinetic.client.geo.BedrockGeoLoader.Face;

/** NORMAL always uses the unmodified resource. The other slots replace only the
 * selected face and body quads, including the corresponding emissive pass. */
public enum Expression {
    NORMAL, ANGRY, HP75, HP50, HP25, ANGRY75, ANGRY50, ANGRY25;

    public static Expression at(float health,float max,KineticFrame.State motion) {
        boolean angry=switch(motion) {
            case ATTACK_LIGHT, ATTACK_HEAVY, SKILL_SIGNATURE -> true;
            default -> false;
        };
        if(health<max*.25f)return angry?ANGRY25:HP25;
        if(health<max*.50f)return angry?ANGRY50:HP50;
        if(health<max*.75f)return angry?ANGRY75:HP75;
        return angry?ANGRY:NORMAL;
    }

    static Map<String,Face[]> read(Reader reader) {
        var layout=JsonParser.parseReader(reader).getAsJsonObject();
        var states=layout.getAsJsonArray("states");
        int count=values().length-1;
        if(states.size()!=count)throw new JsonParseException("Incomplete expression atlas");
        for(int i=0;i<count;i++)
            if(!states.get(i).getAsString().equalsIgnoreCase(values()[i+1].name()))
                throw new JsonParseException("Expression order");
        float w=layout.get("width").getAsInt(), h=layout.get("height").getAsInt();
        Map<String,Face[]> result=new HashMap<>();
        for(boolean body:new boolean[]{false,true}) {
            var parts=layout.getAsJsonObject(body?"body":"faces");
            if(parts==null || parts.size()==0)throw new JsonParseException("Incomplete expression regions");
            for(var entry:parts.entrySet()){
                var slots=entry.getValue().getAsJsonArray();
                if(slots.size()!=(body?3:count))throw new JsonParseException("Incorrect expression slots");
                Face[] maps=new Face[count];
                for(int i=0;i<slots.size();i++) {
                    var slot=slots.get(i).getAsJsonArray();
                    float x=slot.get(0).getAsFloat(), y=slot.get(1).getAsFloat();
                    float dx=slot.get(2).getAsFloat(), dy=slot.get(3).getAsFloat();
                    if(x<0 || y<0 || dx<1 || dy<1 || x+dx>w || y+dy>h)
                        throw new JsonParseException("Expression UV outside atlas");
                    Face face=new Face(x/w,y/h,dx/w,dy/h,false);
                    // The healthy attack still uses the original body. Every wounded
                    // attack reuses that exact health tier's body, without re-baking.
                    if(body)maps[1+i]=maps[4+i]=face;
                    else maps[i]=face;
                }
                String key=entry.getKey()+(body?"":"/north");
                if(result.put(key,maps)!=null)throw new JsonParseException("Overlapping expression quads");
            }
        }
        return result;
    }
}
