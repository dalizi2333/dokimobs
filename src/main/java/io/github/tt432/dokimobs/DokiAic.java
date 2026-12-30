//? if modern {
package io.github.tt432.dokimobs;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.logging.LogUtils;
import dev.engine_room.flywheel.backend.actor.SessionParts;
import dev.engine_room.flywheel.backend.actor.ActorMesh;
import dev.engine_room.flywheel.backend.actor.ActorPose;
import dev.engine_room.flywheel.backend.actor.ActorRenderer;
import dev.engine_room.flywheel.lib.util.ShadersModHelper;
import io.github.tt432.eyelib.bridge.client.RenderEntityParams;
import io.github.tt432.eyelib.bridge.client.render.adapter.RenderPorts;
import io.github.tt432.eyelib.bridge.client.render.bake.BakedModel;
import io.github.tt432.eyelib.bridge.client.render.skinning.SkinningSession;
import io.github.tt432.eyelib.mixin.LivingEntityRendererAccessor;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.GameShuttingDownEvent;
import net.neoforged.neoforge.client.event.AddClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.slf4j.Logger;

import java.util.IdentityHashMap;
import java.util.Set;
import java.util.HashSet;

/** Client-only. Never changes the entity flags, the resource loaders or Eyelib's global render ports. */
final class DokiAic {
    static final Logger LOG = LogUtils.getLogger();
    private static final boolean HOST = Boolean.getBoolean("dokimobs.aic.host");
    private static DokiAic instance;
    private final SessionParts skins = new SessionParts(Dokimobs.SKIN);
    private final IdentityHashMap<BakedModel, DokiSkinPose.Rig> rigs = new IdentityHashMap<>();
    private final ActorPose skinPalette = new ActorPose();
    private long skinDraws, skinHost, mismatched;
    private final IdentityHashMap<BakedModel, Geometry> models = new IdentityHashMap<>();
    private final Set<String> warnings = new HashSet<>();
    private final Session session = new Session();
    private Object level;
    private ActorRenderer renderer;
    private boolean world;
    private long frame;
    private long uploads, releases, draws, fallbacks, parts, vertices;

    public DokiAic(IEventBus modBus) {
        modBus.addListener(AddClientReloadListenersEvent.class, e -> e.addListener(
                Identifier.fromNamespaceAndPath("dokimobs_aic", "actor_meshes"),
                (PreparableReloadListener) (state, worker, barrier, game) ->
                        barrier.wait(Boolean.TRUE).thenRunAsync(this::release, game)));
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(GameShuttingDownEvent.class, event -> release());
        bus.addListener(RenderFrameEvent.Pre.class, event -> {
            world = false;
            frame++;
            var current = Minecraft.getInstance().level;
            if (level != current) {
                release();
                level = current;
            }
            if (frame % 60 == 0) rigs.values().removeIf(rig -> frame - rig.used > 180);
            if (frame % 60 == 0) models.values().removeIf(mesh -> {
                if (frame - mesh.used <= 180) return false;
                mesh.close();
                return true;
            });
        });
        bus.addListener(RenderLevelStageEvent.AfterOpaqueBlocks.class, event ->
                world = !HOST && !ShadersModHelper.isShaderPackInUse());
        bus.addListener(RenderLevelStageEvent.AfterOpaqueFeatures.class, event -> world = false);
        instance = this;
    }

    private void release() {
        world = false;
        skins.releaseMeshes();
        rigs.clear();
        models.values().forEach(Geometry::close);
        models.clear();
        if (renderer != null) renderer.close();
        renderer = null;
        warnings.clear();
    }

    static void submit(RenderLivingEvent.Pre<?, ?, ?> event, LivingEntity entity) {
        var client = instance;
        if (client == null || entity.level() != client.level || event.isCanceled()) return;
        var target = client.skins.entityTarget(entity.getUUID());
        var skin = target == null ? null : client.skins.get(target);
        if (!client.world && skin == null) return;
        var state = event.getRenderState();
        if (state.isInvisible || state.outlineColor != 0) return;
        var mc = Minecraft.getInstance();
        if (client.renderer == null) client.renderer = new ActorRenderer();
        // Share the original tick, pose, overlay, effects, attachment and deduplication stages.
        int overlay = LivingEntityRenderer.getOverlayCoords(state,
                ((LivingEntityRendererAccessor) event.getRenderer()).callGetWhiteOverlayProgress(state));
        var sink = new DokiSink(client, event.getSubmitNodeCollector(), target, skin);
        var params = new RenderEntityParams(entity, mc.renderBuffers().bufferSource(), sink, event.getPoseStack(),
                state.lightCoords, event.getPartialTick(), overlay);
        if (RenderPorts.get().renderEntityPort().render(params)) event.setCanceled(true);
    }

    DokiSkinPose.Rig rig(BakedModel host) {
        var rig = rigs.computeIfAbsent(host, DokiSkinPose.Rig::new);
        rig.used = frame;
        return rig;
    }

