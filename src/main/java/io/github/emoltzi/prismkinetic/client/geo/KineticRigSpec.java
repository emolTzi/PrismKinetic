package io.github.emoltzi.prismkinetic.client.geo;

import java.util.Map;
import io.github.emoltzi.prismkinetic.client.geo.KineticFrame.State;

/** Per-rig animation aliases and procedural tuning. Override only the properties you need. */
public interface KineticRigSpec {
    enum Style { CROSS, CUT, SLAM, CAST, WEAPON }
    KineticRigSpec HUMANOID = new KineticRigSpec() {};
    default Map<String,String> clips() { return Map.of(); }
    default boolean leftHanded(State action) { return action==State.ATTACK_LIGHT; }
    default Style style(State action, boolean airborne) {
        if (airborne && action==State.ATTACK_HEAVY) return Style.SLAM;
        return action==State.SKILL_SIGNATURE ? Style.CAST : Style.CROSS;
    }
    default float contact(State action) {
        return switch(action) {
            case ATTACK_HEAVY -> .56f;
            case SKILL_SIGNATURE -> .55f;
            default -> .45f;
        };
    }
    default float toePressure() { return .04f; }
    default boolean mechanical() { return false; }
}
