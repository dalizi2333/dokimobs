//? if modern {
package io.github.tt432.dokimobs;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.engine_room.flywheel.backend.actor.SessionParts;
import io.github.tt432.eyelib.bridge.client.render.RenderSink;
import io.github.tt432.eyelib.bridge.material.MaterialPort;
import io.github.tt432.eyelib.bridge.material.ResourceLocationBridge;
import io.github.tt432.eyelib.material.port.PortRenderPass;
import io.github.tt432.eyelib.util.PortResourceLocation;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;

/** Keep the host's feature ordering and allow only one writer to consume each pass. */
final class DokiSink implements RenderSink {
    private final DokiAic owner;
    private final SubmitNodeCollector collector;
    private final RenderSink original;
    private int submissions;
    private final Identifier target;
    private final SessionParts.Model skin;
    private boolean claimed;

    DokiSink(DokiAic owner, SubmitNodeCollector collector, Identifier target, SessionParts.Model skin) {
        this.target = target;
        this.skin = skin;
        this.owner = owner;
        this.collector = collector;
        original = RenderSink.of(collector);
    }

    @Override
    public void submit(PortRenderPass pass, PortResourceLocation texture, PoseStack pose, GeometryWriter writer) {
        submissions++;
        if (skin != null) {
            // Select the correct texture before the collector groups draws by RenderType.
            // This visitor only consumes the already evaluated public pose. It never ticks the model.
            var capture = new DokiSkinPose(owner, skin);
            writer.write(pose.last().copy(), capture, capture);
            if (capture.matched()) {
                if (!claimed) {
                    claimed = true;
                    var body = RenderTypes.entityCutout(skin.texture());
                    collector.submitCustomGeometry(pose, body, (matrix, consumer) ->
                            owner.drawSkin(target, capture, body.pipeline(), consumer));
                }
                return;
            }
            if (!claimed) owner.mismatch();
        }
        var type = MaterialPort.toRenderType(pass, texture);
        var pipeline = type.pipeline();
        if (!owner.supports(pipeline)) {
            // A rejected session rig was already counted. Do not emit a second diagnostic
            // with the public pipeline ID when the host draws the original model.
            if (skin == null) owner.fallback(pipeline.getLocation().toString());
            original.submit(pass, texture, pose, writer);
            return;
        }
        var id = ResourceLocationBridge.toMc(texture);
        collector.submitCustomGeometry(pose, type, (matrix, consumer) ->
                owner.write(pipeline, id, capture -> writer.write(matrix, consumer, capture)));
    }

    @Override public int submitCount() { return submissions; }
    @Override public void flush() { original.flush(); }
    @Override public SubmitNodeCollector submitNodeCollector() { return collector; }
}
//?}
