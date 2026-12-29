package dev.engine_room.flywheel.actorcheck;

import java.util.Set;

import io.github.tt432.dokimobs.data.DokiData;
import io.github.tt432.dokimobs.data.EntityDokiData;
import io.github.tt432.dokimobs.item.DokimobsItems;
import io.github.tt432.eyelib.bridge.attachment.dataattach.mc.DataAttachmentHelper;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.Heightmap;

import static dev.engine_room.flywheel.actorcheck.Control.*;

final class ServerScene {
	ServerScene() {
		// A random Doki in the distance would keep one mesh live after our last actor is reset.
		net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
				net.neoforged.neoforge.event.entity.EntityJoinLevelEvent.class, event -> {
					if (event.getEntity() instanceof Mob mob && !mob.hasCustomName()) event.setCanceled(true);
				});
	}

	private int age, phase;
	private Mob center, styled;
	private Sheep colored, plain;

	private static <T extends Mob> T spawn(ServerLevel level, EntityType<T> type, String id,
			double x, double y, double z, boolean doki) {
		var animal = type.create(level, EntitySpawnReason.COMMAND);
		check(animal != null, "Cannot create " + type);
		animal.setNoAi(true);
		animal.setPersistenceRequired();
		animal.snapTo(x, y, z, 180, 0);
		animal.setYBodyRot(180);
		animal.setYHeadRot(180);
		animal.setCustomName(Component.literal("aic_" + id));
		check(level.addFreshEntity(animal), "Cannot insert " + id);
		EntityDokiData.setDoki(animal, doki);
		return animal;
	}

	private static boolean changed(Mob entity) {
		return DataAttachmentHelper.getOrNull(DokiData.DOKI.get(), entity).doki();
	}

	void tick(ServerPlayer player) {
		if (++age < 15) return;
		ServerLevel level = player.level();
		if (center == null) {
			double y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, 0, 0);
			check(player.teleportTo(level, .5, y, .5, Set.of(), 0, 12, true), "Cannot place viewer");
			player.setInvulnerable(true);
			styled = spawn(level, EntityType.WOLF, "styled", 2.15, y, 3.85, true);
			center = spawn(level, EntityType.WOLF, "center", .5, y, 3.15, false);
			colored = spawn(level, EntityType.SHEEP, "color", -.95, y, 3.85, true);
			plain = spawn(level, EntityType.SHEEP, "plain", -2.4, y, 4.05, false);
			colored.setColor(DyeColor.RED);
			plain.setColor(DyeColor.BLUE);
			player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(DokimobsItems.MOE_DUST.get(), 2));
			signal("scene.ready");
			return;
		}
		check(styled.isAlive() && center.isAlive() && colored.isAlive() && plain.isAlive(), "Actor lost");
		if (phase == 0 && changed(center)) {
			check(changed(styled) && changed(colored) && !changed(plain), "Crossed instance boundary");
			check(player.getMainHandItem().getCount() == 1, "Moe Dust not consumed once");
			phase++;
			LOG.info("AIC_SCENE interaction=true remaining=1");
			signal("scene.applied");
		} else if (phase == 1 && has("scene.color")) {
			colored.setColor(DyeColor.LIME);
			styled.setYHeadRot(130);
			EntityDokiData.setDoki(plain, true);
			EntityDokiData.setDoki(center, false);
			phase++;
			signal("scene.flipped");
		} else if (phase == 2 && has("scene.final")) {
			check(!changed(center) && changed(styled) && changed(colored) && changed(plain), "Variant swap drifted");
			EntityDokiData.setDoki(plain, false);
			EntityDokiData.setDoki(styled, false);
			EntityDokiData.setDoki(colored, false);
			phase++;
			signal("scene.vanilla");
		}
	}

	void verify() {
		check(phase == 3 && !changed(center) && !changed(styled) && !changed(plain) && !changed(colored),
				"Server variants did not return to vanilla");
	}
}
