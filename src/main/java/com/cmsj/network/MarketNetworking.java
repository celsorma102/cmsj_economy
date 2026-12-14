package com.cmsj.network;

import com.cmsj.Advancements;
import com.cmsj.Lang;
import com.cmsj.bank.BankData;
import com.cmsj.bank.BankEngine;
import com.cmsj.career.CareerData;
import com.cmsj.career.CareerEngine;
import com.cmsj.career.CareerLevels;
import com.cmsj.contract.ContractData;
import com.cmsj.contract.ContractEngine;
import com.cmsj.economy.Economy;
import com.cmsj.market.AuctionData;
import com.cmsj.market.AuctionEngine;
import com.cmsj.market.MarketCatalog;
import com.cmsj.market.MarketData;
import com.cmsj.market.MarketEngine;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;

/** Lado do servidor: recebe pedidos da tela do mercado e responde com o estado atualizado. */
public final class MarketNetworking {
	private MarketNetworking() {
	}

	public static void registerServer() {
		ServerPlayNetworking.registerGlobalReceiver(MarketPayloads.RequestMarket.TYPE, (payload, context) ->
				Lang.run(context.player(), () -> sendSnapshot(context.player(), payload.open())));
		registerBank();
		LandPayloads.registerServer();
		FirmPayloads.registerServer();

		ServerPlayNetworking.registerGlobalReceiver(MarketPayloads.Trade.TYPE, (payload, context) -> Lang.run(context.player(), () -> {
			ServerPlayer player = context.player();
			boolean success;
			String message;
			boolean contractsChanged = false;
			switch (payload.action()) {
				case BUY, SELL, BUY_OFFER -> {
					MarketEngine.TradeResult result = switch (payload.action()) {
						case BUY -> MarketEngine.buy(player, payload.itemId(), payload.amount());
						case SELL -> MarketEngine.sell(player, payload.itemId(), payload.amount());
						default -> MarketEngine.buyOffer(player, payload.offerId());
					};
					success = result.success();
					message = result.message();
				}
				case BID_AUCTION -> {
					AuctionEngine.Result result = AuctionEngine.bid(player, payload.offerId());
					success = result.success();
					message = result.message();
				}
				case CREATE_ORDER, CANCEL_ORDER, REGISTER_SHOP, SHOP_MARGIN, REMOVE_SHOP -> {
					CareerEngine.Result result = switch (payload.action()) {
						case CREATE_ORDER -> CareerEngine.createOrder(player, payload.itemId(), payload.amount());
						case CANCEL_ORDER -> CareerEngine.cancelOrder(player, payload.offerId());
						case REGISTER_SHOP -> CareerEngine.registerShop(player);
						case SHOP_MARGIN -> CareerEngine.cycleMargin(player, payload.offerId());
						default -> CareerEngine.removeShop(player, payload.offerId());
					};
					success = result.success();
					message = result.message();
				}
				default -> {
					ContractEngine.Result result = switch (payload.action()) {
						case ACCEPT_CONTRACT -> ContractEngine.accept(player, payload.offerId());
						case DELIVER_CONTRACT -> ContractEngine.deliver(player, payload.offerId());
						default -> ContractEngine.abandon(player, payload.offerId());
					};
					success = result.success();
					message = result.message();
					contractsChanged = true;
				}
			}
			send(player, false, success ? 1 : 2, message);
			if (contractsChanged) {
				syncHud(player);
			}
		}));
	}

	private static void registerBank() {
		ServerPlayNetworking.registerGlobalReceiver(MarketPayloads.BankRequest.TYPE, (payload, context) -> Lang.run(context.player(), () -> {
			ServerPlayer player = context.player();
			BankEngine.Result result = switch (payload.action()) {
				case DEPOSIT -> BankEngine.deposit(player, payload.amount());
				case WITHDRAW -> BankEngine.withdraw(player, payload.amount());
				case TAKE_LOAN -> BankEngine.takeLoan(player, payload.amount());
				case REPAY_LOAN -> BankEngine.repay(player, payload.id());
				case BUY_SHARES -> BankEngine.buyShares(player, payload.id(), payload.amount());
				case SELL_SHARES -> BankEngine.sellShares(player, payload.id(), payload.amount());
				case INVEST -> com.cmsj.bank.BankProducts.invest(player, payload.amount(), payload.id());
				case INSURE -> com.cmsj.bank.BankProducts.insure(player, payload.id());
				case BUY_LICENSE -> com.cmsj.bank.BankProducts.buyLicense(player, payload.id());
			};
			send(player, false, result.success() ? 1 : 2, result.message());
		}));
		ServerPlayNetworking.registerGlobalReceiver(MarketPayloads.TransferRequest.TYPE, (payload, context) -> Lang.run(context.player(), () -> {
			ServerPlayer player = context.player();
			BankEngine.Result result = com.cmsj.bank.TransferEngine.send(player, payload.target(), payload.amount(), payload.fromAccount());
			send(player, false, result.success() ? 1 : 2, result.message());
		}));
	}

