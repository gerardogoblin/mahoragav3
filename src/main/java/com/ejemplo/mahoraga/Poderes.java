package com.ejemplo.mahoraga;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.BossEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeMod;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.*;

public class Poderes {
    // ===== Ajustes =====
    static final float ESCALA = 0.2f;          // daño de Shenanigans -> Minecraft
    static final boolean RITUAL = true;        // false = la barra no quita vida
    static final String[] MODOS = {"Ataque", "Defensa", "Especial"};
    static final String[] CUARTO = {"Takedown", "Adaptation", "World Slash"};

    static final UUID MOD_VELOCIDAD = UUID.fromString("6f1b7c2a-1d0e-4c55-9a1e-2b7b6f0a1c01");
    static final UUID MOD_ALCANCE = UUID.fromString("6f1b7c2a-1d0e-4c55-9a1e-2b7b6f0a1c02");

    static class Datos {
        int modo = 0, seleccion = 0, combo = 0;
        long ultimoGolpe, ocupado, parry, adaptar, inicioQuake = -1;
        boolean bloqueando, saltando, soltoATiempo;
        float ritual = 0.45f;
        double giro = 0;
        long destelloRueda;
        final Map<String, Long> cooldowns = new HashMap<>();
        final Map<String, Float> adaptado = new HashMap<>();
        final ServerBossEvent barra = new ServerBossEvent(Component.literal("Ritual"),
                BossEvent.BossBarColor.YELLOW, BossEvent.BossBarOverlay.PROGRESS);
    }

    static class Tarea {
        final ServerPlayer p; int faltan; final Runnable r;
        Tarea(ServerPlayer p, int faltan, Runnable r) { this.p = p; this.faltan = faltan; this.r = r; }
    }

    static final Map<UUID, Datos> ACTIVOS = new HashMap<>();
    static final List<Tarea> TAREAS = new ArrayList<>();
    static final List<Runnable> EMPUJES = new ArrayList<>();
    static final List<Roca> ROCAS = new ArrayList<>();

    // ===== Entrada de teclas =====
    static void accion(ServerPlayer p, int id) {
        if (id == 0) { alternar(p); return; }
        Datos d = ACTIVOS.get(p.getUUID());
        if (d == null) return;
        switch (id) {
            case 1 -> pummel(p, d);
            case 2 -> pitch(p, d);
            case 3 -> quake(p, d);
            case 4 -> {                                       // soltar Earthquake
                long t = ahora(p) - d.inicioQuake;
                if (d.inicioQuake >= 0 && t >= 15 && t <= 20) d.soltoATiempo = true;
            }
            case 5 -> cuarto(p, d);
            case 6 -> {                                       // G: girar la rueda
                d.seleccion = (d.seleccion + 1) % 3;
                aviso(p, "§eRueda: " + MODOS[d.seleccion] + " §7(R para confirmar)");
                sonido(p, SoundEvents.ENCHANTMENT_TABLE_USE, 1.6f);
                d.giro += Math.PI / 8;
                d.destelloRueda = ahora(p) + 8;
                Efectos.rueda(p, d.seleccion, d.giro);
            }
            case 7 -> {                                       // R: confirmar o cambio rápido
                if (d.seleccion == d.modo) d.seleccion = (d.modo + 1) % 3;
                cambiarModo(p, d, d.seleccion);
            }
            case 8 -> { d.bloqueando = true; MahoragaMod.animar(p, "bloqueo"); }
            case 9 -> { d.bloqueando = false; MahoragaMod.animar(p, ""); }
            case 13 -> MahoragaMod.animar(p, "dash");
            case 14 -> dashGolpe(p, d);
            case 10 -> d.saltando = true;
            case 11 -> d.saltando = false;
            case 12 -> {                                      // Parry (M1 en Defensa)
                if (d.modo == 1 && libre(p, d, "parry")) {
                    d.parry = ahora(p) + 7;
                    d.cooldowns.put("parry", ahora(p) + 14);
                    MahoragaMod.animar(p, "parry");
                    Efectos.anillo(p.serverLevel(), p.position().add(0, 1, 0), 1, ParticleTypes.CRIT);
                }
            }
        }
    }

