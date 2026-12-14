package com.cmsj.network;

import com.cmsj.CMSJ_economy;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** Pacotes trocados entre a tela do mercado (cliente) e o servidor. */
public final class MarketPayloads {
	private MarketPayloads() {
	}

	public static void register() {
		PayloadTypeRegistry.serverboundPlay().register(RequestMarket.TYPE, RequestMarket.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Trade.TYPE, Trade.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(BankRequest.TYPE, BankRequest.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(TransferRequest.TYPE, TransferRequest.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Snapshot.TYPE, Snapshot.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(ContractHud.TYPE, ContractHud.CODEC);
		LandPayloads.register();
		FirmPayloads.register();
	}

	/** Cliente pede os dados do mercado (ao abrir a tela pela tecla). */
	public record RequestMarket(boolean open) implements CustomPacketPayload {
		public static final Type<RequestMarket> TYPE = new Type<>(CMSJ_economy.id("request_market"));
		public static final StreamCodec<RegistryFriendlyByteBuf, RequestMarket> CODEC =
				CustomPacketPayload.codec(RequestMarket::write, RequestMarket::read);

		private void write(RegistryFriendlyByteBuf buf) {
			buf.writeBoolean(open);
		}

		private static RequestMarket read(RegistryFriendlyByteBuf buf) {
			return new RequestMarket(buf.readBoolean());
		}

		@Override
		public Type<RequestMarket> type() {
			return TYPE;
		}
	}

	public enum Action {
		BUY, SELL, BUY_OFFER, ACCEPT_CONTRACT, DELIVER_CONTRACT, ABANDON_CONTRACT,
		CREATE_ORDER, CANCEL_ORDER, REGISTER_SHOP, SHOP_MARGIN, REMOVE_SHOP, BID_AUCTION;

		static Action byOrdinal(int i) {
			Action[] values = values();
			return i >= 0 && i < values.length ? values[i] : BUY;
		}
	}

	/** Cliente pede uma compra ou venda. {@code offerId} é o id da oferta ou do contrato. */
	public record Trade(Action action, String itemId, int amount, int offerId) implements CustomPacketPayload {
		public static final Type<Trade> TYPE = new Type<>(CMSJ_economy.id("trade"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Trade> CODEC =
				CustomPacketPayload.codec(Trade::write, Trade::read);

		private void write(RegistryFriendlyByteBuf buf) {
			buf.writeVarInt(action.ordinal());
			buf.writeUtf(itemId, 256);
			buf.writeVarInt(amount);
			buf.writeVarInt(offerId);
		}

		private static Trade read(RegistryFriendlyByteBuf buf) {
			return new Trade(Action.byOrdinal(buf.readVarInt()), buf.readUtf(256), buf.readVarInt(), buf.readVarInt());
		}

		@Override
		public Type<Trade> type() {
			return TYPE;
		}
	}

	/**
	 * Um item do mercado como a tela precisa dele. Preços em centavos. {@code hoursListed} é há quantas
	 * horas o item está à venda, ou {@code -1} se ele não está à venda agora (ainda pode ser vendido).
	 * {@code midPrice}: preço justo de agora (o histórico guarda esse preço). {@code sellOnly}: item de
	 * progressão, que o mercado nunca vende. {@code upcoming}: chega na próxima troca (só com a prévia da carreira).
	 */
	public record ItemRow(String id, int category, long basePrice, double buyPrice, double sellPrice,
			double unitFactor, double eventEffect, int boughtToday, int soldToday, int hoursListed, float[] history,
			boolean sellOnly, double midPrice, boolean upcoming) {
		public boolean forSale() {
			return hoursListed >= 0;
		}

		void write(RegistryFriendlyByteBuf buf) {
			buf.writeUtf(id, 256);
			buf.writeVarInt(category);
			buf.writeVarLong(basePrice);
			buf.writeDouble(buyPrice);
			buf.writeDouble(sellPrice);
			buf.writeDouble(unitFactor);
			buf.writeDouble(eventEffect);
			buf.writeVarInt(boughtToday);
			buf.writeVarInt(soldToday);
			buf.writeVarInt(hoursListed + 1);
			buf.writeVarInt(history.length);
			for (float f : history) {
				buf.writeFloat(f);
			}
			buf.writeBoolean(sellOnly);
			buf.writeDouble(midPrice);
			buf.writeBoolean(upcoming);
		}

		static ItemRow read(RegistryFriendlyByteBuf buf) {
			String id = buf.readUtf(256);
			int category = buf.readVarInt();
			long base = buf.readVarLong();
			double buy = buf.readDouble();
			double sell = buf.readDouble();
			double factor = buf.readDouble();
			double event = buf.readDouble();
			int bought = buf.readVarInt();
			int sold = buf.readVarInt();
			int listed = buf.readVarInt() - 1;
			int n = Math.min(buf.readVarInt(), 256);
			float[] history = new float[n];
			for (int i = 0; i < n; i++) {
				history[i] = buf.readFloat();
			}
			return new ItemRow(id, category, base, buy, sell, factor, event, bought, sold, listed, history, buf.readBoolean(),
					buf.readDouble(), buf.readBoolean());
		}
	}

	public record EventRow(String title, String description, int hoursLeft, boolean priceUp) {
		void write(RegistryFriendlyByteBuf buf) {
			buf.writeUtf(title, 128);
			buf.writeUtf(description, 512);
			buf.writeVarInt(hoursLeft);
			buf.writeBoolean(priceUp);
		}

		static EventRow read(RegistryFriendlyByteBuf buf) {
			return new EventRow(buf.readUtf(128), buf.readUtf(512), buf.readVarInt(), buf.readBoolean());
		}
	}

	public record OfferRow(int id, ItemStack stack, long price, int hoursLeft, boolean legendary) {
		void write(RegistryFriendlyByteBuf buf) {
			buf.writeVarInt(id);
			ItemStack.STREAM_CODEC.encode(buf, stack);
			buf.writeVarLong(price);
			buf.writeVarInt(hoursLeft);
			buf.writeBoolean(legendary);
		}

		static OfferRow read(RegistryFriendlyByteBuf buf) {
			return new OfferRow(buf.readVarInt(), ItemStack.STREAM_CODEC.decode(buf), buf.readVarLong(),
					buf.readVarInt(), buf.readBoolean());
		}
	}

	/**
	 * Estado completo do mercado para um jogador. {@code messageKind}: 0 = sem mensagem,
	 * 1 = sucesso, 2 = erro.
	 */
	public record Snapshot(boolean open, long balance, long totalHours, int hourTicks, int messageKind, String message,
			List<ItemRow> items, List<EventRow> events, List<OfferRow> offers, ContractView contracts, CareerView career,
			BankView bank, List<CompanyRow> companies, List<AuctionRow> auctions, int tab, LandPayloads.LandView land,
			FirmPayloads.FirmView firm, TaxPayloads.TaxView tax, List<PlayerRow> players)
			implements CustomPacketPayload {
		public static final Type<Snapshot> TYPE = new Type<>(CMSJ_economy.id("market_snapshot"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Snapshot> CODEC =
				CustomPacketPayload.codec(Snapshot::write, Snapshot::read);

		private void write(RegistryFriendlyByteBuf buf) {
			buf.writeBoolean(open);
			buf.writeVarLong(balance);
			buf.writeVarLong(totalHours);
			buf.writeVarInt(hourTicks);
			buf.writeVarInt(messageKind);
			buf.writeUtf(message, 512);
			buf.writeVarInt(items.size());
			items.forEach(row -> row.write(buf));
			buf.writeVarInt(events.size());
			events.forEach(row -> row.write(buf));
			buf.writeVarInt(offers.size());
			offers.forEach(row -> row.write(buf));
			contracts.write(buf);
			career.write(buf);
			bank.write(buf);
			buf.writeVarInt(companies.size());
			companies.forEach(c -> c.write(buf));
			buf.writeVarInt(auctions.size());
			auctions.forEach(a -> a.write(buf));
			buf.writeVarInt(tab);
			land.write(buf);
			firm.write(buf);
			tax.write(buf);
			buf.writeVarInt(players.size());
			for (PlayerRow p : players) {
				buf.writeUtf(p.uuid(), 64);
				buf.writeUtf(p.name(), 64);
				buf.writeBoolean(p.online());
			}
		}

		private static Snapshot read(RegistryFriendlyByteBuf buf) {
			boolean open = buf.readBoolean();
			long balance = buf.readVarLong();
			long hours = buf.readVarLong();
			int hourTicks = buf.readVarInt();
			int kind = buf.readVarInt();
			String message = buf.readUtf(512);
			int n = buf.readVarInt();
			List<ItemRow> items = new ArrayList<>(n);
			for (int i = 0; i < n; i++) {
				items.add(ItemRow.read(buf));
			}
			n = buf.readVarInt();
			List<EventRow> events = new ArrayList<>(n);
			for (int i = 0; i < n; i++) {
				events.add(EventRow.read(buf));
			}
			n = buf.readVarInt();
			List<OfferRow> offers = new ArrayList<>(n);
			for (int i = 0; i < n; i++) {
				offers.add(OfferRow.read(buf));
			}
			ContractView contracts = ContractView.read(buf);
			CareerView career = CareerView.read(buf);
			BankView bank = BankView.read(buf);
			n = Math.min(buf.readVarInt(), 512);
			List<CompanyRow> companies = new ArrayList<>(n);
			for (int i = 0; i < n; i++) {
				companies.add(CompanyRow.read(buf));
			}
			n = Math.min(buf.readVarInt(), 16);
			List<AuctionRow> auctions = new ArrayList<>(n);
			for (int i = 0; i < n; i++) {
				auctions.add(AuctionRow.read(buf));
			}
			return new Snapshot(open, balance, hours, hourTicks, kind, message, items, events, offers, contracts, career,
					bank, companies, auctions, buf.readVarInt(), LandPayloads.LandView.read(buf),
					FirmPayloads.FirmView.read(buf), TaxPayloads.TaxView.read(buf), readPlayers(buf));
		}

		private static List<PlayerRow> readPlayers(RegistryFriendlyByteBuf buf) {
			int n = Math.min(buf.readVarInt(), 2000);
			List<PlayerRow> players = new ArrayList<>(n);
			for (int i = 0; i < n; i++) {
				players.add(new PlayerRow(buf.readUtf(64), buf.readUtf(64), buf.readBoolean()));
			}
			return players;
		}

		@Override
		public Type<Snapshot> type() {
			return TYPE;
		}
	}

	// ------------------------------------------------------------------ contratos

	/** Um contrato como a tela precisa dele. {@code hoursLeft}: no quadro, até sumir; aceito, o prazo. */
	public record ContractRow(int id, String itemId, int quantity, int delivered, long reward, int hoursLeft,
			int deadlineHours, int tier, String giver, boolean urgent, int repGain, int failPenalty, int abandonPenalty,
			boolean caravan) {
		void write(RegistryFriendlyByteBuf buf) {
			buf.writeVarInt(id);
			buf.writeUtf(itemId, 256);
			buf.writeVarInt(quantity);
			buf.writeVarInt(delivered);
			buf.writeVarLong(reward);
			buf.writeVarInt(hoursLeft);
			buf.writeVarInt(deadlineHours);
			buf.writeVarInt(tier);
			buf.writeUtf(giver, 128);
			buf.writeBoolean(urgent);
			buf.writeVarInt(repGain);
			buf.writeVarInt(failPenalty);
			buf.writeVarInt(abandonPenalty);
			buf.writeBoolean(caravan);
		}

		static ContractRow read(RegistryFriendlyByteBuf buf) {
			return new ContractRow(buf.readVarInt(), buf.readUtf(256), buf.readVarInt(), buf.readVarInt(),
					buf.readVarLong(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readUtf(128),
					buf.readBoolean(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readBoolean());
		}

		static void writeList(RegistryFriendlyByteBuf buf, List<ContractRow> rows) {
			buf.writeVarInt(rows.size());
			rows.forEach(row -> row.write(buf));
		}

		static List<ContractRow> readList(RegistryFriendlyByteBuf buf) {
			int n = Math.min(buf.readVarInt(), 64);
			List<ContractRow> rows = new ArrayList<>(n);
			for (int i = 0; i < n; i++) {
				rows.add(read(buf));
			}
			return rows;
		}
	}

	/** Quadro de contratos, contratos aceitos e reputação do jogador. */
	public record ContractView(int reputation, int completed, int slots, List<ContractRow> board, List<ContractRow> active) {
		void write(RegistryFriendlyByteBuf buf) {
			buf.writeVarInt(reputation);
			buf.writeVarInt(completed);
			buf.writeVarInt(slots);
			ContractRow.writeList(buf, board);
			ContractRow.writeList(buf, active);
		}

		static ContractView read(RegistryFriendlyByteBuf buf) {
			return new ContractView(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), ContractRow.readList(buf),
					ContractRow.readList(buf));
		}
	}

	// ------------------------------------------------------------------ banco e bolsa

	public enum BankAction {
		DEPOSIT, WITHDRAW, TAKE_LOAN, REPAY_LOAN, BUY_SHARES, SELL_SHARES,
		/** Renda fixa: {@code amount} centavos, {@code id} = índice do prazo. */
		INVEST,
		/** Seguro: {@code id} = índice do plano, -1 cancela. */
		INSURE,
		/** Licença: {@code id} = ordinal da categoria. */
		BUY_LICENSE;

		static BankAction byOrdinal(int i) {
			BankAction[] values = values();
			return i >= 0 && i < values.length ? values[i] : DEPOSIT;
		}
	}

	/** Cliente pede uma operação no banco ou na bolsa. {@code amount}: centavos ou ações; {@code id}: empréstimo ou empresa. */
	/** Jogador que pode receber uma transferência. */
	public record PlayerRow(String uuid, String name, boolean online) {
	}

	/** Transferir dinheiro para outro jogador (do bolso ou da conta). */
	public record TransferRequest(String target, long amount, boolean fromAccount) implements CustomPacketPayload {
		public static final Type<TransferRequest> TYPE = new Type<>(CMSJ_economy.id("transfer_request"));
		public static final StreamCodec<RegistryFriendlyByteBuf, TransferRequest> CODEC =
				CustomPacketPayload.codec(TransferRequest::write, TransferRequest::read);

		private void write(RegistryFriendlyByteBuf buf) {
			buf.writeUtf(target, 64);
			buf.writeVarLong(amount);
			buf.writeBoolean(fromAccount);
		}

		private static TransferRequest read(RegistryFriendlyByteBuf buf) {
			return new TransferRequest(buf.readUtf(64), buf.readVarLong(), buf.readBoolean());
		}

		@Override
		public Type<TransferRequest> type() {
			return TYPE;
		}
	}

	public record BankRequest(BankAction action, long amount, int id) implements CustomPacketPayload {
		public static final Type<BankRequest> TYPE = new Type<>(CMSJ_economy.id("bank_request"));
		public static final StreamCodec<RegistryFriendlyByteBuf, BankRequest> CODEC =
				CustomPacketPayload.codec(BankRequest::write, BankRequest::read);

		private void write(RegistryFriendlyByteBuf buf) {
			buf.writeVarInt(action.ordinal());
			buf.writeVarLong(amount);
			buf.writeVarInt(id);
		}

		private static BankRequest read(RegistryFriendlyByteBuf buf) {
			return new BankRequest(BankAction.byOrdinal(buf.readVarInt()), buf.readVarLong(), buf.readVarInt());
		}

		@Override
		public Type<BankRequest> type() {
			return TYPE;
		}
	}

	public record LoanRow(int id, long principal, long debt, int hoursLeft, int overdueHours) {
		void write(RegistryFriendlyByteBuf buf) {
			buf.writeVarInt(id);
			buf.writeVarLong(principal);
			buf.writeVarLong(debt);
			buf.writeVarInt(hoursLeft);
			buf.writeVarInt(overdueHours);
		}

		static LoanRow read(RegistryFriendlyByteBuf buf) {
			return new LoanRow(buf.readVarInt(), buf.readVarLong(), buf.readVarLong(), buf.readVarInt(), buf.readVarInt());
		}
	}

	/** Aplicação de renda fixa. */
	public record InvestmentRow(int id, long principal, long payout, int hoursLeft, int totalHours) {
		void write(RegistryFriendlyByteBuf buf) {
			buf.writeVarInt(id);
			buf.writeVarLong(principal);
			buf.writeVarLong(payout);
			buf.writeVarInt(hoursLeft);
			buf.writeVarInt(totalHours);
		}

		static InvestmentRow read(RegistryFriendlyByteBuf buf) {
			return new InvestmentRow(buf.readVarInt(), buf.readVarLong(), buf.readVarLong(), buf.readVarInt(), buf.readVarInt());
		}
	}

	/** Licença ativa: ordinal da categoria e horas (online) restantes. */
	public record LicenseRow(int category, int hoursLeft) {
		void write(RegistryFriendlyByteBuf buf) {
			buf.writeVarInt(category);
			buf.writeVarInt(hoursLeft);
		}

		static LicenseRow read(RegistryFriendlyByteBuf buf) {
			return new LicenseRow(buf.readVarInt(), buf.readVarInt());
		}
	}

	/**
	 * Conta corrente, empréstimos, resumo da carteira de ações e os outros produtos do banco.
	 * {@code insurancePlan}: índice do plano de seguro, -1 sem seguro.
	 */
	public record BankView(long account, long loanLimit, List<LoanRow> loans, long portfolioValue, long portfolioCost,
			boolean nearBranch, long dividendsTotal, long expectedDividend, List<InvestmentRow> investments,
			int insurancePlan, int insuranceHoursToBill, List<LicenseRow> licenses) {
		void write(RegistryFriendlyByteBuf buf) {
			buf.writeVarLong(account);
			buf.writeVarLong(loanLimit);
			buf.writeVarInt(loans.size());
			loans.forEach(l -> l.write(buf));
			buf.writeVarLong(portfolioValue);
			buf.writeVarLong(portfolioCost);
			buf.writeBoolean(nearBranch);
			buf.writeVarLong(dividendsTotal);
			buf.writeVarLong(expectedDividend);
			buf.writeVarInt(investments.size());
			investments.forEach(v -> v.write(buf));
			buf.writeVarInt(insurancePlan + 1);
			buf.writeVarInt(insuranceHoursToBill);
			buf.writeVarInt(licenses.size());
			licenses.forEach(l -> l.write(buf));
		}

		static BankView read(RegistryFriendlyByteBuf buf) {
			long account = buf.readVarLong();
			long limit = buf.readVarLong();
			int n = Math.min(buf.readVarInt(), 8);
			List<LoanRow> loans = new ArrayList<>(n);
			for (int i = 0; i < n; i++) {
				loans.add(LoanRow.read(buf));
			}
			long portfolioValue = buf.readVarLong();
			long portfolioCost = buf.readVarLong();
			boolean near = buf.readBoolean();
			long dividendsTotal = buf.readVarLong();
			long expected = buf.readVarLong();
			n = Math.min(buf.readVarInt(), 16);
			List<InvestmentRow> investments = new ArrayList<>(n);
			for (int i = 0; i < n; i++) {
				investments.add(InvestmentRow.read(buf));
			}
			int plan = buf.readVarInt() - 1;
			int toBill = buf.readVarInt();
			n = Math.min(buf.readVarInt(), 16);
			List<LicenseRow> licenses = new ArrayList<>(n);
			for (int i = 0; i < n; i++) {
				licenses.add(LicenseRow.read(buf));
			}
			return new BankView(account, limit, loans, portfolioValue, portfolioCost, near, dividendsTotal, expected,
					investments, plan, toBill, licenses);
		}
	}

	/** Empresa da bolsa, com as ações que o jogador tem dela. */
	public record CompanyRow(int id, String name, String ticker, int category, double price, float[] history,
			long shares, long cost, double dividendYield) {
		void write(RegistryFriendlyByteBuf buf) {
			buf.writeVarInt(id);
			buf.writeUtf(name, 128);
			buf.writeUtf(ticker, 16);
			buf.writeVarInt(category);
			buf.writeDouble(price);
			buf.writeVarInt(history.length);
			for (float f : history) {
				buf.writeFloat(f);
			}
			buf.writeVarLong(shares);
			buf.writeVarLong(cost);
			buf.writeDouble(dividendYield);
		}

		static CompanyRow read(RegistryFriendlyByteBuf buf) {
			int id = buf.readVarInt();
			String name = buf.readUtf(128);
			String ticker = buf.readUtf(16);
			int category = buf.readVarInt();
			double price = buf.readDouble();
			int n = Math.min(buf.readVarInt(), 256);
			float[] history = new float[n];
			for (int i = 0; i < n; i++) {
				history[i] = buf.readFloat();
			}
			return new CompanyRow(id, name, ticker, category, price, history, buf.readVarLong(), buf.readVarLong(),
					buf.readDouble());
		}
	}

	/** Leilão aberto. {@code leader}: nome de quem lidera ("" = ninguém); {@code mine}: é o jogador. */
	public record AuctionRow(int id, ItemStack stack, long bid, long nextBid, String leader, boolean mine,
			boolean rival, int hoursLeft, int bids) {
		void write(RegistryFriendlyByteBuf buf) {
			buf.writeVarInt(id);
			ItemStack.STREAM_CODEC.encode(buf, stack);
			buf.writeVarLong(bid);
			buf.writeVarLong(nextBid);
			buf.writeUtf(leader, 64);
			buf.writeBoolean(mine);
			buf.writeBoolean(rival);
			buf.writeVarInt(hoursLeft);
			buf.writeVarInt(bids);
		}

		static AuctionRow read(RegistryFriendlyByteBuf buf) {
			return new AuctionRow(buf.readVarInt(), ItemStack.STREAM_CODEC.decode(buf), buf.readVarLong(),
					buf.readVarLong(), buf.readUtf(64), buf.readBoolean(), buf.readBoolean(), buf.readVarInt(),
					buf.readVarInt());
		}
	}

	// ------------------------------------------------------------------ carreira

	public record GoalRow(String description, long progress, long target, int xp, boolean done, boolean money) {
		void write(RegistryFriendlyByteBuf buf) {
			buf.writeUtf(description, 256);
			buf.writeVarLong(progress);
			buf.writeVarLong(target);
			buf.writeVarInt(xp);
			buf.writeBoolean(done);
			buf.writeBoolean(money);
		}

		static GoalRow read(RegistryFriendlyByteBuf buf) {
			return new GoalRow(buf.readUtf(256), buf.readVarLong(), buf.readVarLong(), buf.readVarInt(), buf.readBoolean(),
					buf.readBoolean());
		}
	}

	public record OrderRow(int id, String itemId, int quantity, double maxPrice, int hoursLeft) {
		void write(RegistryFriendlyByteBuf buf) {
			buf.writeVarInt(id);
			buf.writeUtf(itemId, 256);
			buf.writeVarInt(quantity);
			buf.writeDouble(maxPrice);
			buf.writeVarInt(hoursLeft);
		}

		static OrderRow read(RegistryFriendlyByteBuf buf) {
			return new OrderRow(buf.readVarInt(), buf.readUtf(256), buf.readVarInt(), buf.readDouble(), buf.readVarInt());
		}
	}

	/** {@code status}: 0 = ok, 1 = vazio, 2 = baú sumiu. */
	public record ShopRow(int id, String dimension, int x, int y, int z, int marginPercent, long lastRevenue, int lastSold,
			long revenueTotal, int status, int category) {
		void write(RegistryFriendlyByteBuf buf) {
			buf.writeVarInt(id);
			buf.writeUtf(dimension, 256);
			buf.writeVarInt(x);
			buf.writeVarInt(y);
			buf.writeVarInt(z);
			buf.writeVarInt(marginPercent);
			buf.writeVarLong(lastRevenue);
			buf.writeVarInt(lastSold);
			buf.writeVarLong(revenueTotal);
			buf.writeVarInt(status);
			buf.writeVarInt(category + 1);
		}

		static ShopRow read(RegistryFriendlyByteBuf buf) {
			return new ShopRow(buf.readVarInt(), buf.readUtf(256), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
					buf.readVarInt(), buf.readVarLong(), buf.readVarInt(), buf.readVarLong(), buf.readVarInt(), buf.readVarInt() - 1);
		}
	}

	/** Carreira do jogador para a aba "Carreira". */
	public record CareerView(int level, long xp, int seasonTheme, int seasonHoursLeft, long seasonPoints, long seasonGoal,
			boolean seasonDone, List<GoalRow> goals, List<OrderRow> orders, List<ShopRow> shops) {
		void write(RegistryFriendlyByteBuf buf) {
			buf.writeVarInt(level);
			buf.writeVarLong(xp);
			buf.writeVarInt(seasonTheme);
			buf.writeVarInt(seasonHoursLeft);
			buf.writeVarLong(seasonPoints);
			buf.writeVarLong(seasonGoal);
			buf.writeBoolean(seasonDone);
			buf.writeVarInt(goals.size());
			goals.forEach(g -> g.write(buf));
			buf.writeVarInt(orders.size());
			orders.forEach(o -> o.write(buf));
			buf.writeVarInt(shops.size());
			shops.forEach(s -> s.write(buf));
		}

		static CareerView read(RegistryFriendlyByteBuf buf) {
			int level = buf.readVarInt();
			long xp = buf.readVarLong();
			int theme = buf.readVarInt();
			int hours = buf.readVarInt();
			long points = buf.readVarLong();
			long goal = buf.readVarLong();
			boolean done = buf.readBoolean();
			int n = Math.min(buf.readVarInt(), 16);
			List<GoalRow> goals = new ArrayList<>(n);
			for (int i = 0; i < n; i++) {
				goals.add(GoalRow.read(buf));
			}
			n = Math.min(buf.readVarInt(), 32);
			List<OrderRow> orders = new ArrayList<>(n);
			for (int i = 0; i < n; i++) {
				orders.add(OrderRow.read(buf));
			}
			n = Math.min(buf.readVarInt(), 32);
			List<ShopRow> shops = new ArrayList<>(n);
			for (int i = 0; i < n; i++) {
				shops.add(ShopRow.read(buf));
			}
			return new CareerView(level, xp, theme, hours, points, goal, done, goals, orders, shops);
		}
	}

	/** Contratos ativos, enviados sempre que mudam, para o HUD mostrar o progresso durante o jogo. */
	public record ContractHud(List<ContractRow> active) implements CustomPacketPayload {
		public static final Type<ContractHud> TYPE = new Type<>(CMSJ_economy.id("contract_hud"));
		public static final StreamCodec<RegistryFriendlyByteBuf, ContractHud> CODEC =
				CustomPacketPayload.codec(ContractHud::write, ContractHud::read);

		private void write(RegistryFriendlyByteBuf buf) {
			ContractRow.writeList(buf, active);
		}

		private static ContractHud read(RegistryFriendlyByteBuf buf) {
			return new ContractHud(ContractRow.readList(buf));
		}

		@Override
		public Type<ContractHud> type() {
			return TYPE;
		}
	}
}
