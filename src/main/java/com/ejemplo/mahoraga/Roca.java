package com.ejemplo.mahoraga;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

// Roca de bloques flotantes para Ground Pitch (no modifica el terreno)
public class Roca {
    static final String ETIQUETA = "mahoraga_roca";
    private static final double[][] PIEZAS = {
            {0, 0, 0}, {0.7, 0.1, 0}, {-0.7, -0.1, 0.1}, {0, 0.65, 0.1}, {0.1, -0.6, 0},
            {0, 0.1, 0.7}, {-0.1, 0, -0.7}, {0.5, 0.5, 0.4}, {-0.5, 0.4, -0.4}, {-0.4, -0.4, 0.5}};

    private final List<Entity> partes = new ArrayList<>();
    private int vida = 120;

    void crear(ServerLevel l, Vec3 centro, BlockState estado) {
        for (double[] o : PIEZAS) {
            Entity bloque = EntityType.BLOCK_DISPLAY.create(l);
            if (bloque == null) continue;
            CompoundTag datos = bloque.saveWithoutId(new CompoundTag());
            datos.put("block_state", NbtUtils.writeBlockState(estado));
            bloque.load(datos);
            bloque.addTag(ETIQUETA);
            bloque.setPos(centro.x + o[0] - 0.5, centro.y + o[1] - 0.5, centro.z + o[2] - 0.5);
            l.addFreshEntity(bloque);
            partes.add(bloque);
        }
    }

    void mover(Vec3 centro) {
        for (int i = 0; i < partes.size(); i++) {
            double[] o = PIEZAS[i];
            partes.get(i).teleportTo(centro.x + o[0] - 0.5, centro.y + o[1] - 0.5, centro.z + o[2] - 0.5);
        }
    }

    void quitar() {
        partes.forEach(Entity::discard);
        partes.clear();
        vida = 0;
    }

    boolean caducada() {
        if (--vida > 0) return false;
        quitar();
        return true;
    }
}