    // ===== Utilidades =====
    static long ahora(ServerPlayer p) { return p.serverLevel().getGameTime(); }

    static void aviso(ServerPlayer p, String texto) {
        p.displayClientMessage(Component.literal(texto), true);
    }

    static void sonido(ServerPlayer p, net.minecraft.sounds.SoundEvent s, float tono) {
        Efectos.sonido(p.serverLevel(), p.position(), s, 1f, tono);
    }

    static void sacudir(ServerPlayer p, int ticks) {
        for (ServerPlayer otro : p.serverLevel().players()) {
            if (otro.distanceTo(p) < 24) MahoragaMod.enviar(otro, new MahoragaMod.Sacudida(ticks));
        }
    }

    static void luego(ServerPlayer p, int ticks, Runnable r) { TAREAS.add(new Tarea(p, ticks, r)); }

    static boolean libre(ServerPlayer p, Datos d, String clave) {
        long falta = d.cooldowns.getOrDefault(clave, 0L) - ahora(p);
        if (falta <= 0 || falta > 1200) return true;
        if (!clave.equals("parry")) aviso(p, "§c" + clave + ": " + (falta / 20 + 1) + "s");
        return false;
    }

    // Revisa que no estés en otro ataque y que la habilidad esté lista
    static boolean usar(ServerPlayer p, Datos d, String clave, int cooldown, int duracion) {
        if (ahora(p) < d.ocupado || !libre(p, d, clave)) return false;
        d.cooldowns.put(clave, ahora(p) + cooldown);
        d.ocupado = ahora(p) + duracion;
        p.swing(InteractionHand.MAIN_HAND, true);
        return true;
    }

    static Vec3 frente(ServerPlayer p) { return Vec3.directionFromRotation(0, p.getYRot()); }

    static List<LivingEntity> cerca(ServerPlayer p, Vec3 centro, double radio) {
        return p.serverLevel().getEntitiesOfClass(LivingEntity.class,
                new net.minecraft.world.phys.AABB(centro, centro).inflate(radio),
                e -> e != p && e.isAlive() && !e.isSpectator() && e.position().distanceTo(centro) <= radio);
    }

    static LivingEntity objetivo(ServerPlayer p, double alcance, double apertura) {
        Vec3 mirada = frente(p);
        return cerca(p, p.position(), alcance).stream()
                .filter(e -> p.hasLineOfSight(e)
                        && e.position().subtract(p.position()).multiply(1, 0, 1).normalize().dot(mirada) > apertura)
                .min(Comparator.comparingDouble(p::distanceToSqr)).orElse(null);
    }

    static void danar(ServerPlayer p, LivingEntity e, float original) {
        e.invulnerableTime = 0;
        e.hurt(p.damageSources().indirectMagic(p, p), original * ESCALA);
    }

    static void lanzar(LivingEntity e, Vec3 v) {
        e.setDeltaMovement(v);
        e.hurtMarked = true;
    }

    // Ragdoll de Visceral si está instalado; si no, empuje normal
    static void derribar(LivingEntity e, Vec3 v) {
        if (!Ragdoll.tirar(e, 50, v)) lanzar(e, v);
    }

    static void mover(LivingEntity e, Vec3 pos) {
        e.teleportTo(pos.x, pos.y, pos.z);
        e.fallDistance = 0;
        lanzar(e, Vec3.ZERO);
    }

    static void recargar(Datos d, float cantidad) { d.ritual = Math.min(1f, d.ritual + cantidad); }

    // ===== Modo y rueda =====
    static void alternar(ServerPlayer p) {
        if (ACTIVOS.containsKey(p.getUUID())) {
            apagar(p);
            aviso(p, "§7Modo Mahoraga desactivado");
            return;
        }
        Datos d = new Datos();
        ACTIVOS.put(p.getUUID(), d);
        if (RITUAL) d.barra.addPlayer(p);
        cambiarModo(p, d, 0);
        Efectos.impacto(p.serverLevel(), p.position(), 3);
        sonido(p, SoundEvents.ANVIL_LAND, 0.5f);
        sacudir(p, 12);
        MahoragaMod.animar(p, "transformar");
        MahoragaMod.animar(p, "postura_on");
    }

