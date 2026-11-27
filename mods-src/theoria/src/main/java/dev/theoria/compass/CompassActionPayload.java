package dev.theoria.compass;

import dev.theoria.core.Net;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client → server: "select (or identify and select) this ore on the compass in that hand". The server checks the hand, the ore and the samples. */
public record CompassActionPayload(boolean offhand, String ore) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<CompassActionPayload> TYPE = Net.type("compass_action");
    public static final StreamCodec<RegistryFriendlyByteBuf, CompassActionPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, CompassActionPayload::offhand, ByteBufCodecs.stringUtf8(32), CompassActionPayload::ore, CompassActionPayload::new).cast();

    @Override
    public CustomPacketPayload.Type<CompassActionPayload> type() {
        return TYPE;
    }
}