    void mismatch() {
        // Session compatibility is transient. Keep the counters in memory only.
        mismatched++;
        fallbacks++;
    }

    void drawSkin(Identifier target, DokiSkinPose pose, RenderPipeline pipeline, VertexConsumer consumer) {
        if (skins.get(target) != pose.model) return;
        if (world && supports(pipeline)) {
            pose.write(skinPalette, null);
            var image = Minecraft.getInstance().getTextureManager().getTexture(pose.model.texture());
            skinDraws += renderer.draw(pose.model.mesh(), skinPalette, frame, pipeline, image);
        } else {
            pose.write(skinPalette, consumer);
            skinHost++;
        }
    }

    public record SkinStats(SessionParts.Stats residency, long gpu, long host, long incompatible) {}

    public static SkinStats skinStats() {
        return new SkinStats(instance.skins.stats(), instance.skinDraws, instance.skinHost, instance.mismatched);
    }

    boolean supports(RenderPipeline pipeline) {
        return world && pipeline.getStencilTest().isEmpty() && renderer.supports(pipeline);
    }

    void fallback(String reason) {
        fallbacks++;
        if (warnings.add(reason)) LOG.info("DokiMobs keeps Eyelib geometry for {}", reason);
    }

    void write(RenderPipeline pipeline, Identifier texture, RunnableWriter writer) {
        if (renderer == null || session.busy) {
            fallback("nested or expired pass");
            writer.accept(null);
            return;
        }
        session.busy = true;
        try {
            writer.accept(session);
            var mesh = session.active;
            if (mesh == null) {
                fallback("host vertex writer");
                return;
            }
            var image = Minecraft.getInstance().getTextureManager().getTexture(texture);
            int submitted = renderer.draw(mesh.buffer, session.pose, frame, pipeline, image);
            draws += submitted;
            parts += mesh.buffer.partCount();
            vertices += mesh.buffer.vertexCount();
        } finally {
            session.active = null;
            session.busy = false;
        }
    }

    @FunctionalInterface
    interface RunnableWriter {
        void accept(SkinningSession capture);
    }

    private final class Session implements SkinningSession {
        private final ActorPose pose = new ActorPose();
        private Geometry active;
        private boolean busy;

        @Override
        public boolean begin(BakedModel model, float[] color, int overlay, int light) {
            if (active != null) throw new IllegalStateException("Multiple models in one writer");
            var mesh = models.computeIfAbsent(model, DokiAic.this::bake);
            if (mesh == null) return false;
            active = mesh;
            mesh.used = frame;
            pose.reset(mesh.buffer.partCount(), channel(color, 0), channel(color, 1), channel(color, 2),
                    channel(color, 3), light, overlay);
            return true;
        }

        private static float channel(float[] color, int index) {
            return color == null ? 1 : Math.clamp(color[index], 0f, 1f);
        }

        @Override
        public void appendBone(int id, Matrix4f transform, Matrix3f normal) {
            int slot = active.slots.get(id);
            if (slot >= 0) pose.set(slot, transform, normal);
        }

        @Override
        public void markVisible(int id) {
            int slot = active.slots.get(id);
            if (slot >= 0) pose.show(slot);
        }
    }

    private Geometry bake(BakedModel model) {
        var slots = new Int2IntOpenHashMap();
        slots.defaultReturnValue(-1);
        var bones = new java.util.ArrayList<BakedModel.BakedBone>();
        for (var entry : model.bones().int2ObjectEntrySet()) {
            var bone = entry.getValue();
            if (bone.vertexSize() == 0) continue;
            if ((bone.vertexSize() & 3) != 0) return null;
            slots.put(entry.getIntKey(), bones.size());
            bones.add(bone);
        }
        if (bones.isEmpty()) return null;
        var counts = bones.stream().mapToInt(BakedModel.BakedBone::vertexSize).toArray();
        var mesh = new ActorMesh(counts, (slot, out) -> {
            var bone = bones.get(slot);
            var p = bone.position();
            var n = bone.normal();
            for (int i = 0, j = 0; i < bone.vertexSize(); i++, j += 3) {
                out.vertex(p[j], p[j + 1], p[j + 2], -1, bone.u()[i], bone.v()[i], n[j], n[j + 1], n[j + 2]);
            }
        });
        uploads++;
        LOG.debug("DokiMobs Flywheel mesh parts={} vertices={}", mesh.partCount(), mesh.vertexCount());
        return new Geometry(slots, mesh);
    }

    private final class Geometry implements AutoCloseable {
        final Int2IntOpenHashMap slots;
        final ActorMesh buffer;
        long used;

        Geometry(Int2IntOpenHashMap slots, ActorMesh buffer) {
            this.slots = slots;
            this.buffer = buffer;
        }

        @Override
        public void close() {
            buffer.close();
            releases++;
        }
    }
}
//?}
