//? if modern {
package io.github.tt432.dokimobs;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.tt432.eyelib.bridge.client.render.RenderSink;
import io.github.tt432.eyelib.bridge.material.MaterialPort;
import io.github.tt432.eyelib.bridge.material.ResourceLocationBridge;
import io.github.tt432.eyelib.material.port.PortRenderPass;
import io.github.tt432.eyelib.util.PortResourceLocation;
import net.minecraft.client.renderer.SubmitNodeCollector;

/** Keep the host's feature ordering and allow only one writer to consume each pass. */
final class DokiSink implements RenderSink {
    private final DokiAic owner;
    private final SubmitNodeCollector collector;
    private final RenderSink original;
    private int submissions;

    DokiSink(DokiAic owner, SubmitNodeCollector collector) {
        this.owner = owner;
        this.collector = collector;
        original = RenderSink.of(collector);
    }

    @Override
    public void submit(PortRenderPass pass, PortResourceLocation texture, PoseStack pose, GeometryWriter writer) {
        var type = MaterialPort.toRenderType(pass, texture);
        submissions++;
        var pipeline = type.pipeline();
        if (!owner.supports(pipeline)) {
            owner.fallback(pipeline.getLocation().toString());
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
