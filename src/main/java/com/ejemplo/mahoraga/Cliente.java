package com.ejemplo.mahoraga;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

@Mod.EventBusSubscriber(modid = MahoragaMod.ID, value = Dist.CLIENT)
public class Cliente {
    static boolean activo, bloqueando, saltando, quake;
    static int modo, sacudida, recargaDash, colorDestello, ticksDestello;

    static void destello(int color, int ticks) {
        colorDestello = color;
        ticksDestello = ticks;
    }

    // Destellos de pantalla e icono del modo
    @SubscribeEvent
    public static void pantalla(RenderGuiEvent.Post ev) {
        var g = ev.getGuiGraphics();
        int ancho = g.guiWidth(), alto = g.guiHeight();
        if (ticksDestello > 0) g.fill(0, 0, ancho, alto, colorDestello);
        if (!activo) return;
        int color = modo == 0 ? 0xFFE03020 : modo == 1 ? 0xFF30E050 : 0xFF3070FF;
        g.drawCenteredString(Minecraft.getInstance().font, "\u2739", ancho / 2, alto - 62, color);
    }

    static KeyMapping tecla(String nombre, int codigo) {
        return new KeyMapping(nombre, InputConstants.Type.KEYSYM, codigo, "Mahoraga");
    }

    static final KeyMapping MODO = tecla("Activar modo Mahoraga", GLFW.GLFW_KEY_V);
    static final KeyMapping PUMMEL = tecla("Divine Pummel", GLFW.GLFW_KEY_1);
    static final KeyMapping PITCH = tecla("Ground Pitch", GLFW.GLFW_KEY_2);
    static final KeyMapping QUAKE = tecla("Earthquake", GLFW.GLFW_KEY_3);
    static final KeyMapping CUARTO = tecla("Ataque 4", GLFW.GLFW_KEY_4);
    static final KeyMapping RUEDA = tecla("Girar rueda", GLFW.GLFW_KEY_G);
    static final KeyMapping CONFIRMAR = tecla("Confirmar modo", GLFW.GLFW_KEY_R);
    static final KeyMapping DASH = tecla("Dash", GLFW.GLFW_KEY_Q);
    static final KeyMapping BLOQUEO = tecla("Bloquear", GLFW.GLFW_KEY_F);

    @Mod.EventBusSubscriber(modid = MahoragaMod.ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static class Registro {
        @SubscribeEvent
        public static void registrar(RegisterKeyMappingsEvent ev) {
            for (KeyMapping k : new KeyMapping[]{MODO, PUMMEL, PITCH, QUAKE, CUARTO, RUEDA, CONFIRMAR, DASH, BLOQUEO}) {
                ev.register(k);
            }
        }
    }

    static void enviar(int id) {
        MahoragaMod.CANAL.sendToServer(new MahoragaMod.Accion(id));
    }

    static void estado(boolean a, int m) {
        activo = a;
        modo = m;
        if (!a) bloqueando = saltando = quake = false;
    }

    static boolean pulsada(KeyMapping k) {
        boolean si = false;
        while (k.consumeClick()) si = true;
        return si;
    }

    @SubscribeEvent
    public static void salir(ClientPlayerNetworkEvent.LoggingOut ev) {
        estado(false, 0);
    }

    // En modo Defensa el clic izquierdo es el Parry
    @SubscribeEvent
    public static void clic(InputEvent.InteractionKeyMappingTriggered ev) {
        if (activo && modo == 1 && ev.isAttack()) {
            ev.setCanceled(true);
            ev.setSwingHand(false);
            enviar(12);
        }
    }

    // Temblor de cámara
    @SubscribeEvent
    public static void camara(ViewportEvent.ComputeCameraAngles ev) {
        if (sacudida <= 0) return;
        double t = Minecraft.getInstance().player.tickCount + ev.getPartialTick();
        ev.setRoll(ev.getRoll() + (float) (Math.sin(t * 2.3) * sacudida * 0.25));
        ev.setPitch(ev.getPitch() + (float) (Math.cos(t * 3.1) * sacudida * 0.15));
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent ev) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null) return;

        // START: se anulan las teclas de Minecraft antes de que las use
        if (ev.phase == TickEvent.Phase.START) {
            if (activo) {
                for (int i = 0; i < 4; i++) pulsada(mc.options.keyHotbarSlots[i]);
                pulsada(mc.options.keyDrop);
                pulsada(mc.options.keySwapOffhand);
            }
            return;
        }

        if (sacudida > 0) sacudida--;
        if (ticksDestello > 0) ticksDestello--;
        if (recargaDash > 0) recargaDash--;
        if (pulsada(MODO)) enviar(0);

        boolean b = activo && mc.screen == null && BLOQUEO.isDown();
        if (b != bloqueando) { bloqueando = b; enviar(b ? 8 : 9); }
        boolean s = activo && mc.screen == null && mc.options.keyJump.isDown();
        if (s != saltando) { saltando = s; enviar(s ? 10 : 11); }
        if (quake && !QUAKE.isDown()) { quake = false; enviar(4); }

        boolean k1 = pulsada(PUMMEL), k2 = pulsada(PITCH), k3 = pulsada(QUAKE), k4 = pulsada(CUARTO);
        boolean g = pulsada(RUEDA), r = pulsada(CONFIRMAR), q = pulsada(DASH);
        if (!activo) return;

        if (k1) enviar(1);
        if (k2) enviar(2);
        if (k3) { quake = true; enviar(3); }
        if (k4) enviar(5);
        if (g) enviar(6);
        if (r) enviar(7);
        if (q && recargaDash == 0 && !bloqueando) dash(p);
    }

    static void dash(LocalPlayer p) {
        Vec3 frente = Vec3.directionFromRotation(0, p.getYRot());
        Vec3 izquierda = new Vec3(frente.z, 0, -frente.x);
        Vec3 dir = frente.scale(p.input.forwardImpulse).add(izquierda.scale(p.input.leftImpulse));
        if (dir.lengthSqr() < 0.01) dir = frente;
        dir = dir.normalize().scale(1.3);
        p.setDeltaMovement(dir.x, p.getDeltaMovement().y, dir.z);
        recargaDash = 30;
        enviar(p.input.forwardImpulse > 0 ? 14 : 13);
    }
}