    static void apagar(ServerPlayer p) {
        Datos d = ACTIVOS.remove(p.getUUID());
        if (d == null) return;
        d.barra.removeAllPlayers();
        quitar(p, Attributes.ATTACK_SPEED, MOD_VELOCIDAD);
        quitar(p, ForgeMod.ENTITY_REACH.get(), MOD_ALCANCE);
        TAREAS.removeIf(t -> t.p.getUUID().equals(p.getUUID()));
        MahoragaMod.animar(p, "");
        MahoragaMod.animar(p, "postura_off");
        MahoragaMod.enviar(p, new MahoragaMod.Estado(false, 0));
    }

    static void quitar(ServerPlayer p, Attribute a, UUID id) {
        var inst = p.getAttribute(a);
        if (inst != null) inst.removeModifier(id);
    }

    static void poner(ServerPlayer p, Attribute a, UUID id, double extra) {
        quitar(p, a, id);
        var inst = p.getAttribute(a);
        if (inst != null) inst.addTransientModifier(
                new AttributeModifier(id, "mahoraga", extra, AttributeModifier.Operation.MULTIPLY_TOTAL));
    }

    static void cambiarModo(ServerPlayer p, Datos d, int modo) {
        d.modo = d.seleccion = modo;
        d.giro += Math.PI / 4;
        poner(p, ForgeMod.ENTITY_REACH.get(), MOD_ALCANCE, 0.5);   // alcance x1.5
        poner(p, Attributes.ATTACK_SPEED, MOD_VELOCIDAD, modo == 0 ? 0.6 : 0);
        MahoragaMod.enviar(p, new MahoragaMod.Estado(true, modo));
        aviso(p, "§6Modo " + MODOS[modo] + " §7(4: " + CUARTO[modo] + ")");
        sonido(p, SoundEvents.ANVIL_LAND, 1.4f);
        d.destelloRueda = ahora(p) + 8;
        Efectos.rueda(p, modo, d.giro);
    }

    // ===== 1: Divine Pummel (golpes en los ticks 16, 28, 38 y 50) =====
    static void pummel(ServerPlayer p, Datos d) {
        if (!usar(p, d, "Divine Pummel", 240, 58)) return;
        LivingEntity e = objetivo(p, 4.5, 0.5);
        MahoragaMod.animar(p, e == null ? "agarre_fallo" : "pummel");
        if (e == null) return;
        lanzar(p, frente(p).scale(0.5));
        for (int t = 1; t <= 50; t++) {
            final int tick = t;
            luego(p, t, () -> {
                if (!e.isAlive() || e.level() != p.level()) return;
                ServerLevel l = p.serverLevel();
                Vec3 delante = p.position().add(frente(p).scale(1.8));
                double alto = tick < 16 ? 0 : tick < 28 ? 2.4 - (tick - 16) * 0.12
                        : tick < 38 ? 2.2 : 1.4;
                if (tick < 50) mover(e, delante.add(0, alto, 0));
                if (tick == 16 || tick == 28 || tick == 38 || tick == 50) {
                    Vec3 punto = e.position().add(0, 1, 0);
                    Efectos.p(l, ParticleTypes.CRIT, punto, 25, 0.3, 0.5);
                    if (tick == 28 || tick == 38) Efectos.remolino(l, p.position().add(0, 1, 0), 2.2);
                    if (tick == 50) Efectos.impacto(l, delante, 2);
                    sonido(p, tick == 50 ? SoundEvents.GENERIC_EXPLODE : SoundEvents.IRON_GOLEM_ATTACK, 0.8f);
                    sacudir(p, tick == 50 ? 10 : 6);
                    danar(p, e, tick == 16 ? 3 : 4);
                    recargar(d, 0.03f);
                }
                if (tick == 50) derribar(e, frente(p).scale(2.2).add(0, 0.6, 0));
            });
        }
    }

