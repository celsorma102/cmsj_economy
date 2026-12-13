package com.cmsj.land;

import com.cmsj.Lang;
import com.cmsj.block.ModBlocks;
import com.cmsj.data.EconomySettings;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.EnderChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Proteção dos terrenos: só o dono, os amigos dele e operadores agachados mexem lá dentro. */
public final class LandGuard {
	private LandGuard() {
	}

	/** Último terreno onde cada jogador estava (para avisar ao entrar em outro). */
	private static final Map<UUID, String> LAST_AREA = new HashMap<>();

	/** Registrar depois do ShopGuard: lojas em terreno alheio continuam abrindo para clientes. */
	public static void register() {
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (!(level instanceof ServerLevel serverLevel) || !(player instanceof ServerPlayer serverPlayer)) {
				return InteractionResult.PASS;
			}
			BlockPos pos = hit.getBlockPos();
			ItemStack held = player.getItemInHand(hand);
			BlockPos placeAt = pos.relative(hit.getDirection());
			boolean placing = !held.isEmpty() && (player.isSecondaryUseActive() || !usableByVisitors(level.getBlockState(pos)));
			LandData.Plot plot = LandEngine.plotAt(serverLevel, pos);
			if (!LandEngine.canUse(serverPlayer, plot) && !(usableByVisitors(level.getBlockState(pos)) && !placing)) {
				deny(serverPlayer, plot, pos, placeAt);
				return InteractionResult.FAIL;
			}
			if (placing) {
				LandData.Plot target = LandEngine.plotAt(serverLevel, placeAt);
				if (!LandEngine.canUse(serverPlayer, target)) {
					deny(serverPlayer, target, pos, placeAt);
					return InteractionResult.FAIL;
				}
			}
			return InteractionResult.PASS;
		});

		PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) -> {
			if (!(level instanceof ServerLevel serverLevel) || !(player instanceof ServerPlayer serverPlayer)) {
				return true;
			}
			LandData.Plot plot = LandEngine.plotAt(serverLevel, pos);
			if (LandEngine.canUse(serverPlayer, plot)) {
				return true;
			}
			deny(serverPlayer, plot, pos, null);
			return false;
		});

		// Baldes miram o bloco sozinhos (não passam pelo UseBlock).
		UseItemCallback.EVENT.register((player, level, hand) -> {
			if (!(level instanceof ServerLevel serverLevel) || !(player instanceof ServerPlayer serverPlayer)
					|| !(player.getItemInHand(hand).getItem() instanceof BucketItem)) {
				return InteractionResult.PASS;
			}
			HitResult hit = player.pick(player.blockInteractionRange(), 0f, true);
			if (hit instanceof BlockHitResult blockHit && hit.getType() == HitResult.Type.BLOCK) {
				for (BlockPos pos : List.of(blockHit.getBlockPos(), blockHit.getBlockPos().relative(blockHit.getDirection()))) {
					LandData.Plot plot = LandEngine.plotAt(serverLevel, pos);
					if (!LandEngine.canUse(serverPlayer, plot)) {
						deny(serverPlayer, plot, blockHit.getBlockPos(), pos);
						return InteractionResult.FAIL;
					}
				}
			}
			return InteractionResult.PASS;
		});

		// Bater em animais, suportes de armadura e molduras de terreno alheio. Monstros podem.
		AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> guardEntity(player, level, entity));
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> guardEntity(player, level, entity));

		// Cerca de partículas, discreta, só perto do jogador.
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % BORDER_INTERVAL != 0) {
				return;
			}
			LandData data = LandEngine.data(server);
			if (data.plots.isEmpty()) {
				return;
			}
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (data.showBorders.contains(player.getUUID()) && !player.isSpectator()) {
					showBorders(player, data);
				}
			}
		});

		// Aviso na barra ao entrar no terreno de alguém.
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % 10 != 0) {
				return;
			}
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				LandData.Plot plot = LandEngine.plotAt(player.level(), player.blockPosition());
				var firm = LandEngine.firmOf(server, plot);
				String area = plot == null ? "" : firm != null ? "firm:" + firm.id : plot.owner.toString();
				String welcome = plot == null ? "" : LandUpgrades.welcome(LandEngine.data(server), plot);
				if (!welcome.isEmpty()) {
					area += "|" + welcome;
				}
				String last = LAST_AREA.put(player.getUUID(), area);
				if (last == null || last.equals(area)) {
					continue;
				}
				if (!welcome.isEmpty()) {
					player.sendOverlayMessage(LandUpgrades.welcomeLine(welcome, plot, plot.owner.equals(player.getUUID())));
					continue;
				}
				Lang.run(player, () -> player.sendOverlayMessage(plot == null
						? Component.literal(Lang.t("Área livre", "Unclaimed land")).withStyle(ChatFormatting.GRAY)
						: firm != null
								? Component.literal("⌂ " + firm.name + (firm.members.containsKey(player.getUUID())
										? Lang.t(" (sua empresa)", " (your company)") : "")).withStyle(ChatFormatting.YELLOW)
						: plot.owner.equals(player.getUUID())
								? Component.literal("⌂ " + Lang.t("Seu terreno", "Your land")).withStyle(ChatFormatting.GREEN)
								: Component.literal("⌂ " + Lang.t("Terreno de " + plot.ownerName, plot.ownerName + "'s land"))
										.withStyle(ChatFormatting.GOLD)));
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> LAST_AREA.remove(handler.getPlayer().getUUID()));
	}

	private static InteractionResult guardEntity(Player player, net.minecraft.world.level.Level level, Entity entity) {
		if (!(level instanceof ServerLevel serverLevel) || !(player instanceof ServerPlayer serverPlayer)) {
			return InteractionResult.PASS;
		}
		if (!(entity instanceof Animal || entity instanceof ArmorStand || entity instanceof HangingEntity) || entity instanceof Enemy) {
			return InteractionResult.PASS;
		}
		LandData.Plot plot = LandEngine.plotAt(serverLevel, entity.blockPosition());
		if (LandEngine.canUse(serverPlayer, plot)) {
			return InteractionResult.PASS;
		}
		deny(serverPlayer, plot, null, null);
		return InteractionResult.FAIL;
	}

	private static final int BORDER_INTERVAL = 10;
	/** Até onde (em blocos, na horizontal) a borda aparece em volta do jogador. */
	private static final double BORDER_RANGE = 14.0;
	/** Alturas (a partir dos pés) das fileiras da "cerca" de partículas. */
	private static final double[] BORDER_HEIGHTS = {0.1, 1.1, 2.1};
	private static final net.minecraft.core.particles.DustParticleOptions BORDER_MINE =
			new net.minecraft.core.particles.DustParticleOptions(0x3DFF6E, 1.4f);
	private static final net.minecraft.core.particles.DustParticleOptions BORDER_FRIEND =
			new net.minecraft.core.particles.DustParticleOptions(0x3DB8FF, 1.4f);
	private static final net.minecraft.core.particles.DustParticleOptions BORDER_FIRM =
			new net.minecraft.core.particles.DustParticleOptions(0xFFC83D, 1.4f);
	private static final net.minecraft.core.particles.DustParticleOptions BORDER_OTHER =
			new net.minecraft.core.particles.DustParticleOptions(0xFF4A3D, 1.4f);

	/**
	 * Desenha as bordas dos terrenos nos 3×3 chunks em volta: uma "cerca" de partículas fortes com três
	 * fileiras (pés, cintura e cabeça), a cada bloco, um pouco para dentro do chunk. Só o lado que faz
	 * divisa com outro dono (ou área livre) aparece. Desligada por padrão; liga-se em Terras › Mapa.
	 */
	private static void showBorders(ServerPlayer player, LandData data) {
		ServerLevel level = player.level();
		String dimension = LandEngine.dimension(level);
		int pcx = player.blockPosition().getX() >> 4;
		int pcz = player.blockPosition().getZ() >> 4;
		double y = player.getY() + 0.1;
		for (int cx = pcx - 1; cx <= pcx + 1; cx++) {
			for (int cz = pcz - 1; cz <= pcz + 1; cz++) {
				LandData.Plot plot = data.at(dimension, cx, cz);
				if (plot == null) {
					continue;
				}
				var color = BORDER_OTHER;
				var firm = LandEngine.firmOf(player.level().getServer(), plot);
				if (firm != null && firm.members.containsKey(player.getUUID())) {
					color = BORDER_FIRM;
				} else if (plot.owner.equals(player.getUUID())) {
					color = BORDER_MINE;
				} else {
					LandData.Owner owner = data.ownerOrNull(plot.owner);
					if (owner != null && owner.trusted.containsKey(player.getUUID())) {
						color = BORDER_FRIEND;
					}
				}
				double minX = cx * 16 + 0.15;
				double maxX = cx * 16 + 15.85;
				double minZ = cz * 16 + 0.15;
				double maxZ = cz * 16 + 15.85;
				var server = player.level().getServer();
				if (!sameOwner(server, data, dimension, cx, cz - 1, plot)) {
					edge(player, level, color, minX, minZ, maxX, minZ, y);
				}
				if (!sameOwner(server, data, dimension, cx, cz + 1, plot)) {
					edge(player, level, color, minX, maxZ, maxX, maxZ, y);
				}
				if (!sameOwner(server, data, dimension, cx - 1, cz, plot)) {
					edge(player, level, color, minX, minZ, minX, maxZ, y);
				}
				if (!sameOwner(server, data, dimension, cx + 1, cz, plot)) {
					edge(player, level, color, maxX, minZ, maxX, maxZ, y);
				}
			}
		}
	}

	/** Mesmo "dono" para a borda: a mesma empresa, ou o mesmo jogador (fora de empresa). */
	private static boolean sameOwner(net.minecraft.server.MinecraftServer server, LandData data, String dimension, int cx,
			int cz, LandData.Plot plot) {
		LandData.Plot other = data.at(dimension, cx, cz);
		if (other == null) {
			return false;
		}
		var firm = LandEngine.firmOf(server, plot);
		var otherFirm = LandEngine.firmOf(server, other);
		if (firm != null || otherFirm != null) {
			return firm == otherFirm;
		}
		return other.owner.equals(plot.owner);
	}

	private static void edge(ServerPlayer player, ServerLevel level, net.minecraft.core.particles.DustParticleOptions color,
			double x1, double z1, double x2, double z2, double y) {
		double length = Math.max(Math.abs(x2 - x1), Math.abs(z2 - z1));
		for (double t = 0; t <= length; t += 1.0) {
			double x = x1 + (x2 - x1) * t / length;
			double z = z1 + (z2 - z1) * t / length;
			double dx = x - player.getX();
			double dz = z - player.getZ();
			if (dx * dx + dz * dz > BORDER_RANGE * BORDER_RANGE) {
				continue;
			}
			for (double h : BORDER_HEIGHTS) {
				level.sendParticles(player, color, true, true, x, y + h, z, 1, 0, 0, 0, 0);
			}
		}
	}

	/** Blocos que visitantes podem usar em terreno alheio (sem colocar nada). */
	private static boolean usableByVisitors(BlockState state) {
		return state.is(ModBlocks.CAIXA) || state.getBlock() instanceof BellBlock || state.getBlock() instanceof EnderChestBlock;
	}

	private static void deny(ServerPlayer player, LandData.Plot plot, BlockPos pos, BlockPos other) {
		String owner = plot == null ? "?" : plot.ownerName;
		Lang.run(player, () -> player.sendOverlayMessage(Component.literal(
				Lang.t("⌂ Terreno de " + owner + ": sem permissão.", "⌂ " + owner + "'s land: no permission.")).withStyle(ChatFormatting.RED)));
		// O cliente já mostrou o bloco colocado/quebrado: manda o estado real de volta.
		ServerLevel level = player.level();
		if (pos != null) {
			player.connection.send(new ClientboundBlockUpdatePacket(level, pos));
		}
		if (other != null) {
			player.connection.send(new ClientboundBlockUpdatePacket(level, other));
		}
		player.containerMenu.sendAllDataToRemote();
	}

	/** Explosões não quebram blocos de terreno comprado (settings: land.protect_explosions). */
	public static boolean protectedFromExplosion(ServerLevel level, BlockPos pos) {
		return EconomySettings.land().protectExplosions() && LandEngine.plotAt(level, pos) != null;
	}
}
