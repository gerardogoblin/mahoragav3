package com.ejemplo.mahoraga;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

public class Efectos {
    // Ataque = rojo, Defensa = verde, Especial = azul
    static final Vector3f[] COLORES = {
            new Vector3f(0.9f, 0.15f, 0.1f), new Vector3f(0.2f, 0.9f, 0.3f), new Vector3f(0.2f, 0.45f, 1f)};

    static void p(ServerLevel l, ParticleOptions tipo, Vec3 pos, int n, double radio, double vel) {
        l.sendParticles(tipo, pos.x, pos.y, pos.z, n, radio, radio, radio, vel);
    }

    static void sonido(ServerLevel l, Vec3 pos, SoundEvent s, float vol, float tono) {
        l.playSound(null, pos.x, pos.y, pos.z, s, SoundSource.PLAYERS, vol, tono);
    }

    static ParticleOptions suelo(ServerLevel l, Vec3 pos) {
        var estado = l.getBlockState(BlockPos.containing(pos.x, pos.y - 0.5, pos.z));
        return estado.isAir() ? ParticleTypes.CLOUD : new BlockParticleOption(ParticleTypes.BLOCK, estado);
    }

    static void anillo(ServerLevel l, Vec3 centro, double radio, ParticleOptions tipo) {
        int puntos = (int) (radio * 10) + 8;
        for (int i = 0; i < puntos; i++) {
            double a = Math.PI * 2 * i / puntos;
            p(l, tipo, centro.add(Math.cos(a) * radio, 0.1, Math.sin(a) * radio), 2, 0.05, 0.05);
        }
    }

    static void impacto(ServerLevel l, Vec3 pos, double radio) {
        ParticleOptions tierra = suelo(l, pos);
        p(l, tierra, pos.add(0, 0.2, 0), 60, radio / 3, 0.3);
        anillo(l, pos, radio, tierra);
        p(l, ParticleTypes.EXPLOSION, pos.add(0, 0.5, 0), 2, 0.4, 0);
        p(l, ParticleTypes.CAMPFIRE_COSY_SMOKE, pos, 8, radio / 3, 0.02);
    }

    static final Vector3f ORO = new Vector3f(0.83f, 0.66f, 0.22f);

    // Rueda dorada; color >= 0 la tiñe por un instante al cambiar de modo
    static void rueda(ServerPlayer jugador, int color, double giro) {
        Vec3 frente = Vec3.directionFromRotation(0, jugador.getYRot());
        Vec3 centro = jugador.position().add(0, jugador.getBbHeight() + 0.9, 0).subtract(frente.scale(0.25));
        dibujarRueda(jugador.serverLevel(), centro, frente, 0.6, color < 0 ? ORO : COLORES[color], giro, 0.7f);
    }

    static void dibujarRueda(ServerLevel l, Vec3 centro, Vec3 frente, double radio, Vector3f color,
                             double giro, float grosor) {
        var polvo = new DustParticleOptions(color, grosor);
        Vec3 lado = new Vec3(-frente.z, 0, frente.x);
        for (int i = 0; i < 24; i++) {
            double a = Math.PI * 2 * i / 24 + giro;
            p(l, polvo, centro.add(lado.scale(Math.cos(a) * radio)).add(0, Math.sin(a) * radio, 0), 1, 0, 0);
        }
        for (int i = 0; i < 8; i++) {
            double a = Math.PI * 2 * i / 8 + giro;
            for (double r = radio * 0.25; r <= radio * 1.35; r += radio / 3.5) {
                p(l, polvo, centro.add(lado.scale(Math.cos(a) * r)).add(0, Math.sin(a) * r, 0), 1, 0, 0);
            }
        }
    }

    static void linea(ServerLevel l, Vec3 a, Vec3 b, ParticleOptions tipo) {
        int n = (int) (a.distanceTo(b) * 4) + 1;
        for (int i = 0; i <= n; i++) p(l, tipo, a.lerp(b, (double) i / n), 1, 0, 0);
    }

    // Remolino blanco de los golpes giratorios
    static void remolino(ServerLevel l, Vec3 centro, double radio) {
        for (int i = 0; i < 40; i++) {
            double a = Math.PI * 2 * i / 40;
            p(l, ParticleTypes.CLOUD, centro.add(Math.cos(a) * radio, Math.sin(a * 2) * 0.25, Math.sin(a) * radio), 1, 0, 0);
            if (i % 8 == 0) p(l, ParticleTypes.SWEEP_ATTACK, centro.add(Math.cos(a) * radio, 0, Math.sin(a) * radio), 1, 0, 0);
        }
    }
}