    // ===== 2: Ground Pitch (arranca una roca y la lanza en el tick 40) =====
    static void pitch(ServerPlayer p, Datos d) {
        if (!p.onGround()) { aviso(p, "§cGround Pitch necesita suelo"); return; }
        if (!usar(p, d, "Ground Pitch", 400, 52)) return;
        MahoragaMod.animar(p, "pitch");
        ServerLevel l = p.serverLevel();
        var tierra = Efectos.suelo(l, p.position());
        var bloque = l.getBlockState(BlockPos.containing(p.getX(), p.getY() - 0.5, p.getZ()));
        var material = bloque.isAir() ? Blocks.STONE.defaultBlockState() : bloque;
        LivingEntity agarrado = objetivo(p, 3, 0.5);
        Roca roca = new Roca();
        luego(p, 10, () -> {
            Vec3 pie = p.position().add(frente(p).scale(1.2));
            roca.crear(l, pie, material);
            ROCAS.add(roca);
            Efectos.impacto(l, pie, 1.8);
            sonido(p, SoundEvents.GENERIC_EXPLODE, 1.4f);
            if (agarrado != null) danar(p, agarrado, 5);
        });
        for (int t = 11; t < 40; t++) {
            final int tick = t;
            luego(p, t, () -> {
                double sube = Math.min(1, (tick - 10) / 10.0);
                Vec3 pos = p.position().add(frente(p).scale(1.2 - sube)).add(0, sube * 3, 0);
                roca.mover(pos);
                if (agarrado != null && agarrado.isAlive()) mover(agarrado, pos);
                if (tick % 4 == 0) Efectos.p(l, tierra, pos, 12, 0.6, 0);
            });
        }
        luego(p, 40, () -> {
            LivingEntity blanco = objetivo(p, 30, 0.7);
            Vec3 destino = blanco != null && blanco != agarrado
                    ? blanco.getEyePosition() : p.getEyePosition().add(p.getLookAngle().scale(20));
            Vec3 inicio = p.position().add(0, 3, 0);
            sonido(p, SoundEvents.PLAYER_ATTACK_SWEEP, 0.5f);
            volar(p, inicio, destino.subtract(inicio).normalize().scale(1.3), tierra, agarrado, roca, 30);
        });
    }

    static void volar(ServerPlayer p, Vec3 pos, Vec3 v, net.minecraft.core.particles.ParticleOptions tierra,
                      LivingEntity agarrado, Roca roca, int vida) {
        ServerLevel l = p.serverLevel();
        Vec3 nueva = pos.add(v);
        roca.mover(nueva);
        if (agarrado != null && agarrado.isAlive()) mover(agarrado, nueva);
        Efectos.p(l, tierra, nueva, 10, 0.6, 0);
        boolean golpe = cerca(p, nueva, 2).stream().anyMatch(e -> e != agarrado);
        BlockPos en = BlockPos.containing(nueva);
        boolean pared = !l.getBlockState(en).getCollisionShape(l, en).isEmpty();
        if (golpe || pared || vida <= 0) {
            roca.quitar();
            Efectos.impacto(l, nueva, 3);
            Efectos.p(l, tierra, nueva, 120, 1.2, 0.3);
            Efectos.sonido(l, nueva, SoundEvents.GENERIC_EXPLODE, 1.5f, 0.8f);
            sacudir(p, 12);
            Set<LivingEntity> heridos = new HashSet<>(cerca(p, nueva, 3));
            if (agarrado != null && agarrado.isAlive()) heridos.add(agarrado);
            heridos.forEach(e -> { danar(p, e, 20); derribar(e, v.scale(0.8).add(0, 0.4, 0)); });
            return;
        }
        luego(p, 1, () -> volar(p, nueva, v, tierra, agarrado, roca, vida - 1));
    }

