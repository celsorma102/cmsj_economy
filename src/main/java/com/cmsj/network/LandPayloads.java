package com.cmsj.network;

import com.cmsj.CMSJ_economy;
import com.cmsj.Lang;
import com.cmsj.career.ShopGuard;
import com.cmsj.data.EconomySettings;
import com.cmsj.land.LandData;
import com.cmsj.land.LandEngine;
import com.cmsj.land.LandUpgrades;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Terrenos: o mapa de chunks em volta do jogador (vai no snapshot do mercado) e os pedidos da tela. */
public final class LandPayloads {
	private LandPayloads() {
	}

	public static final int FREE = 0;
	public static final int MINE = 1;
	/** De alguém que deixou o jogador construir. */
	public static final int FRIEND = 2;
	public static final int OTHER = 3;
	public static final int BLOCKED = 4;
	/** Chunk não carregado: não dá para saber se tem estrutura. */
	public static final int UNKNOWN = 5;
	/** Da empresa do jogador. */
	public static final int FIRM = 6;

	public enum Action {
		BUY, SELL, PAY_TAX, TRUST, UNTRUST, TOGGLE_BORDERS,
		/** Melhorias: x/z de um terreno da propriedade; {@code text} = "dimensão|tipo" (ou "dimensão|mensagem"). */
		UPGRADE_BUY, UPGRADE_TOGGLE, WELCOME_TEXT,
		/** {@code text} = dimensão. */
		TRAVEL_SET, TRAVEL_GO;

		static Action byOrdinal(int i) {
			Action[] all = values();
			return all[Math.clamp(i, 0, all.length - 1)];
		}
	}