	/** Resposta a um pedido da tela: snapshot novo com a mensagem de sucesso ou erro. */
	static void reply(ServerPlayer player, boolean success, String message) {
		send(player, false, success ? 1 : 2, message);
	}

	public static void sendSnapshot(ServerPlayer player, boolean open) {
		send(player, open, 0, "");
	}

	/** Aba do mercado que a tela abre (-1 = a última usada). */
	public static final int TAB_BANK = 5;

	/** Abre o mercado direto numa aba (o Caixa abre no Banco). */
	public static void openAt(ServerPlayer player, int tab) {
		Advancements.grant(player, "use_caixa");
		Lang.run(player, () -> send(player, true, 0, "", tab));
	}

	/** Atualiza o HUD de contratos do jogador. */
	public static void syncHud(ServerPlayer player) {
		ContractData data = ContractEngine.data(player.level().getServer());
		ServerPlayNetworking.send(player, new MarketPayloads.ContractHud(rows(data.activeOf(player.getUUID()))));
	}

	private static List<MarketPayloads.ContractRow> rows(List<ContractData.Contract> contracts) {
		List<MarketPayloads.ContractRow> rows = new ArrayList<>();
		for (ContractData.Contract c : contracts) {
			rows.add(new MarketPayloads.ContractRow(c.id, c.itemId, c.quantity, c.delivered, c.reward, c.hoursLeft,
					c.deadlineHours, c.tier, c.giver, c.urgent, ContractEngine.repGain(c),
					ContractEngine.failPenalty(c), ContractEngine.abandonPenalty(c), c.caravan));
		}
		return rows;
	}

	private static void send(ServerPlayer player, boolean open, int messageKind, String message) {
		send(player, open, messageKind, message, -1);
	}