    // ===== 3: Earthquake (brillo, salto y golpe en el tick 16) =====
    static void quake(ServerPlayer p, Datos d) {
        if (!usar(p, d, "Earthquake", 300, 36)) return;
        d.inicioQuake = ahora(p);
        d.soltoATiempo = false;
        MahoragaMod.animar(p, "quake");
        ServerLevel l = p.serverLevel();
        for (int t = 2; t <= 14; t += 2) {
            luego(p, t, () -> Efectos.p(l, ParticleTypes.END_ROD, p.position().add(0, 1.4, 0), 14, 0.4, 0.05));
        }
        luego(p, 7, () -> lanzar(p, new Vec3(0, 0.45, 0).add(frente(p).scale(0.25))));
        luego(p, 13, () -> {
            Vec3 c = p.position().add(frente(p).scale(1.5));
            Efectos.linea(l, c.add(-3, 5, -1), c.add(2, -0.5, 1), ParticleTypes.END_ROD);
            Efectos.linea(l, c.add(-0.5, 6, 1), c.add(0.5, -0.5, -0.5), ParticleTypes.END_ROD);
        });
        luego(p, 16, () -> {
            Vec3 centro = p.position().add(frente(p).scale(1.8));
            Efectos.impacto(l, centro, 3);
            Efectos.anillo(l, centro, 3, ParticleTypes.CLOUD);
            Efectos.p(l, ParticleTypes.FLASH, centro.add(0, 0.5, 0), 1, 0, 0);
            sonido(p, SoundEvents.GENERIC_EXPLODE, 0.6f);
            sacudir(p, 12);
            cerca(p, centro, 3).forEach(e -> { danar(p, e, 12.5f); derribar(e, new Vec3(0, 0.25, 0)); recargar(d, 0.05f); });
        });
        luego(p, 24, () -> {
            d.inicioQuake = -1;
            if (!d.soltoATiempo) return;
            MahoragaMod.animar(p, "quake_onda");
            Vec3 centro = p.position().add(frente(p).scale(1.8));
            for (int r = 1; r <= 6; r++) {
                final int radio = r;
                luego(p, r, () -> Efectos.anillo(l, centro, radio, Efectos.suelo(l, centro)));
            }
            luego(p, 4, () -> {
                Efectos.impacto(l, centro, 5);
                sonido(p, SoundEvents.WARDEN_SONIC_BOOM, 0.6f);
                sacudir(p, 16);
                cerca(p, centro, 6).forEach(e -> { danar(p, e, 12.5f); derribar(e, new Vec3(0, 0.9, 0)); });
            });
        });
    }

    // ===== 4: depende del modo =====
    static void cuarto(ServerPlayer p, Datos d) {
        if (d.modo == 0) takedown(p, d);
        else if (d.modo == 1) adaptation(p, d);
        else worldSlash(p, d);
    }

    // Se agacha, embiste en línea recta y corta al pasar
    static void takedown(ServerPlayer p, Datos d) {
        if (!usar(p, d, "4", 300, 20)) return;
        MahoragaMod.animar(p, "takedown");
        LivingEntity e = objetivo(p, 20, 0.7);
        if (e == null) return;
        luego(p, 7, () -> {
            Vec3 salto = e.position().subtract(p.position());
            lanzar(p, salto.normalize().scale(Math.min(3, salto.length() / 3)).add(0, 0.15, 0));
            sonido(p, SoundEvents.PLAYER_ATTACK_SWEEP, 1.6f);
        });
        for (int t = 8; t <= 13; t++) {
            luego(p, t, () -> {
                Vec3 yo = p.position().add(0, 1, 0);
                Efectos.p(p.serverLevel(), ParticleTypes.CLOUD, yo, 10, 0.4, 0.02);
                Efectos.linea(p.serverLevel(), yo, yo.subtract(frente(p).scale(3)), ParticleTypes.WHITE_ASH);
            });
        }
        luego(p, 13, () -> {
            if (!e.isAlive() || p.distanceTo(e) > 5) return;
            d.cooldowns.put("4", ahora(p) + 140);
            danar(p, e, 12.5f);
            derribar(e, frente(p).scale(2.8).add(0, 0.4, 0));
            Efectos.p(p.serverLevel(), ParticleTypes.SWEEP_ATTACK, e.position().add(0, 1, 0), 10, 0.8, 0);
            Efectos.p(p.serverLevel(), ParticleTypes.CRIT, e.position().add(0, 1, 0), 40, 0.4, 0.8);
            sacudir(p, 10);
            recargar(d, 0.08f);
        });
    }