	static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Request.TYPE, Request.CODEC);
	}

	static void registerServer() {
		ServerPlayNetworking.registerGlobalReceiver(Request.TYPE, (payload, context) -> Lang.run(context.player(), () -> {
			ServerPlayer player = context.player();
			LandEngine.Result result = switch (payload.action()) {
				case BUY -> LandEngine.buy(player, payload.x(), payload.z());
				case SELL -> LandEngine.sell(player, payload.text(), payload.x(), payload.z());
				case PAY_TAX -> LandEngine.payTax(player);
				case TRUST -> LandEngine.trust(player, payload.text());
				case UNTRUST -> LandEngine.untrust(player, payload.text());
				case TOGGLE_BORDERS -> LandEngine.toggleBorders(player);
				case UPGRADE_BUY -> LandUpgrades.buy(player, part(payload, 0), payload.x(), payload.z(), part(payload, 1));
				case UPGRADE_TOGGLE -> LandUpgrades.toggle(player, part(payload, 0), payload.x(), payload.z(), part(payload, 1));
				case WELCOME_TEXT -> LandUpgrades.setText(player, part(payload, 0), payload.x(), payload.z(), part(payload, 1));
				case TRAVEL_SET -> LandUpgrades.setPoint(player, payload.text(), payload.x(), payload.z());
				case TRAVEL_GO -> LandUpgrades.travel(player, payload.text(), payload.x(), payload.z());
			};
			MarketNetworking.reply(player, result.success(), result.message());
		}));
	}

	/** Parte de "dimensão|resto". */
	private static String part(Request request, int index) {
		String[] parts = request.text().split("\\|", 2);
		return index < parts.length ? parts[index] : "";
	}

	/** Pedido da tela: x/z do chunk; {@code text} é a dimensão (vender), o nome (amigo) ou o UUID (tirar amigo). */
	public record Request(Action action, int x, int z, String text) implements CustomPacketPayload {
		public static final Type<Request> TYPE = new Type<>(CMSJ_economy.id("land_request"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Request> CODEC =
				CustomPacketPayload.codec(Request::write, Request::read);

		private void write(RegistryFriendlyByteBuf buf) {
			buf.writeVarInt(action.ordinal());
			buf.writeVarInt(x);
			buf.writeVarInt(z);
			buf.writeUtf(text, 128);
		}

		private static Request read(RegistryFriendlyByteBuf buf) {
			return new Request(Action.byOrdinal(buf.readVarInt()), buf.readVarInt(), buf.readVarInt(), buf.readUtf(128));
		}

		@Override
		public Type<Request> type() {
			return TYPE;
		}
	}

	public record PlotRow(String dimension, int x, int z, long paid) {
		void write(RegistryFriendlyByteBuf buf) {
			buf.writeUtf(dimension, 128);
			buf.writeVarInt(x);
			buf.writeVarInt(z);
			buf.writeVarLong(paid);
		}

		static PlotRow read(RegistryFriendlyByteBuf buf) {
			return new PlotRow(buf.readUtf(128), buf.readVarInt(), buf.readVarInt(), buf.readVarLong());
		}
	}

	/**
	 * Uma propriedade (terrenos encostados): x/z de um terreno dela, quantos tem e o estado de cada melhoria na
	 * ordem de {@link LandUpgrades.Type} (0 não tem, 1 ligada, 2 desligada).
	 */
	public record EstateRow(String dimension, int x, int z, int plots, byte[] states, String welcome, boolean pointSet,
			boolean here) {
		void write(RegistryFriendlyByteBuf buf) {
			buf.writeUtf(dimension, 128);
			buf.writeVarInt(x);
			buf.writeVarInt(z);
			buf.writeVarInt(plots);
			buf.writeByteArray(states);
			buf.writeUtf(welcome, 64);
			buf.writeBoolean(pointSet);
			buf.writeBoolean(here);
		}

		static EstateRow read(RegistryFriendlyByteBuf buf) {
			return new EstateRow(buf.readUtf(128), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readByteArray(16),
					buf.readUtf(64), buf.readBoolean(), buf.readBoolean());
		}
	}

	/** Um destino de viagem. {@code x}/{@code z}: terreno que identifica o ponto; {@code blockX}/{@code blockZ}: onde chega. */
	public record TravelRow(String dimension, int x, int z, int blockX, int blockZ, String name, String owner, boolean mine,
			long price) {
		void write(RegistryFriendlyByteBuf buf) {
			buf.writeUtf(dimension, 128);
			buf.writeVarInt(x);
			buf.writeVarInt(z);
			buf.writeVarInt(blockX);
			buf.writeVarInt(blockZ);
			buf.writeUtf(name, 64);
			buf.writeUtf(owner, 64);
			buf.writeBoolean(mine);
			buf.writeVarLong(price);
		}

		static TravelRow read(RegistryFriendlyByteBuf buf) {
			return new TravelRow(buf.readUtf(128), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
					buf.readUtf(64), buf.readUtf(64), buf.readBoolean(), buf.readVarLong());
		}
	}

	public record FriendRow(String uuid, String name) {
	}

	/**
	 * Mapa de (2r+1)² chunks com o jogador no centro: {@code cells} tem o tipo de cada um (linha por
	 * linha, de norte a sul) e {@code labels} o índice em {@code names} (dono ou estrutura), ou -1.
	 */
	public record LandView(boolean allowed, String dimension, int centerX, int centerZ, int radius, byte[] cells,
			int[] labels, List<String> names, List<PlotRow> plots, long nextPrice, int hoursToTax, long owed,
			int overdueDays, List<FriendRow> friends, boolean operator, boolean borders, List<EstateRow> estates,
			List<TravelRow> travels, boolean nearCaixa) {

		public static final LandView EMPTY = new LandView(false, "", 0, 0, 0, new byte[1], new int[] {-1}, List.of(),
				List.of(), 0, 24, 0, 0, List.of(), false, true, List.of(), List.of(), false);

		public int cell(int dx, int dz) {
			return cells[index(dx, dz)];
		}

		public String label(int dx, int dz) {
			int i = labels[index(dx, dz)];
			return i < 0 || i >= names.size() ? "" : names.get(i);
		}

		private int index(int dx, int dz) {
			int size = radius * 2 + 1;
			return Math.clamp(dz + radius, 0, size - 1) * size + Math.clamp(dx + radius, 0, size - 1);
		}

		void write(RegistryFriendlyByteBuf buf) {
			buf.writeBoolean(allowed);
			buf.writeUtf(dimension, 128);
			buf.writeVarInt(centerX);
			buf.writeVarInt(centerZ);
			buf.writeVarInt(radius);
			buf.writeByteArray(cells);
			buf.writeVarInt(labels.length);
			for (int l : labels) {
				buf.writeVarInt(l + 1);
			}
			buf.writeVarInt(names.size());
			names.forEach(n -> buf.writeUtf(n, 64));
			buf.writeVarInt(plots.size());
			plots.forEach(p -> p.write(buf));
			buf.writeVarLong(nextPrice);
			buf.writeVarInt(hoursToTax);
			buf.writeVarLong(owed);
			buf.writeVarInt(overdueDays);
			buf.writeVarInt(friends.size());
			friends.forEach(f -> {
				buf.writeUtf(f.uuid(), 64);
				buf.writeUtf(f.name(), 64);
			});
			buf.writeBoolean(operator);
			buf.writeBoolean(borders);
			buf.writeVarInt(estates.size());
			estates.forEach(e -> e.write(buf));
			buf.writeVarInt(travels.size());
			travels.forEach(t -> t.write(buf));
			buf.writeBoolean(nearCaixa);
		}

		static LandView read(RegistryFriendlyByteBuf buf) {
			boolean allowed = buf.readBoolean();
			String dimension = buf.readUtf(128);
			int cx = buf.readVarInt();
			int cz = buf.readVarInt();
			int radius = Math.clamp(buf.readVarInt(), 0, 16);
			byte[] cells = buf.readByteArray(33 * 33);
			int n = Math.min(buf.readVarInt(), 33 * 33);
			int[] labels = new int[n];
			for (int i = 0; i < n; i++) {
				labels[i] = buf.readVarInt() - 1;
			}
			n = Math.min(buf.readVarInt(), 33 * 33);
			List<String> names = new ArrayList<>(n);
			for (int i = 0; i < n; i++) {
				names.add(buf.readUtf(64));
			}
			n = Math.min(buf.readVarInt(), 1000);
			List<PlotRow> plots = new ArrayList<>(n);
			for (int i = 0; i < n; i++) {
				plots.add(PlotRow.read(buf));
			}
			long price = buf.readVarLong();
			int hoursToTax = buf.readVarInt();
			long owed = buf.readVarLong();
			int overdue = buf.readVarInt();
			n = Math.min(buf.readVarInt(), 64);
			List<FriendRow> friends = new ArrayList<>(n);
			for (int i = 0; i < n; i++) {
				friends.add(new FriendRow(buf.readUtf(64), buf.readUtf(64)));
			}
			boolean operator = buf.readBoolean();
			boolean borders = buf.readBoolean();
			n = Math.min(buf.readVarInt(), 1000);
			List<EstateRow> estates = new ArrayList<>(n);
			for (int i = 0; i < n; i++) {
				estates.add(EstateRow.read(buf));
			}
			n = Math.min(buf.readVarInt(), 1000);
			List<TravelRow> travels = new ArrayList<>(n);
			for (int i = 0; i < n; i++) {
				travels.add(TravelRow.read(buf));
			}
			boolean nearCaixa = buf.readBoolean();
			int size = radius * 2 + 1;
			if (cells.length != size * size || labels.length != size * size) {
				return EMPTY;
			}
			return new LandView(allowed, dimension, cx, cz, radius, cells, labels, names, plots, price, hoursToTax, owed,
					overdue, friends, operator, borders, estates, travels, nearCaixa);
		}
	}

	/** Monta o mapa em volta do jogador. Só olha estruturas em chunks já carregados. */
	static LandView view(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		ServerLevel level = player.level();
		LandData data = LandEngine.data(server);
		String dimension = LandEngine.dimension(level);
		int radius = EconomySettings.land().mapRadius();
		ChunkPos center = player.chunkPosition();
		int size = radius * 2 + 1;
		byte[] cells = new byte[size * size];
		int[] labels = new int[size * size];
		List<String> names = new ArrayList<>();
		Map<String, Integer> nameIndex = new HashMap<>();
		LandData.Owner me = data.ownerOrNull(player.getUUID());
		for (int dz = -radius; dz <= radius; dz++) {
			for (int dx = -radius; dx <= radius; dx++) {
				int i = (dz + radius) * size + dx + radius;
				int x = center.x() + dx;
				int z = center.z() + dz;
				LandData.Plot plot = data.at(dimension, x, z);
				int type;
				String label = "";
				if (plot != null) {
					LandData.Owner owner = data.ownerOrNull(plot.owner);
					var firm = LandEngine.firmOf(server, plot);
					type = firm != null && firm.members.containsKey(player.getUUID()) ? FIRM
							: plot.owner.equals(player.getUUID()) ? MINE
							: owner != null && owner.trusted.containsKey(player.getUUID()) ? FRIEND : OTHER;
					label = firm != null ? firm.name : plot.ownerName;
				} else {
					String blocked = LandEngine.blockedBy(level, x, z, false);
					if (blocked == null) {
						type = UNKNOWN;
					} else if (!blocked.isEmpty()) {
						type = BLOCKED;
						label = LandEngine.structureName(blocked);
					} else {
						type = FREE;
					}
				}
				cells[i] = (byte) type;
				if (label.isEmpty()) {
					labels[i] = -1;
				} else {
					String l = label;
					labels[i] = nameIndex.computeIfAbsent(l, k -> {
						names.add(k);
						return names.size() - 1;
					});
				}
			}
		}
		List<PlotRow> plots = new ArrayList<>();
		for (LandData.Plot p : LandEngine.sorted(data.plotsOf(player.getUUID()))) {
			plots.add(new PlotRow(p.dimension, p.x, p.z, p.paid));
		}
		List<FriendRow> friends = new ArrayList<>();
		if (me != null) {
			me.trusted.forEach((uuid, name) -> friends.add(new FriendRow(uuid.toString(), name)));
		}
		List<EstateRow> estates = new ArrayList<>();
		for (List<LandData.Plot> estate : LandUpgrades.estatesOf(data, player.getUUID())) {
			estates.add(LandUpgrades.row(data, estate, dimension, center.x(), center.z()));
		}
		List<TravelRow> travels = new ArrayList<>();
		for (LandUpgrades.Destination d : LandUpgrades.destinations(player).stream().limit(200).toList()) {
			var up = d.upgrade();
			travels.add(new TravelRow(up.dimension, up.x, up.z, (int) Math.floor(up.px), (int) Math.floor(up.pz), d.name(),
					d.plot().ownerName, d.plot().owner.equals(player.getUUID()), d.price()));
		}
		return new LandView(LandEngine.allowedDimension(level), dimension, center.x(), center.z(), radius, cells, labels,
				names, plots, LandEngine.nextPrice(server, player.getUUID()), me == null ? 24 : me.hoursToTax,
				me == null ? 0 : me.owed, me == null ? 0 : me.overdueDays, friends, ShopGuard.isOperator(player),
				data.showBorders.contains(player.getUUID()), estates, travels,
				!travels.isEmpty() && LandUpgrades.nearCaixa(player));
	}
}