	private static void send(ServerPlayer player, boolean open, int messageKind, String message, int tab) {
		MinecraftServer server = player.level().getServer();
		Economy.ensureAccount(server, player.getUUID());
		MarketData data = MarketEngine.data(server);
		CareerData.Profile profile = CareerEngine.profile(server, player.getUUID());
		boolean preview = CareerLevels.preview(profile.level());

		List<MarketPayloads.ItemRow> items = new ArrayList<>();
		for (MarketCatalog.Entry entry : MarketCatalog.all()) {
			MarketData.ItemState state = data.state(entry.id());
			float[] history = new float[state.history.size()];
			for (int i = 0; i < history.length; i++) {
				history[i] = state.history.get(i);
			}
			Long arrived = data.available.get(entry.id());
			int hoursListed = arrived == null ? -1 : (int) Math.max(0, data.totalHours - arrived);
			items.add(new MarketPayloads.ItemRow(entry.id(), entry.category().ordinal(), entry.basePrice(),
					MarketEngine.buyPriceFor(player, data, entry), MarketEngine.sellPriceFor(player, data, entry),
					entry.unitFactor(), MarketEngine.eventEffect(data, entry), state.boughtToday, state.soldToday,
					hoursListed, history, entry.sellOnly(),
					MarketEngine.midPrice(data, entry), preview && arrived == null && data.upcoming.contains(entry.id())));
		}

		List<MarketPayloads.EventRow> events = new ArrayList<>();
		for (MarketData.ActiveEvent event : data.events) {
			events.add(new MarketPayloads.EventRow(event.event.title(), event.event.description(),
					event.duration - event.elapsed, event.event.isPriceUp()));
		}
		for (com.cmsj.data.SeasonalEvents.Def def : com.cmsj.data.SeasonalEvents.active(data.totalHours)) {
			events.add(new MarketPayloads.EventRow("★ " + def.title(), def.description(), def.hoursLeft(data.totalHours),
					def.favorable()));
		}

		List<MarketPayloads.OfferRow> offers = new ArrayList<>();
		for (MarketData.Offer offer : data.offers) {
			offers.add(new MarketPayloads.OfferRow(offer.id, offer.stack.copy(), offer.price, offer.hoursLeft, offer.legendary));
		}

		ContractData contracts = ContractEngine.data(server);
		List<ContractData.Contract> board = new ArrayList<>();
		for (ContractData.Contract c : contracts.board) {
			if (ContractEngine.visibleTo(server, player.getUUID(), c)) {
				board.add(c);
			}
		}
		MarketPayloads.ContractView contractView = new MarketPayloads.ContractView(
				contracts.reputationOf(player.getUUID()), contracts.completed.getOrDefault(player.getUUID(), 0),
				ContractEngine.slotsFor(server, player.getUUID()), rows(board), rows(contracts.activeOf(player.getUUID())));

		List<MarketPayloads.GoalRow> goals = new ArrayList<>();
		for (CareerData.Goal g : profile.goals) {
			goals.add(new MarketPayloads.GoalRow(CareerEngine.describe(g), g.progress, g.target, g.xp, g.done,
					CareerEngine.isMoneyGoal(g)));
		}
		List<MarketPayloads.OrderRow> orders = new ArrayList<>();
		for (CareerData.Order o : profile.orders) {
			orders.add(new MarketPayloads.OrderRow(o.id, o.itemId, o.quantity, o.maxPrice, o.hoursLeft));
		}
		List<MarketPayloads.ShopRow> shops = new ArrayList<>();
		for (CareerData.Shop s : profile.shops) {
			shops.add(new MarketPayloads.ShopRow(s.id, s.dimension, s.pos.getX(), s.pos.getY(), s.pos.getZ(),
					CareerLevels.SHOP_MARGINS[Math.clamp(s.margin, 0, CareerLevels.SHOP_MARGINS.length - 1)],
					s.lastRevenue, s.lastSold, s.revenueTotal, s.status,
					com.cmsj.career.ShopRules.category(s) == null ? -1 : com.cmsj.career.ShopRules.category(s).ordinal()));
		}
		MarketPayloads.CareerView careerView = new MarketPayloads.CareerView(profile.level(), profile.xp,
				CareerEngine.seasonTheme(profile.season).ordinal(), CareerEngine.seasonHoursLeft(data.totalHours),
				profile.seasonPoints, CareerEngine.SEASON_GOAL, profile.seasonDone, goals, orders, shops);

		ServerPlayNetworking.send(player, new MarketPayloads.Snapshot(open,
				Economy.getBalance(server, player.getUUID()), data.totalHours, data.hourTicks,
				messageKind, message, items, events, offers, contractView, careerView, bankView(server, player),
				companies(server, player), auctions(server, player), tab, LandPayloads.view(player), FirmPayloads.view(player),
				TaxPayloads.view(player), com.cmsj.bank.TransferEngine.players(server, player.getUUID())));
		checkAdvancements(server, player, profile.level(), contracts);
	}

	private static MarketPayloads.BankView bankView(MinecraftServer server, ServerPlayer player) {
		BankData bank = BankEngine.data(server);
		List<MarketPayloads.LoanRow> loans = new ArrayList<>();
		for (BankData.Loan l : bank.loansOf(player.getUUID())) {
			loans.add(new MarketPayloads.LoanRow(l.id, l.principal, l.debtCents(), l.hoursLeft, l.overdueHours));
		}
		long cost = com.cmsj.firm.FirmFinanceEngine.portfolioCost(server, player.getUUID());
		for (BankData.Holding h : bank.holdingsOf(player.getUUID()).values()) {
			cost += h.cost;
		}
		List<MarketPayloads.InvestmentRow> investments = new ArrayList<>();
		for (BankData.Investment v : bank.investmentsOf(player.getUUID())) {
			investments.add(new MarketPayloads.InvestmentRow(v.id, v.principal, v.payout, v.hoursLeft, v.totalHours));
		}
		BankData.Policy policy = bank.insurance.get(player.getUUID());
		List<MarketPayloads.LicenseRow> licenses = new ArrayList<>();
		for (var e : bank.licensesOf(player.getUUID()).entrySet()) {
			try {
				licenses.add(new MarketPayloads.LicenseRow(com.cmsj.market.MarketCategory.valueOf(e.getKey()).ordinal(), e.getValue()));
			} catch (IllegalArgumentException ignored) {
				// categoria que não existe mais
			}
		}
		licenses.sort(java.util.Comparator.comparingInt(MarketPayloads.LicenseRow::category));
		return new MarketPayloads.BankView(bank.account(player.getUUID()), BankEngine.loanLimit(server, player.getUUID()),
				loans, BankEngine.portfolioValue(bank, player.getUUID())
						+ com.cmsj.firm.FirmFinanceEngine.portfolioValue(server, player.getUUID()), cost, BankEngine.nearBranch(player),
				BankEngine.dividendsTotal(bank, player.getUUID()), BankEngine.expectedDividend(bank, player.getUUID())
						+ com.cmsj.firm.FirmFinanceEngine.expectedDividend(server, player.getUUID()),
				investments, policy == null ? -1 : policy.plan, policy == null ? 0 : policy.hoursToBill, licenses);
	}

