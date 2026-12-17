package com.ejemplo.mahoraga;

import dev.kosmx.playerAnim.api.layered.IAnimation;
import dev.kosmx.playerAnim.api.layered.KeyframeAnimationPlayer;
import dev.kosmx.playerAnim.api.layered.ModifierLayer;
import dev.kosmx.playerAnim.api.layered.modifier.AbstractFadeModifier;
import dev.kosmx.playerAnim.core.util.Ease;
import dev.kosmx.playerAnim.minecraftApi.PlayerAnimationAccess;
import dev.kosmx.playerAnim.minecraftApi.PlayerAnimationFactory;
import dev.kosmx.playerAnim.minecraftApi.PlayerAnimationRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@Mod.EventBusSubscriber(modid = MahoragaMod.ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public class Animaciones {
    static final ResourceLocation CAPA = new ResourceLocation(MahoragaMod.ID, "ataques");

    static final ResourceLocation POSTURA = new ResourceLocation(MahoragaMod.ID, "postura");

    @SubscribeEvent
    public static void preparar(FMLClientSetupEvent ev) {
        PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(CAPA, 1500,
                jugador -> new ModifierLayer<IAnimation>());
        PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(POSTURA, 500,
                jugador -> new ModifierLayer<IAnimation>());
    }

    // nombre vacío = detener
    @SuppressWarnings("unchecked")
    static void reproducir(int idEntidad, String nombre) {
        var mundo = Minecraft.getInstance().level;
        if (mundo == null || !(mundo.getEntity(idEntidad) instanceof AbstractClientPlayer jugador)) return;
        boolean postura = nombre.startsWith("postura_");
        if (postura) nombre = nombre.equals("postura_on") ? "postura" : "";
        var capa = (ModifierLayer<IAnimation>) PlayerAnimationAccess.getPlayerAssociatedData(jugador)
                .get(postura ? POSTURA : CAPA);
        if (capa == null) return;

        var datos = nombre.isEmpty() ? null
                : PlayerAnimationRegistry.getAnimation(new ResourceLocation(MahoragaMod.ID, nombre));
        capa.replaceAnimationWithFade(AbstractFadeModifier.standardFadeIn(2, Ease.INOUTSINE),
                datos == null ? null : new KeyframeAnimationPlayer(datos));
    }
}
