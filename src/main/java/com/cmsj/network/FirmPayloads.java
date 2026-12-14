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
		LINK_PLOT, PAY_TAX, SET_SUB, SET_SALARY, LOAN_TAKE, LOAN_PAY, IPO, SET_PAYOUT, TOGGLE_COO, PROPOSE;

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
				case CREATE -> FirmEngine.create(player, payload.text(), payload.value(), payload.x());
				case DEPOSIT -> FirmEngine.deposit(player, payload.amount());
				case WITHDRAW -> FirmEngine.withdraw(player, payload.amount());
				case INVITE -> FirmEngine.invite(player, payload.text());
				case PROPOSE -> FirmEngine.propose(player, payload.text());
				case CANCEL_INVITE -> FirmEngine.cancelInvite(player, payload.text());
				case ACCEPT -> FirmEngine.answerInvite(player, payload.value(), true, payload.text());
				case DECLINE -> FirmEngine.answerInvite(player, payload.value(), false, "");
				case KICK -> FirmEngine.kick(player, payload.text());
				case TOGGLE_ROLE -> FirmEngine.toggleRole(player, payload.text());
				case TOGGLE_COO -> FirmEngine.toggleCoo(player, payload.text());
				case LEAVE -> FirmEngine.leave(player);
				case CLOSE -> FirmEngine.close(player);
				case LINK_SHOP -> FirmEngine.linkShop(player, payload.value());
				case LINK_PLOT -> FirmEngine.linkPlot(player, payload.text(), payload.x(), payload.z());
				case PAY_TAX -> FirmEngine.payLandTax(player);
				case SET_SUB -> FirmEngine.setSubSpecialty(player, payload.value());
				case SET_SALARY -> com.cmsj.firm.FirmFinanceEngine.setSalary(player, payload.value(), payload.amount());
				case LOAN_TAKE -> com.cmsj.firm.FirmFinanceEngine.takeLoan(player, payload.amount());
				case LOAN_PAY -> com.cmsj.firm.FirmFinanceEngine.repayLoan(player, payload.amount());
				case IPO -> com.cmsj.firm.FirmFinanceEngine.ipo(player, payload.value());
				case SET_PAYOUT -> com.cmsj.firm.FirmFinanceEngine.setPayout(player, payload.value());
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

	/** {@code salary}: o que recebe por dia. Contrato e valores só vão para o próprio membro e para a chefia. */
	public record MemberRow(String uuid, String name, int role, boolean online, FirmData.Contract contract, long salary,
			long commissionTotal, boolean me) {
	}

	/** Convite: na visão de quem foi convidado, {@code id} é a empresa; na da empresa, o UUID do convidado. */
	public record InviteRow(String id, String name, FirmData.Contract contract, long salary) {
	}

	/** Linha do registro de itens; {@code hoursAgo}: há quantas horas. */
	public record LogRow(int hoursAgo, String name, String where, String item, int amount) {
	}

	private static void writeContract(RegistryFriendlyByteBuf buf, FirmData.Contract c) {
		buf.writeVarInt(c.role());
		buf.writeVarLong(c.salary() + 1);
		buf.writeVarInt(c.daysLeft());
		buf.writeVarInt(c.commission());
		buf.writeVarLong(c.penalty());
	}

	private static FirmData.Contract readContract(RegistryFriendlyByteBuf buf) {
		return new FirmData.Contract(buf.readVarInt(), buf.readVarLong() - 1, buf.readVarInt(), buf.readVarInt(), buf.readVarLong());
	}

	private static InviteRow inviteRow(String id, String name, FirmData.Firm firm, FirmData.Contract c) {
		return new InviteRow(id, name, c, c.salary() >= 0 ? c.salary() : firm.finance.salaryFor(c.role()));
	}

	/** {@code today}: o que a loja faturou nas últimas 24 horas. */
	public record ShopRow(int id, String where, boolean linked, boolean mine, String ownerName, long today) {
	}

	/** Fase 2: salários, empréstimo, bolsa e o faturamento hora a hora (relatório). */
	public record FinanceView(long salaryManager, long salaryEmployee, long owedSalary, long loanDebt, int loanDaysLeft,
			int loanOverdue, long loanLimit, boolean listed, long floatShares, long soldShares, int payout, double sharePrice,
			long dividendsPaid, long lastDayRevenue, List<Long> hourly, int level, long npcShares, long lastNpcTrade,
			float sentiment) {

		static final FinanceView EMPTY = new FinanceView(0, 0, 0, 0, 0, 0, 0, false, 0, 0, 0, 0, 0, 0, List.of(), 1, 0, 0, 0);

		void write(RegistryFriendlyByteBuf buf) {
			buf.writeVarLong(salaryManager);
			buf.writeVarLong(salaryEmployee);
			buf.writeVarLong(owedSalary);
			buf.writeVarLong(loanDebt);
			buf.writeVarInt(loanDaysLeft);
			buf.writeVarInt(loanOverdue);
			buf.writeVarLong(loanLimit);
			buf.writeBoolean(listed);
			buf.writeVarLong(floatShares);
			buf.writeVarLong(soldShares);
			buf.writeVarInt(payout);
			buf.writeDouble(sharePrice);
			buf.writeVarLong(dividendsPaid);
			buf.writeVarLong(lastDayRevenue);
			buf.writeVarInt(hourly.size());
			hourly.forEach(buf::writeVarLong);
			buf.writeVarInt(level);
			buf.writeVarLong(npcShares);
			buf.writeLong(lastNpcTrade);
			buf.writeFloat(sentiment);
		}

		static FinanceView read(RegistryFriendlyByteBuf buf) {
			long salaryManager = buf.readVarLong();
			long salaryEmployee = buf.readVarLong();
			long owed = buf.readVarLong();
			long debt = buf.readVarLong();
			int daysLeft = buf.readVarInt();
			int overdue = buf.readVarInt();
			long limit = buf.readVarLong();
			boolean listed = buf.readBoolean();
			long floatShares = buf.readVarLong();
			long sold = buf.readVarLong();
			int payout = buf.readVarInt();
			double price = buf.readDouble();
			long paid = buf.readVarLong();
			long lastDay = buf.readVarLong();
			int n = Math.min(buf.readVarInt(), 200);
			List<Long> hourly = new ArrayList<>(n);
			for (int i = 0; i < n; i++) {
				hourly.add(buf.readVarLong());
			}
			return new FinanceView(salaryManager, salaryEmployee, owed, debt, daysLeft, overdue, limit, listed, floatShares, sold,
					payout, price, paid, lastDay, hourly, buf.readVarInt(), buf.readVarLong(), buf.readLong(), buf.readFloat());
		}
	}

	public record PlotRow(String dimension, int x, int z, boolean linked, boolean mine, String ownerName) {
	}

	/** O que a aba Empresa mostra. {@code firmId} -1 = o jogador não está em empresa. */
	public record FirmView(int firmId, String name, String ticker, String specialty, long cash, long revenueToday,
			long revenueTotal, int myRole, List<MemberRow> members, List<InviteRow> sentInvites, List<ShopRow> shops,
			List<PlotRow> plots, int firmPlots, int hoursToTax, long landOwed, int landOverdue,
			List<InviteRow> receivedInvites, String subSpecialty, FinanceView finance, long payroll, List<LogRow> log) {

		public static final FirmView EMPTY = new FirmView(-1, "", "", "", 0, 0, 0, -1, List.of(), List.of(), List.of(),
				List.of(), 0, 24, 0, 0, List.of(), "", FinanceView.EMPTY, 0, List.of());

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
				writeContract(buf, m.contract());
				buf.writeVarLong(m.salary());
				buf.writeVarLong(m.commissionTotal());
				buf.writeBoolean(m.me());
			});
			writeInvites(buf, sentInvites);
			buf.writeVarInt(shops.size());
			shops.forEach(s -> {
				buf.writeVarInt(s.id());
				buf.writeUtf(s.where(), 64);
				buf.writeBoolean(s.linked());
				buf.writeBoolean(s.mine());
				buf.writeUtf(s.ownerName(), 64);
				buf.writeVarLong(s.today());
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
			buf.writeUtf(subSpecialty, 32);
			finance.write(buf);
			buf.writeVarLong(payroll);
			buf.writeVarInt(log.size());
			log.forEach(l -> {
				buf.writeVarInt(l.hoursAgo());
				buf.writeUtf(l.name(), 64);
				buf.writeUtf(l.where(), 64);
				buf.writeUtf(l.item(), 256);
				buf.writeInt(l.amount());
			});
		}

		private static void writeInvites(RegistryFriendlyByteBuf buf, List<InviteRow> invites) {
			buf.writeVarInt(invites.size());
			invites.forEach(i -> {
				buf.writeUtf(i.id(), 64);
				buf.writeUtf(i.name(), 64);
				writeContract(buf, i.contract());
				buf.writeVarLong(i.salary());
			});
		}

		private static List<InviteRow> readInvites(RegistryFriendlyByteBuf buf) {
			int n = Math.min(buf.readVarInt(), 200);
			List<InviteRow> list = new ArrayList<>(n);
			for (int i = 0; i < n; i++) {
				list.add(new InviteRow(buf.readUtf(64), buf.readUtf(64), readContract(buf), buf.readVarLong()));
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
				members.add(new MemberRow(buf.readUtf(64), buf.readUtf(64), buf.readVarInt(), buf.readBoolean(), readContract(buf),
						buf.readVarLong(), buf.readVarLong(), buf.readBoolean()));
			}
			List<InviteRow> sent = readInvites(buf);
			n = Math.min(buf.readVarInt(), 1000);
			List<ShopRow> shops = new ArrayList<>(n);
			for (int i = 0; i < n; i++) {
				shops.add(new ShopRow(buf.readVarInt(), buf.readUtf(64), buf.readBoolean(), buf.readBoolean(), buf.readUtf(64),
						buf.readVarLong()));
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
					firmPlots, hoursToTax, landOwed, landOverdue, received, buf.readUtf(32), FinanceView.read(buf), buf.readVarLong(), readLog(buf));
		}

		private static List<LogRow> readLog(RegistryFriendlyByteBuf buf) {
			int n = Math.min(buf.readVarInt(), LOG_ROWS);
			List<LogRow> list = new ArrayList<>(n);
			for (int i = 0; i < n; i++) {
				list.add(new LogRow(buf.readVarInt(), buf.readUtf(64), buf.readUtf(64), buf.readUtf(256), buf.readInt()));
			}
			return list;
		}
	}

	private static final int LOG_ROWS = 80;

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
					received.add(inviteRow(String.valueOf(f.id), f.name, f, f.invites.get(me).contract()));
				}
			}
			return received.isEmpty() ? FirmView.EMPTY : new FirmView(-1, "", "", "", 0, 0, 0, -1, List.of(), List.of(),
					List.of(), List.of(), 0, 24, 0, 0, received, "", FinanceView.EMPTY, 0, List.of());
		}
		boolean boss = FirmData.isBoss(firm.roleOf(me));
		List<MemberRow> members = new ArrayList<>();
		firm.members.forEach((uuid, m) -> members.add(new MemberRow(uuid.toString(), m.name, m.role,
				server.getPlayerList().getPlayer(uuid) != null,
				boss || uuid.equals(me) ? m.contract : FirmData.Contract.STANDARD,
				boss || uuid.equals(me) ? firm.finance.salaryOf(m) : 0, boss || uuid.equals(me) ? m.commissionTotal : 0, uuid.equals(me))));
		members.sort((a, b) -> a.role() != b.role() ? FirmData.rank(a.role()) - FirmData.rank(b.role())
				: a.name().compareToIgnoreCase(b.name()));
		List<InviteRow> sent = new ArrayList<>();
		List<LogRow> log = new ArrayList<>();
		if (boss) {
			firm.invites.forEach((uuid, offer) -> sent.add(inviteRow(uuid.toString(), offer.name(), firm, offer.contract())));
			long now = com.cmsj.market.MarketEngine.data(server).totalHours;
			for (FirmData.LogEntry e : data.logOf(firm.id).reversed()) {
				if (log.size() >= LOG_ROWS) {
					break;
				}
				log.add(new LogRow((int) Math.clamp(now - e.hour(), 0, 99999), e.name(), e.where(), e.item(), e.amount()));
			}
		}
		// Contrato novo proposto a mim, que já sou membro.
		FirmData.Offer mine0 = firm.invites.get(me);
		List<InviteRow> received = mine0 == null ? List.of()
				: List.of(inviteRow(String.valueOf(firm.id), firm.name, firm, mine0.contract()));
		long payroll = firm.members.values().stream().mapToLong(firm.finance::salaryOf).sum();

		// Lojas: as minhas (vinculadas ou não) e as dos outros membros que estão na empresa.
		List<ShopRow> shops = new ArrayList<>();
		for (UUID member : firm.members.keySet()) {
			boolean mine = member.equals(me);
			for (CareerData.Shop shop : CareerEngine.profile(server, member).shops) {
				boolean linked = shop.company == firm.id;
				if (mine || linked) {
					shops.add(new ShopRow(shop.id, shop.pos.getX() + " " + shop.pos.getY() + " " + shop.pos.getZ(), linked, mine,
							firm.members.get(member).name, shop.history.stream().mapToLong(Long::longValue).sum()));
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
				received, firm.subSpecialty, finance(firm, me), payroll, log);
	}

	private static FinanceView finance(FirmData.Firm firm, UUID me) {
		FirmData.Finance f = firm.finance;
		List<Long> hourly = new ArrayList<>(firm.history);
		hourly.add(firm.pendingRevenue);
		return new FinanceView(f.salaryManager, f.salaryEmployee, f.owedSalary.getOrDefault(me, 0L), f.loanDebt, f.loanDaysLeft,
				f.loanOverdue, com.cmsj.firm.FirmFinanceEngine.loanLimit(firm), f.listed, f.floatShares, f.soldShares(), f.payout,
				com.cmsj.firm.FirmFinanceEngine.sharePrice(firm), f.dividendsPaid, f.lastDayRevenue, hourly,
				com.cmsj.firm.FirmLevels.level(firm), f.npcShares, f.lastNpcTrade,
				f.listed ? (float) com.cmsj.firm.FirmFinanceEngine.sentiment(firm) : 0f);
	}
}
