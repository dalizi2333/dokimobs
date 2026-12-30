//? if modern {
package io.github.tt432.dokimobs;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.engine_room.flywheel.backend.actor.ActorPose;
import dev.engine_room.flywheel.backend.actor.SessionParts;
import io.github.tt432.eyelib.bridge.client.render.bake.BakedModel;
import io.github.tt432.eyelib.bridge.client.render.skinning.SkinningSession;
import io.github.tt432.eyelib.model.GlobalBoneIdHandler;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import net.minecraft.util.ARGB;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.Map;

/** One Eyelib component in one submission. The same matrices drive both the VBO and the pack's entity writer. */
final class DokiSkinPose implements SkinningSession, VertexConsumer {
    static final class Rig {
        private final Map<String, Integer> bones = new HashMap<>();
        long used;

        Rig(BakedModel model) {
            // Only reverse public IDs. Looking up remote strings through get(String) would intern them forever.
            for (int id : model.bones().keySet()) {
                var name = GlobalBoneIdHandler.get(id);
                if (name != null) bones.put(name, id);
            }
        }
    }

    private final DokiAic owner;
    final SessionParts.Model model;
    private final Int2IntOpenHashMap slots = new Int2IntOpenHashMap();
    private final PoseStack.Pose[] transforms;
    private final boolean[] visible;
    private int tint, overlay, light;
    private boolean compatible, cpu;

    boolean matched() {
        return compatible && !cpu;
    }

    // Eyelib may use the CPU path when it rejects a rig or a feature has no skinning support.
    // This is a trial of the component only. The real writer runs with its public material below
    // if any CPU vertices appear. Never give an upstream writer a null VertexConsumer.
    @Override public VertexConsumer addVertex(float x, float y, float z) { cpu = true; return this; }
    @Override public VertexConsumer setColor(int red, int green, int blue, int alpha) { return this; }
    @Override public VertexConsumer setColor(int color) { return this; }
    @Override public VertexConsumer setUv(float u, float v) { return this; }
    @Override public VertexConsumer setUv1(int u, int v) { return this; }
    @Override public VertexConsumer setUv2(int u, int v) { return this; }
    @Override public VertexConsumer setNormal(float x, float y, float z) { return this; }
    @Override public VertexConsumer setLineWidth(float width) { return this; }

    DokiSkinPose(DokiAic owner, SessionParts.Model model) {
        this.owner = owner;
        this.model = model;
        slots.defaultReturnValue(-1);
        transforms = new PoseStack.Pose[model.size()];
        visible = new boolean[model.size()];
    }

    @Override
    public boolean begin(BakedModel host, float[] color, int overlay, int light) {
        var rig = owner.rig(host);
        for (int i = 0; i < model.size(); ++i) {
            Integer id = rig.bones.get(model.name(i));
            if (id == null || slots.put(id.intValue(), i) != -1) return false;
        }
        this.overlay = overlay;
        this.light = light;
        tint = color == null ? -1 : ARGB.color(channel(color[3]), channel(color[0]), channel(color[1]), channel(color[2]));
        compatible = true;
        return true;
    }

    private static int channel(float value) {
        return Math.round(Math.clamp(value, 0, 1) * 255);
    }

    @Override
    public void appendBone(int id, Matrix4f transform, Matrix3f normal) {
        int slot = slots.get(id);
        if (slot < 0 || !transform.isFinite()) return;
        var matrix = new PoseStack.Pose();
        matrix.pose().set(transform);
        if (normal.isFinite()) matrix.normal().set(normal);
        else matrix.normal().set(transform).cofactor();
        transforms[slot] = matrix;
    }

    @Override
    public void markVisible(int id) {
        int slot = slots.get(id);
        if (slot >= 0) visible[slot] = true;
    }

    void write(ActorPose palette, VertexConsumer consumer) {
        if (consumer == null) palette.reset(model.size(), ARGB.red(tint) / 255f, ARGB.green(tint) / 255f,
                ARGB.blue(tint) / 255f, ARGB.alpha(tint) / 255f, light, overlay);
        for (int i = 0; i < transforms.length; i++) {
            var matrix = transforms[i];
            if (matrix == null || !visible[i]) continue;
            if (consumer == null) {
                palette.set(i, matrix.pose(), matrix.normal());
                palette.show(i);
            } else {
                model.drawHost(i, matrix, consumer, tint, light, overlay);
            }
        }
    }
}
//?}
