package dev.engine_room.flywheel.actorcheck;

import java.util.Arrays;

import io.github.tt432.dokimobs.TempVariantSetting;
import io.github.tt432.dokimobs.data.DokiData;
import io.github.tt432.eyelib.bridge.attachment.dataattach.mc.DataAttachmentHelper;
import io.github.tt432.eyelib.bridge.client.render.adapter.ExtractedEntityStates;

import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;

import static dev.engine_room.flywheel.actorcheck.Control.*;

public final class ClientScene {
	private static final int[] MASK = {5, 7, 13, 13, 0};
	private static final String[] WAIT = {"ready", "applied", "flipped", "flipped", "vanilla"};
	private static final String[] SHOTS = {"initial", "converted", "flipped", "reloaded", "vanilla"};
	private final LivingEntity[] shown = new LivingEntity[4];
	private int phase, frames, stable, seen, canceled, enabled, duplicates, total;
	private boolean capture;
	private long frameStart;
	private int checkedFrames;
	private int shadowMask, shadowEvents, shadowDuplicates;

	@SubscribeEvent
	public void begin(RenderFrameEvent.Pre event) {
		shadowMask = 0;
		// GUI and loading screens can suppress sampling but still submit entity events.
		seen = canceled = enabled = 0;
		Arrays.fill(shown, null);
		if (MODE.equals("flywheel")) frameStart = counter("draws");
	}

	@SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
	public void observe(RenderLivingEvent.Pre<?, ?, ?> event) {
		var actor = ExtractedEntityStates.get(event.getRenderState());
		if (actor == null || !actor.hasCustomName()) return;
		int i = switch (actor.getCustomName().getString()) {
			case "aic_styled" -> 0;
			case "aic_center" -> 1;
			case "aic_color" -> 2;
			case "aic_plain" -> 3;
			default -> -1;
		};
		if (i < 0) return;
		int bit = 1 << i;
		if (ActorViewer.shadowPass()) {
			if ((shadowMask & bit) != 0) shadowDuplicates++;
			shadowMask |= bit;
			shadowEvents++;
			return;
		}
		if ((seen & bit) != 0) duplicates++;
		seen |= bit;
		shown[i] = actor;
		if (event.isCanceled()) canceled |= bit;
		var data = DataAttachmentHelper.getOrNull(DokiData.DOKI.get(), actor);
		if (data != null && data.doki()) enabled |= bit;
	}

	boolean frame(Minecraft mc) {
		mc.options.hideGui = true;
		try {
			return sample(mc);
		} finally {
			seen = canceled = enabled = 0;
			Arrays.fill(shown, null);
		}
	}

	private long counter(String name) {
		try {
			var type = Class.forName("io.github.tt432.dokimobs.DokiAic");
			var instance = type.getDeclaredField("instance");
			var field = type.getDeclaredField(name);
			instance.setAccessible(true);
			field.setAccessible(true);
			return field.getLong(instance.get(null));
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private long previous, beforeReload, oldReleases;
	private java.util.concurrent.CompletableFuture<Void> reload;
	private void stats() {
		if (MODE.equals("baseline")) return;
		long draws = counter("draws");
		LOG.info("DOKI_AIC phase={} uploads={} releases={} draws={} parts={} vertices={} fallbacks={}",
				phase, counter("uploads"), counter("releases"), draws, counter("parts"), counter("vertices"), counter("fallbacks"));
		if (MODE.equals("flywheel")) {
			if (phase == 4) {
				check(draws - previous < stable, "Flywheel drew vanilla actors");
				check(counter("releases") == counter("uploads"), "Actor mesh retained after last user");
			} else {
				check(draws - previous >= stable, "No Flywheel submission");
				check(counter("uploads") < 24, "Geometry uploaded every render");
			}
			if (phase == 2) {
				beforeReload = counter("uploads");
				oldReleases = counter("releases");
			}
			if (phase == 3) {
				check(counter("releases") > oldReleases && counter("releases") >= beforeReload, "Reload retained stale mesh");
				check(counter("uploads") > beforeReload, "No replacement geometry");
			}
		} else if (MODE.equals("host")) check(draws == 0, "Flywheel drew while disabled");
		previous = draws;
	}

	private boolean sample(Minecraft mc) {
		if (!has("scene." + WAIT[phase])) return false;
		if (reload != null) {
			if (!reload.isDone()) return false;
			reload.join();
			reload = null;
		}
		frames++;
		if (frames % 100 == 0) LOG.info("AIC_SCENE waiting phase={} seen={} flags={} canceled={} stable={} duplicates={}",
				phase, seen, enabled, canceled, stable, duplicates);
		check(frames < 700, "Could not get stable actors at phase " + phase);
		if (seen != 15 || enabled != MASK[phase] || canceled != MASK[phase]) {
			stable = 0;
			return false;
		}
		check(TempVariantSetting.isDokiManaged(shown[0]) && TempVariantSetting.isDokiManaged(shown[2]), "Expected pack models");
		if (((Sheep)shown[2]).getColor() != (phase >= 2 ? DyeColor.LIME : DyeColor.RED)) return false;
		stable++;
		if (stable > 8 && MODE.equals("flywheel")) {
			// Bundled 0.3.18 models have one wolf pass and two sheep passes.
			long expected = Integer.bitCount(enabled & 3) + 2L * Integer.bitCount(enabled & 12);
			long actual = counter("draws") - frameStart;
			check(actual == expected, "Expected " + expected + " draws, got " + actual + " in phase " + phase);
			check(counter("fallbacks") == 0, "Unexpected writer fallback");
			checkedFrames++;
		}
		if (stable < (phase == 1 ? 120 : phase == 4 ? 250 : 64)) return false;
		if (!capture) {
			capture = true;
			ActorViewer.capture(mc, SHOTS[phase]);
			return false;
		}
		if (!has("captured." + SHOTS[phase])) return false;
		LOG.info("AIC_SCENE phase={} frames={} stable={} shown={} flags={} replaced={} duplicates={}",
				phase, frames, stable, seen, enabled, canceled, duplicates);
		stats();
		total += stable;
		switch (phase++) {
			case 0 -> {
				var target = shown[1];
				var hit = new EntityHitResult(target, target.getBoundingBox().getCenter());
				check(mc.gameMode.interact(mc.player, target, hit, InteractionHand.MAIN_HAND).consumesAction(), "Dust not accepted");
			}
			case 1 -> signal("scene.color");
			case 2 -> reload = mc.reloadResourcePacks();
			case 3 -> signal("scene.final");
			case 4 -> {
				check(duplicates == 0, "Repeated living event for one actor");
				LOG.info("AIC_SCENE shadows={} repeated={}", shadowEvents, shadowDuplicates);
				check(shadowDuplicates == 0, "Repeated shadow event for one actor");
				LOG.info("AIC_SCENE PASS frames={} mode={} duplicates={} checked={}", total, MODE, duplicates, checkedFrames);
				return true;
			}
		}
		capture = false;
		stable = frames = 0;
		return false;
	}
}