	private static List<MarketPayloads.AuctionRow> auctions(MinecraftServer server, ServerPlayer player) {
		List<MarketPayloads.AuctionRow> rows = new ArrayList<>();
		for (AuctionData.Auction a : AuctionEngine.data(server).auctions) {
			boolean mine = player.getUUID().equals(a.leader);
			rows.add(new MarketPayloads.AuctionRow(a.id, a.stack.copy(), a.bid, AuctionEngine.nextBid(a),
					a.leader != null ? a.leaderName : a.rivalLeads ? a.rival : "", mine, a.rivalLeads, a.hoursLeft, a.bids));
		}
		return rows;
	}

	/** Conquistas que dependem do estado atual (dadas também a quem já cumpria antes delas existirem). */
	private static void checkAdvancements(MinecraftServer server, ServerPlayer player, int level, ContractData contracts) {
		BankData bank = BankEngine.data(server);
		long worth = Economy.getBalance(server, player.getUUID()) + bank.account(player.getUUID())
				+ BankEngine.portfolioValue(bank, player.getUUID());
		Advancements.checkNetWorth(player, worth);
		if (level >= 10) {
			Advancements.grant(player, "career_10");
		}
		if (level >= 25) {
			Advancements.grant(player, "career_25");
		}
		if (level >= CareerLevels.MAIN_MAX) {
			Advancements.grant(player, "career_50");
		}
		if (level > CareerLevels.MAIN_MAX) {
			Advancements.grant(player, "prestige");
		}
		int done = contracts.completed.getOrDefault(player.getUUID(), 0);
		if (done >= 1) {
			Advancements.grant(player, "first_contract");
		}
		if (done >= 10) {
			Advancements.grant(player, "contracts_10");
		}
		if (ContractEngine.levelOf(server, player.getUUID()).maxTier >= 5) {
			Advancements.grant(player, "legendary_rep");
		}
	}

	private static List<MarketPayloads.CompanyRow> companies(MinecraftServer server, ServerPlayer player) {
		BankData bank = BankEngine.data(server);
		var holdings = bank.holdingsOf(player.getUUID());
		List<MarketPayloads.CompanyRow> rows = new ArrayList<>();
		for (BankData.Company c : bank.companies) {
			float[] history = new float[c.history.size()];
			for (int i = 0; i < history.length; i++) {
				history[i] = c.history.get(i);
			}
			BankData.Holding h = holdings.get(String.valueOf(c.id));
			int category;
			try {
				category = com.cmsj.market.MarketCategory.valueOf(c.category).ordinal();
			} catch (IllegalArgumentException e) {
				category = com.cmsj.market.MarketCategory.MISC.ordinal();
			}
			rows.add(new MarketPayloads.CompanyRow(c.id, c.name, c.ticker, category, c.price(), history,
					h == null ? 0 : h.shares, h == null ? 0 : h.cost, BankEngine.effectiveYield(c)));
		}
		// Empresas de jogadores com capital aberto (id negativo; o preço vem do caixa e do faturamento).
		for (com.cmsj.firm.FirmData.Firm firm : com.cmsj.firm.FirmEngine.data(server).firms.values()) {
			if (!firm.finance.listed) {
				continue;
			}
			float[] history = new float[firm.finance.priceHistory.size()];
			for (int i = 0; i < history.length; i++) {
				history[i] = firm.finance.priceHistory.get(i);
			}
			com.cmsj.firm.FirmData.Holding h = firm.finance.shareholders.get(player.getUUID());
			double price = com.cmsj.firm.FirmFinanceEngine.sharePrice(firm);
			rows.add(new MarketPayloads.CompanyRow(com.cmsj.firm.FirmFinanceEngine.stockId(firm), "⌂ " + firm.name, firm.ticker,
					com.cmsj.firm.FirmEngine.specialty(firm).ordinal(), price, history, h == null ? 0 : h.shares,
					h == null ? 0 : h.cost, com.cmsj.firm.FirmFinanceEngine.dividendPerShare(firm) / price));
		}
		return rows;
	}
}
