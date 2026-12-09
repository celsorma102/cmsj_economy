package com.cmsj.network;

import com.cmsj.CMSJ_economy;
import com.cmsj.Lang;
import com.cmsj.career.CareerData;
import com.cmsj.career.CareerEngine;
import com.cmsj.firm.FirmData;
import com.cmsj.firm.FirmEngine;
import com.cmsj.land.LandData;
import com.cmsj.land.LandEngine;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Empresas de jogadores: os pedidos da aba Negócios › Empresa e o que ela mostra (vai no snapshot). */
public final class FirmPayloads {
	private FirmPayloads() {
	}

	public enum Action {
		CREATE, DEPOSIT, WITHDRAW, INVITE, CANCEL_INVITE, ACCEPT, DECLINE, KICK, TOGGLE_ROLE, LEAVE, CLOSE, LINK_SHOP,
		LINK_PLOT, PAY_TAX;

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
			FirmEngine.Result result = switch (payload.action()) {
				case CREATE -> FirmEngine.create(player, payload.text(), payload.value());
				case DEPOSIT -> FirmEngine.deposit(player, payload.amount());
				case WITHDRAW -> FirmEngine.withdraw(player, payload.amount());
				case INVITE -> FirmEngine.invite(player, payload.text());
				case CANCEL_INVITE -> FirmEngine.cancelInvite(player, payload.text());
				case ACCEPT -> FirmEngine.answerInvite(player, payload.value(), true);
				case DECLINE -> FirmEngine.answerInvite(player, payload.value(), false);
				case KICK -> FirmEngine.kick(player, payload.text());
				case TOGGLE_ROLE -> FirmEngine.toggleRole(player, payload.text());
				case LEAVE -> FirmEngine.leave(player);
				case CLOSE -> FirmEngine.close(player);
				case LINK_SHOP -> FirmEngine.linkShop(player, payload.value());
				case LINK_PLOT -> FirmEngine.linkPlot(player, payload.text(), payload.x(), payload.z());
				case PAY_TAX -> FirmEngine.payLandTax(player);
			};
			MarketNetworking.reply(player, result.success(), result.message());
		}));
	}

	/**
	 * Pedido da tela. {@code value}: categoria (abrir), id da empresa (convite) ou id da loja;
	 * {@code text}: nome (abrir/convidar), UUID de membro ou dimensão do terreno.
	 */
	public record Request(Action action, long amount, int value, int x, int z, String text) implements CustomPacketPayload {
		public static final Type<Request> TYPE = new Type<>(CMSJ_economy.id("firm_request"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Request> CODEC =
				CustomPacketPayload.codec(Request::write, Request::read);

		private void write(RegistryFriendlyByteBuf buf) {
			buf.writeVarInt(action.ordinal());
			buf.writeVarLong(amount);
			buf.writeVarInt(value);
			buf.writeVarInt(x);
			buf.writeVarInt(z);
			buf.writeUtf(text, 128);
		}

		private static Request read(RegistryFriendlyByteBuf buf) {
			return new Request(Action.byOrdinal(buf.readVarInt()), buf.readVarLong(), buf.readVarInt(), buf.readVarInt(),
					buf.readVarInt(), buf.readUtf(128));
		}

		@Override
		public Type<Request> type() {
			return TYPE;
		}
	}

	public record MemberRow(String uuid, String name, int role, boolean online) {
	}

	/** Convite: na visão de quem foi convidado, {@code id} é a empresa; na da empresa, o UUID do convidado. */
	public record InviteRow(String id, String name) {
	}

	public record ShopRow(int id, String where, boolean linked, boolean mine, String ownerName) {
	}

	public record PlotRow(String dimension, int x, int z, boolean linked, boolean mine, String ownerName) {
	}

	/** O que a aba Empresa mostra. {@code firmId} -1 = o jogador não está em empresa. */
	public record FirmView(int firmId, String name, String ticker, String specialty, long cash, long revenueToday,
			long revenueTotal, int myRole, List<MemberRow> members, List<InviteRow> sentInvites, List<ShopRow> shops,
			List<PlotRow> plots, int firmPlots, int hoursToTax, long landOwed, int landOverdue,
			List<InviteRow> receivedInvites) {

		public static final FirmView EMPTY = new FirmView(-1, "", "", "", 0, 0, 0, -1, List.of(), List.of(), List.of(),
				List.of(), 0, 24, 0, 0, List.of());

		void write(RegistryFriendlyByteBuf buf) {
			buf.writeVarInt(firmId + 1);
			buf.writeUtf(name, 64);
			buf.writeUtf(ticker, 16);
			buf.writeUtf(specialty, 32);
			buf.writeVarLong(cash);
			buf.writeVarLong(revenueToday);
			buf.writeVarLong(revenueTotal);
			buf.writeVarInt(myRole + 1);
			buf.writeVarInt(members.size());
			members.forEach(m -> {
				buf.writeUtf(m.uuid(), 64);
				buf.writeUtf(m.name(), 64);
				buf.writeVarInt(m.role());
				buf.writeBoolean(m.online());
			});
			writeInvites(buf, sentInvites);
			buf.writeVarInt(shops.size());
			shops.forEach(s -> {
				buf.writeVarInt(s.id());
				buf.writeUtf(s.where(), 64);
				buf.writeBoolean(s.linked());
				buf.writeBoolean(s.mine());
				buf.writeUtf(s.ownerName(), 64);
			});
			buf.writeVarInt(plots.size());
			plots.forEach(p -> {
				buf.writeUtf(p.dimension(), 128);
				buf.writeVarInt(p.x());
				buf.writeVarInt(p.z());
				buf.writeBoolean(p.linked());
				buf.writeBoolean(p.mine());
				buf.writeUtf(p.ownerName(), 64);
			});
			buf.writeVarInt(firmPlots);
			buf.writeVarInt(hoursToTax);
			buf.writeVarLong(landOwed);
			buf.writeVarInt(landOverdue);
			writeInvites(buf, receivedInvites);
		}

		private static void writeInvites(RegistryFriendlyByteBuf buf, List<InviteRow> invites) {
			buf.writeVarInt(invites.size());
			invites.forEach(i -> {
				buf.writeUtf(i.id(), 64);
				buf.writeUtf(i.name(), 64);
			});
		}

		private static List<InviteRow> readInvites(RegistryFriendlyByteBuf buf) {
			int n = Math.min(buf.readVarInt(), 200);
			List<InviteRow> list = new ArrayList<>(n);
			for (int i = 0; i < n; i++) {
				list.add(new InviteRow(buf.readUtf(64), buf.readUtf(64)));
			}
			return list;
		}

		static FirmView read(RegistryFriendlyByteBuf buf) {
			int firmId = buf.readVarInt() - 1;
			String name = buf.readUtf(64);
			String ticker = buf.readUtf(16);
			String specialty = buf.readUtf(32);
			long cash = buf.readVarLong();
			long today = buf.readVarLong();
			long total = buf.readVarLong();
			int myRole = buf.readVarInt() - 1;
			int n = Math.min(buf.readVarInt(), 200);
			List<MemberRow> members = new ArrayList<>(n);
			for (int i = 0; i < n; i++) {
				members.add(new MemberRow(buf.readUtf(64), buf.readUtf(64), buf.readVarInt(), buf.readBoolean()));
			}
			List<InviteRow> sent = readInvites(buf);
			n = Math.min(buf.readVarInt(), 1000);
			List<ShopRow> shops = new ArrayList<>(n);
			for (int i = 0; i < n; i++) {
				shops.add(new ShopRow(buf.readVarInt(), buf.readUtf(64), buf.readBoolean(), buf.readBoolean(), buf.readUtf(64)));
			}
			n = Math.min(buf.readVarInt(), 2000);
			List<PlotRow> plots = new ArrayList<>(n);
			for (int i = 0; i < n; i++) {
				plots.add(new PlotRow(buf.readUtf(128), buf.readVarInt(), buf.readVarInt(), buf.readBoolean(), buf.readBoolean(),
						buf.readUtf(64)));
			}
			int firmPlots = buf.readVarInt();
			int hoursToTax = buf.readVarInt();
			long landOwed = buf.readVarLong();
			int landOverdue = buf.readVarInt();
			List<InviteRow> received = readInvites(buf);
			return new FirmView(firmId, name, ticker, specialty, cash, today, total, myRole, members, sent, shops, plots,
					firmPlots, hoursToTax, landOwed, landOverdue, received);
		}
	}

	/** Monta a visão do jogador. */
	static FirmView view(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		FirmData data = FirmEngine.data(server);
		UUID me = player.getUUID();
		FirmData.Firm firm = data.of(me);
		if (firm == null) {
			List<InviteRow> received = new ArrayList<>();
			for (FirmData.Firm f : data.firms.values()) {
				if (f.invites.containsKey(me)) {
					received.add(new InviteRow(String.valueOf(f.id), f.name));
				}
			}
			return received.isEmpty() ? FirmView.EMPTY : new FirmView(-1, "", "", "", 0, 0, 0, -1, List.of(), List.of(),
					List.of(), List.of(), 0, 24, 0, 0, received);
		}
		List<MemberRow> members = new ArrayList<>();
		firm.members.forEach((uuid, m) -> members.add(new MemberRow(uuid.toString(), m.name, m.role,
				server.getPlayerList().getPlayer(uuid) != null)));
		members.sort((a, b) -> a.role() != b.role() ? a.role() - b.role() : a.name().compareToIgnoreCase(b.name()));
		List<InviteRow> sent = new ArrayList<>();
		firm.invites.forEach((uuid, name) -> sent.add(new InviteRow(uuid.toString(), name)));

		// Lojas: as minhas (vinculadas ou não) e as dos outros membros que estão na empresa.
		List<ShopRow> shops = new ArrayList<>();
		for (UUID member : firm.members.keySet()) {
			boolean mine = member.equals(me);
			for (CareerData.Shop shop : CareerEngine.profile(server, member).shops) {
				boolean linked = shop.company == firm.id;
				if (mine || linked) {
					shops.add(new ShopRow(shop.id, shop.pos.getX() + " " + shop.pos.getY() + " " + shop.pos.getZ(), linked, mine,
							firm.members.get(member).name));
				}
			}
		}
		// Terrenos: os meus e os vinculados dos outros.
		List<PlotRow> plots = new ArrayList<>();
		int firmPlots = 0;
		for (LandData.Plot plot : LandEngine.sorted(new ArrayList<>(LandEngine.data(server).all()))) {
			boolean mine = plot.owner.equals(me);
			boolean linked = plot.company == firm.id && firm.members.containsKey(plot.owner);
			if (linked) {
				firmPlots++;
			}
			if (mine || linked) {
				plots.add(new PlotRow(plot.dimension, plot.x, plot.z, linked, mine, plot.ownerName));
			}
		}
		return new FirmView(firm.id, firm.name, firm.ticker, firm.specialty, firm.cash, firm.revenueToday(), firm.revenueTotal,
				firm.roleOf(me), members, sent, shops, plots, firmPlots, firm.hoursToTax, firm.landOwed, firm.landOverdue,
				List.of());
	}
}