    static void adaptation(ServerPlayer p, Datos d) {
        if (!usar(p, d, "4", 100, 8)) return;
        d.adaptar = ahora(p) + 8;                                // ventana de 0.4 s
        MahoragaMod.animar(p, "adaptation");
    }

    static void worldSlash(ServerPlayer p, Datos d) {
        if (!usar(p, d, "4", 600, 55)) return;
        MahoragaMod.animar(p, "world_slash");
        ServerLevel l = p.serverLevel();
        for (int t = 20; t < 45; t += 2) {                       // viento negro y dorado
            final int tick = t;
            luego(p, t, () -> {
                Efectos.anillo(l, p.position().add(0, 0.2 + (tick % 8) * 0.2, 0), 2.5,
                        tick % 4 == 0 ? ParticleTypes.SMOKE : ParticleTypes.WAX_ON);
                Efectos.p(l, ParticleTypes.SQUID_INK, p.position().add(0, 1, 0), 6, 1.2, 0.05);
            });
        }
        luego(p, 24, () -> {
            MahoragaMod.enviar(p, new MahoragaMod.Destello(0x88FFC830, 8));
            sonido(p, SoundEvents.ENCHANTMENT_TABLE_USE, 0.5f);
        });
        luego(p, 41, () -> MahoragaMod.enviar(p, new MahoragaMod.Destello(0xDD000000, 3)));
        luego(p, 44, () -> MahoragaMod.enviar(p, new MahoragaMod.Destello(0xAAFFFFFF, 3)));
        luego(p, 45, () -> {
            Vec3 mira = p.getLookAngle();
            Set<LivingEntity> heridos = new HashSet<>();
            for (double r = 2; r <= 30; r++) {
                Vec3 punto = p.getEyePosition().add(mira.scale(r));
                Efectos.linea(l, punto.add(0, -2, 0), punto.add(0, 2, 0), ParticleTypes.END_ROD);
                if (r % 3 == 0) Efectos.p(l, ParticleTypes.SWEEP_ATTACK, punto, 3, 0.8, 0);
                heridos.addAll(cerca(p, punto.add(0, -1, 0), 1.5));
            }
            MahoragaMod.enviar(p, new MahoragaMod.Destello(0x77FF2000, 5));
            sonido(p, SoundEvents.WARDEN_SONIC_BOOM, 1.4f);
            sacudir(p, 20);
            heridos.forEach(e -> {
                // Con poca vida te remata
                boolean remate = e.getHealth() <= e.getMaxHealth() * 0.25f && e.getMaxHealth() <= 100;
                danar(p, e, remate ? 5000 : 40);
                Efectos.p(l, ParticleTypes.DAMAGE_INDICATOR, e.position().add(0, 1, 0), 25, 0.4, 0.3);
                derribar(e, mira.scale(1.2).add(0, 0.3, 0));
            });
        });
    }

    // Dash hacia adelante: golpea si alcanza a alguien
    static void dashGolpe(ServerPlayer p, Datos d) {
        if (ahora(p) < d.ocupado) return;
        MahoragaMod.animar(p, "dash_golpe");
        luego(p, 6, () -> {
            LivingEntity e = objetivo(p, 3.5, 0.5);
            Efectos.remolino(p.serverLevel(), p.position().add(frente(p)).add(0, 1, 0), 0.9);
            if (e == null) return;
            danar(p, e, 4);
            derribar(e, frente(p).scale(1).add(0, 0.3, 0));
            sonido(p, SoundEvents.IRON_GOLEM_ATTACK, 1.2f);
            sacudir(p, 6);
            recargar(d, 0.05f);
        });
    }

