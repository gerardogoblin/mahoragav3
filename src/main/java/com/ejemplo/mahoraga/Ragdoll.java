package com.ejemplo.mahoraga;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;

import java.lang.reflect.Method;

// Puente opcional con Visceral (probado contra el código de la 1.1.2).
// Usa reflexión: el mod compila y funciona aunque Visceral no esté.
public class Ragdoll {
    private static Method derribado, fling, launch;
    private static boolean disponible = false;

    static {
        if (ModList.get().isLoaded("visceral")) {
            try {
                Class<?> k = Class.forName("dev.tomer.visceral.hit.Knockdowns");
                derribado = k.getMethod("isDowned", net.minecraft.world.entity.Entity.class);
                fling = k.getMethod("fling", LivingEntity.class, int.class, Vec3.class);
                launch = k.getMethod("launch", LivingEntity.class, int.class, Vec3.class);
                disponible = true;
            } catch (ReflectiveOperationException ex) {
                System.out.println("[Mahoraga] Esta version de Visceral no es compatible: " + ex);
            }
        }
    }

    // true si Visceral se encargo de tirar al objetivo como ragdoll
    static boolean tirar(LivingEntity e, int ticks, Vec3 velocidad) {
        if (!disponible || !e.isAlive()) return false;
        try {
            if ((boolean) derribado.invoke(null, e)) {
                launch.invoke(null, e, ticks, velocidad);
                return true;
            }
            return (boolean) fling.invoke(null, e, ticks, velocidad);
        } catch (ReflectiveOperationException ex) {
            disponible = false;
            System.out.println("[Mahoraga] Fallo el ragdoll de Visceral: " + ex);
            return false;
        }
    }
}
