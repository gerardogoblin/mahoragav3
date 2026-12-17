package com.ejemplo.mahoraga;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.function.Supplier;

@Mod(MahoragaMod.ID)
public class MahoragaMod {
    public static final String ID = "mahoraga";

    static final SimpleChannel CANAL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(ID, "main"), () -> "4", "4"::equals, "4"::equals);

    // Cliente -> servidor
    record Accion(int id) {
        static void escribir(Accion a, FriendlyByteBuf b) { b.writeByte(a.id); }
        static Accion leer(FriendlyByteBuf b) { return new Accion(b.readByte()); }

        static void manejar(Accion a, Supplier<NetworkEvent.Context> sup) {
            var ctx = sup.get();
            ctx.enqueueWork(() -> {
                ServerPlayer p = ctx.getSender();
                if (p != null && p.isAlive() && !p.isSpectator()) Poderes.accion(p, a.id);
            });
            ctx.setPacketHandled(true);
        }
    }

    // Servidor -> cliente
    record Estado(boolean activo, int modo) {
        static void escribir(Estado m, FriendlyByteBuf b) { b.writeBoolean(m.activo); b.writeByte(m.modo); }
        static Estado leer(FriendlyByteBuf b) { return new Estado(b.readBoolean(), b.readByte()); }

        static void manejar(Estado m, Supplier<NetworkEvent.Context> sup) {
            sup.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> Cliente.estado(m.activo, m.modo)));
            sup.get().setPacketHandled(true);
        }
    }

    record Sacudida(int ticks) {
        static void escribir(Sacudida m, FriendlyByteBuf b) { b.writeByte(m.ticks); }
        static Sacudida leer(FriendlyByteBuf b) { return new Sacudida(b.readByte()); }

        static void manejar(Sacudida m, Supplier<NetworkEvent.Context> sup) {
            sup.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> Cliente.sacudida = m.ticks));
            sup.get().setPacketHandled(true);
        }
    }

    record Animacion(int entidad, String nombre) {
        static void escribir(Animacion m, FriendlyByteBuf b) { b.writeInt(m.entidad); b.writeUtf(m.nombre); }
        static Animacion leer(FriendlyByteBuf b) { return new Animacion(b.readInt(), b.readUtf()); }

        static void manejar(Animacion m, Supplier<NetworkEvent.Context> sup) {
            sup.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> Animaciones.reproducir(m.entidad, m.nombre)));
            sup.get().setPacketHandled(true);
        }
    }

    // La animación la ven el jugador y los que están cerca
    static void animar(ServerPlayer p, String nombre) {
        CANAL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> p), new Animacion(p.getId(), nombre));
    }

    record Destello(int color, int ticks) {
        static void escribir(Destello m, FriendlyByteBuf b) { b.writeInt(m.color); b.writeByte(m.ticks); }
        static Destello leer(FriendlyByteBuf b) { return new Destello(b.readInt(), b.readByte()); }

        static void manejar(Destello m, Supplier<NetworkEvent.Context> sup) {
            sup.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> Cliente.destello(m.color, m.ticks)));
            sup.get().setPacketHandled(true);
        }
    }

    static void enviar(ServerPlayer p, Object mensaje) {
        CANAL.send(PacketDistributor.PLAYER.with(() -> p), mensaje);
    }

    public MahoragaMod() {
        CANAL.registerMessage(0, Accion.class, Accion::escribir, Accion::leer, Accion::manejar);
        CANAL.registerMessage(1, Estado.class, Estado::escribir, Estado::leer, Estado::manejar);
        CANAL.registerMessage(2, Sacudida.class, Sacudida::escribir, Sacudida::leer, Sacudida::manejar);
        CANAL.registerMessage(3, Animacion.class, Animacion::escribir, Animacion::leer, Animacion::manejar);
        CANAL.registerMessage(4, Destello.class, Destello::escribir, Destello::leer, Destello::manejar);
        MinecraftForge.EVENT_BUS.register(Poderes.class);
    }
}