    // ===== Combo M1 =====
    @SubscribeEvent
    public static void alGolpear(LivingHurtEvent ev) {
        if (ev.getEntity() instanceof ServerPlayer victima) {      // reducción por adaptación
            Datos v = ACTIVOS.get(victima.getUUID());
            if (v != null) ev.setAmount(ev.getAmount() * (1 - v.adaptado.getOrDefault(ev.getSource().getMsgId(), 0f)));
        }
        if (!(ev.getSource().getEntity() instanceof ServerPlayer p)) return;
        Datos d = ACTIVOS.get(p.getUUID());
        if (d == null || !ev.getSource().is(DamageTypes.PLAYER_ATTACK)) return;

        LivingEntity e = ev.getEntity();
        if (ahora(p) - d.ultimoGolpe > 30) d.combo = 0;
        d.ultimoGolpe = ahora(p);
        d.combo++;
        recargar(d, 0.08f);
        Efectos.p(p.serverLevel(), ParticleTypes.SWEEP_ATTACK, e.position().add(0, 1, 0), 1, 0, 0);
        Efectos.p(p.serverLevel(), ParticleTypes.CRIT, e.position().add(0, 1, 0), 15, 0.3, 0.4);
        if (d.combo < 4) {
            MahoragaMod.animar(p, "golpe" + d.combo);
            return;
        }
        d.combo = 0;

        if (!p.onGround() && p.fallDistance > 0) {                 // downslam
            MahoragaMod.animar(p, "downslam");
            ev.setAmount(ev.getAmount() + 3);
            EMPUJES.add(() -> derribar(e, new Vec3(0, -1.8, 0)));
            Efectos.impacto(p.serverLevel(), e.position(), 2.5);
            sonido(p, SoundEvents.GENERIC_EXPLODE, 1f);
            sacudir(p, 10);
        } else if (d.saltando) {                                   // uppercut
            MahoragaMod.animar(p, "uppercut");
            EMPUJES.add(() -> derribar(e, new Vec3(0, 1.1, 0)));
            Efectos.p(p.serverLevel(), ParticleTypes.CLOUD, e.position(), 25, 0.4, 0.15);
            sonido(p, SoundEvents.ANVIL_LAND, 1.6f);
        } else {
            MahoragaMod.animar(p, "golpe4");
            Efectos.remolino(p.serverLevel(), p.position().add(0, 1, 0), 1.8);
            EMPUJES.add(() -> derribar(e, frente(p).scale(1.4).add(0, 0.45, 0)));
        }
    }

