package com.cmsj.data;

import com.cmsj.CMSJ_economy;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** Manda o {@code settings.json} do servidor para o cliente, que mostra juros, taxas e prêmios nas telas. */
public record SettingsSync(String json) implements CustomPacketPayload {
	public static final Type<SettingsSync> TYPE = new Type<>(CMSJ_economy.id("settings_sync"));
	public static final StreamCodec<RegistryFriendlyByteBuf, SettingsSync> CODEC = CustomPacketPayload.codec(
			(payload, buf) -> buf.writeUtf(payload.json, 32767), buf -> new SettingsSync(buf.readUtf(32767)));

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(TYPE, CODEC);
	}

	public static void send(ServerPlayer player) {
		String json = EconomySettings.Values.CODEC.encodeStart(JsonOps.INSTANCE, EconomySettings.get())
				.result().map(Object::toString).orElse("{}");
		ServerPlayNetworking.send(player, new SettingsSync(json));
	}

	public static void sendAll(MinecraftServer server) {
		server.getPlayerList().getPlayers().forEach(SettingsSync::send);
	}

	/** No cliente: passa a usar os valores do servidor. */
	public void apply() {
		EconomySettings.Values.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(json)).result()
				.ifPresent(EconomySettings::setCurrent);
	}

	@Override
	public Type<SettingsSync> type() {
		return TYPE;
	}
}
