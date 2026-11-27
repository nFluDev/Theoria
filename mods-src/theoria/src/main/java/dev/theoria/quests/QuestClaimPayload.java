package dev.theoria.quests;

import dev.theoria.core.Net;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client → server: "give me the reward of this quest" ({@code ""} = every waiting one). The server checks that it is completed and unclaimed. */
public record QuestClaimPayload(String quest) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<QuestClaimPayload> TYPE = Net.type("quest_claim");
    public static final StreamCodec<RegistryFriendlyByteBuf, QuestClaimPayload> STREAM_CODEC =
            StreamCodec.composite(ByteBufCodecs.stringUtf8(64), QuestClaimPayload::quest, QuestClaimPayload::new).cast();

    @Override
    public CustomPacketPayload.Type<QuestClaimPayload> type() {
        return TYPE;
    }
}
