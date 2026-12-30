package io.github.tt432.dokimobs;


import io.github.tt432.dokimobs.config.DokimobsConfig;
import io.github.tt432.dokimobs.data.DokiData;
import io.github.tt432.dokimobs.item.DokimobsItems;
//? if modern {
import dev.engine_room.flywheel.api.skin.EntitySkinHost;
import io.github.tt432.eyelib.bridge.attachment.dataattach.mc.DataAttachmentHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
//?}
//? if legacy {
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
//?} else {
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
//?}

@Mod(Dokimobs.MOD_ID)
public class Dokimobs {

    public static final String MOD_ID = "dokimobs";
    //? if modern {
    public static final Identifier SKIN = Identifier.fromNamespaceAndPath(MOD_ID, "body");
    //?}

    //? if legacy {
    public Dokimobs() {
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, DokimobsConfig.CONFIG_SPEC);
        DokiData.init();
        DokimobsItems.init(FMLJavaModLoadingContext.get().getModEventBus());
    }
    //?} else {
    public Dokimobs(IEventBus bus, ModContainer container) {
        container.registerConfig(ModConfig.Type.COMMON, DokimobsConfig.CONFIG_SPEC);
        DokiData.init();
        DokimobsItems.init(bus);
        //? if modern {
        // The dedicated server has no client resource packs. Its authoritative inputs are the
        // living mob's synced flag and the operator's exact UUID binding, never a client claim.
        new EntitySkinHost(SKIN, e -> e instanceof LivingEntity && !(e instanceof Player), (entity, viewer) -> {
            var state = DataAttachmentHelper.getOrNull(DokiData.DOKI.get(), entity);
            return entity.isAlive() && state != null && state.doki();
        }).register();
        //?}
    }
    //?}
}