    // ===== Bloqueo, Parry y Adaptation =====
    @SubscribeEvent
    public static void alAtacar(LivingAttackEvent ev) {
        // Modo Especial: el 3er y 4to golpe rompen el escudo
        if (ev.getSource().getEntity() instanceof ServerPlayer a) {
            Datos da = ACTIVOS.get(a.getUUID());
            if (da != null && da.modo == 2 && da.combo >= 2) ev.getEntity().stopUsingItem();
        }
        if (!(ev.getEntity() instanceof ServerPlayer p)) return;
        Datos d = ACTIVOS.get(p.getUUID());
        if (d == null || ev.getSource().is(DamageTypes.INDIRECT_MAGIC)) return;
        var quien = ev.getSource().getEntity();

        if (ahora(p) < d.adaptar && (quien != null || ev.getSource().getDirectEntity() != null)) {
            ev.setCanceled(true);
            d.adaptar = 0;
            d.adaptado.merge(ev.getSource().getMsgId(), 0.35f, (x, y) -> Math.min(0.7f, x + y));
            p.heal(15 * ESCALA);
            d.ritual = 1f;
            d.cooldowns.put("4", ahora(p) + 40);
            d.giro += Math.PI / 4;
            Vec3 mira = frente(p);
            Efectos.dibujarRueda(p.serverLevel(), p.getEyePosition().add(mira.scale(1.5)), mira, 1.1,
                    Efectos.ORO, d.giro, 1.4f);
            lanzar(p, mira.scale(-1.1).add(0, 0.25, 0));
            Efectos.p(p.serverLevel(), ParticleTypes.TOTEM_OF_UNDYING, p.position().add(0, 1.5, 0), 40, 0.5, 0.3);
            sonido(p, SoundEvents.ANVIL_LAND, 0.8f);
            aviso(p, quien == null || ev.getSource().getDirectEntity() != quien
                    ? "§6Ataques a distancia: ADAPTADO" : "§6Ataques cuerpo a cuerpo: ADAPTADO");
            return;
        }

        Vec3 origen = ev.getSource().getSourcePosition();
        if (origen == null) return;
        boolean deFrente = origen.subtract(p.position()).normalize().dot(frente(p)) > 0.2;
        if (!deFrente) return;

        if (ahora(p) < d.parry) {
            ev.setCanceled(true);
            if (quien instanceof LivingEntity atacante && p.distanceTo(atacante) < 5) danar(p, atacante, 15);
            recargar(d, 0.1f);
            MahoragaMod.enviar(p, new MahoragaMod.Destello(0x55FF1010, 4));
            Efectos.p(p.serverLevel(), ParticleTypes.FLASH, p.position().add(frente(p)).add(0, 1, 0), 1, 0, 0);
            Efectos.remolino(p.serverLevel(), p.position().add(0, 1, 0), 1.6);
            sacudir(p, 8);
            Efectos.p(p.serverLevel(), ParticleTypes.CRIT, p.position().add(frente(p)).add(0, 1, 0), 30, 0.3, 0.6);
            sonido(p, SoundEvents.SHIELD_BLOCK, 0.8f);
        } else if (d.bloqueando) {
            ev.setCanceled(true);
            sonido(p, SoundEvents.SHIELD_BLOCK, 1.2f);
        }
    }

    // ===== Cada tick =====
    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent ev) {
        if (ev.phase != TickEvent.Phase.END) return;

        ROCAS.removeIf(Roca::caducada);
        EMPUJES.forEach(Runnable::run);
        EMPUJES.clear();

        List<Tarea> listas = new ArrayList<>();
        TAREAS.removeIf(t -> {
            if (--t.faltan > 0) return false;
            listas.add(t);
            return true;
        });
        for (Tarea t : listas) {
            if (t.p.isAlive() && !t.p.hasDisconnected() && ACTIVOS.containsKey(t.p.getUUID())) t.r.run();
        }

        for (ServerPlayer p : ev.getServer().getPlayerList().getPlayers()) {
            Datos d = ACTIVOS.get(p.getUUID());
            if (d == null || !p.isAlive()) continue;
            if (ahora(p) % 5 == 0) {
                Efectos.rueda(p, ahora(p) < d.destelloRueda ? d.modo : -1, d.giro);
                Efectos.p(p.serverLevel(), ParticleTypes.SMOKE, p.position().add(0, 0.2, 0), 3, 0.3, 0.02);
            }
            if (!RITUAL || p.isCreative()) continue;
            d.ritual = Math.max(0, d.ritual - 1f / 500);           // barra llena = 25 s
            d.barra.setProgress(d.ritual);
            if (d.ritual <= 0 && ahora(p) % 20 == 0) p.hurt(p.damageSources().magic(), 1);
        }
    }

    // Borra rocas que hayan quedado guardadas en el mundo
    @SubscribeEvent
    public static void alCargar(EntityJoinLevelEvent ev) {
        if (ev.loadedFromDisk() && ev.getEntity().getTags().contains(Roca.ETIQUETA)) ev.setCanceled(true);
    }

    @SubscribeEvent
    public static void alReaparecer(PlayerEvent.PlayerRespawnEvent ev) {
        if (ev.getEntity() instanceof ServerPlayer p) apagar(p);
    }

    @SubscribeEvent
    public static void alSalir(PlayerEvent.PlayerLoggedOutEvent ev) {
        if (ev.getEntity() instanceof ServerPlayer p) apagar(p);
    }
}
