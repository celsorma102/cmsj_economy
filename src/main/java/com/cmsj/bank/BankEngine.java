package com.cmsj.bank;

import com.cmsj.Advancements;
import com.cmsj.Lang;
import com.cmsj.block.ModBlocks;
import com.cmsj.contract.ContractEngine;
import com.cmsj.contract.ReputationLevel;
import com.cmsj.economy.Economy;
import com.cmsj.market.MarketCatalog;
import com.cmsj.market.MarketCategory;
import com.cmsj.market.MarketData;
import com.cmsj.market.MarketEngine;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;

import java.text.Normalizer;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Banco (conta corrente e empréstimos) e bolsa de valores.
 * <ul>
 *     <li>Dinheiro no bolso ({@link Economy}) é o único que compra no mercado, mas 90% dele some ao morrer.</li>
 *     <li>Dinheiro na conta corrente fica seguro; é preciso sacar para gastar.</li>
 *     <li>Empréstimos: limite pela estrela dos contratos, até 2 ao mesmo tempo, juros compostos por hora,
 *     prazo de 3 dias; atrasar tira reputação.</li>
 *     <li>Bolsa: 100 empresas fictícias, uma categoria cada; o preço segue o setor, os eventos e notícias.</li>
 * </ul>
 */
public final class BankEngine {
	/** Limite de cada empréstimo por estrela máxima dos contratos (1 a 5), em centavos. */
	private static final long[] LOAN_LIMIT = {10_00, 50_00, 200_00, 750_00, 2500_00};
	private static final int OVERDUE_PENALTY = 25;
	private static final int OVERDUE_DAILY_PENALTY = 10;

	public static final int MAX_SHARES_PER_TRADE = 100_000;

	private static final RandomSource RANDOM = RandomSource.create();

	private BankEngine() {
	}

	public static BankData data(MinecraftServer server) {
		BankData data = server.getDataStorage().computeIfAbsent(BankData.TYPE);
		if (!data.initialized) {
			data.initialized = true;
			generateCompanies(data);
			data.markDirty();
		}
		if (!data.companies.isEmpty() && data.companies.getFirst().dividendYield < 0) {
			assignDividends(data);
			data.markDirty();
		}
		return data;
	}

	public record Result(boolean success, String message) {
		public static Result ok(String message) {
			return new Result(true, message);
		}

		public static Result fail(String message) {
			return new Result(false, message);
		}
	}

	// ------------------------------------------------------------------ conta corrente

	public static long account(MinecraftServer server, UUID player) {
		return data(server).account(player);
	}

	/** Credita direto na conta (renda das lojas, bônus da carreira). */
	public static void credit(MinecraftServer server, UUID player, long cents) {
		if (cents <= 0) {
			return;
		}
		BankData data = data(server);
		long now = data.account(player);
		data.accounts.put(player, now > Long.MAX_VALUE - cents ? Long.MAX_VALUE : now + cents);
		data.markDirty();
	}

	/** Distância máxima até um Caixa ou o sino de uma vila para depositar e sacar. */
	public static final int BRANCH_RADIUS = 6;

	/** Há um Caixa ou um sino perto do jogador? */
	public static boolean nearBranch(ServerPlayer player) {
		BlockPos center = player.blockPosition();
		Level level = player.level();
		for (BlockPos pos : BlockPos.betweenClosed(center.offset(-BRANCH_RADIUS, -BRANCH_RADIUS, -BRANCH_RADIUS),
				center.offset(BRANCH_RADIUS, BRANCH_RADIUS, BRANCH_RADIUS))) {
			BlockState state = level.getBlockState(pos);
			if (state.is(ModBlocks.CAIXA) || state.getBlock() instanceof BellBlock) {
				return true;
			}
		}
		return false;
	}

	private static Result noBranch() {
		return Result.fail(Lang.t("Para depositar ou sacar, fique perto de um Caixa ou do sino de uma vila.",
				Lang.tr("To deposit or withdraw, stand near a Cash Machine or a village bell.")));
	}

	public static Result deposit(ServerPlayer player, long cents) {
		MinecraftServer server = player.level().getServer();
		if (!nearBranch(player)) {
			return noBranch();
		}
		long wallet = Economy.getBalance(server, player.getUUID());
		long amount = Math.min(cents, wallet);
		if (amount <= 0) {
			return Result.fail(Lang.tr("Você não tem dinheiro no bolso para depositar."));
		}
		Economy.add(server, player.getUUID(), -amount);
		credit(server, player.getUUID(), amount);
		return Result.ok(Lang.tr("Depositou ") + Economy.format(amount) + Lang.tr(" na conta corrente. Agora está seguro."));
	}

	public static Result withdraw(ServerPlayer player, long cents) {
		MinecraftServer server = player.level().getServer();
		if (!nearBranch(player)) {
			return noBranch();
		}
		BankData data = data(server);
		long amount = Math.min(cents, data.account(player.getUUID()));
		if (amount <= 0) {
			return Result.fail(Lang.tr("Sua conta corrente está vazia."));
		}
		if (!Economy.add(server, player.getUUID(), amount)) {
			return Result.fail(Lang.tr("Seu bolso não comporta esse valor."));
		}
		data.accounts.put(player.getUUID(), data.account(player.getUUID()) - amount);
		data.markDirty();
		return Result.ok(Lang.tr("Sacou ") + Economy.format(amount) + Lang.t(". Cuidado: " + Math.round(com.cmsj.data.EconomySettings.bank().deathLoss() * 100) + "% do bolso some se você morrer.",
				". Careful: you lose " + Math.round(com.cmsj.data.EconomySettings.bank().deathLoss() * 100) + "% of your pocket if you die."));
	}

	/** Morte: perde 90% do dinheiro no bolso. A conta corrente não é tocada. */
	public static void onDeath(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		long wallet = Economy.getBalance(server, player.getUUID());
		if (wallet <= 0) {
			return;
		}
		long lost = BankProducts.deathLoss(server, player.getUUID(), wallet);
		boolean insured = BankProducts.planOf(data(server), player.getUUID()) != null;
		Economy.setBalance(server, player.getUUID(), wallet - lost);
		if (lost >= 100_00) {
			Advancements.grant(player, "died_rich");
		}
		Lang.say(player, () -> Component.literal(Lang.tr("[Banco] Você morreu e perdeu ") + Economy.format(lost)
				+ Lang.tr(" que estavam no bolso.")).withStyle(ChatFormatting.RED)
				.append(Component.literal(insured ? Lang.t(" O seguro de vida cobriu parte da perda.", " Your life insurance covered part of the loss.")
						: Lang.tr(" Deposite na conta corrente para proteger seu dinheiro.")).withStyle(ChatFormatting.GRAY)));
	}

	// ------------------------------------------------------------------ empréstimos

	/** Maior valor de cada empréstimo para o jogador, pela estrela dos contratos. */
	public static long loanLimit(MinecraftServer server, UUID player) {
		ReputationLevel level = ContractEngine.levelOf(server, player);
		return LOAN_LIMIT[Math.clamp(level.maxTier, 1, LOAN_LIMIT.length) - 1];
	}

	public static Result takeLoan(ServerPlayer player, long requested) {
		MinecraftServer server = player.level().getServer();
		BankData data = data(server);
		List<BankData.Loan> loans = data.loansOf(player.getUUID());
		if (loans.size() >= com.cmsj.data.EconomySettings.bank().maxLoans()) {
			return Result.fail(Lang.tr("Você já tem ") + com.cmsj.data.EconomySettings.bank().maxLoans() + Lang.tr(" empréstimos. Pague um antes de pegar outro."));
		}
		if (loans.stream().anyMatch(l -> l.overdueHours > 0)) {
			return Result.fail(Lang.tr("Você tem empréstimo atrasado: o banco não libera outro até quitar."));
		}
		long limit = loanLimit(server, player.getUUID());
		long amount = Math.clamp(requested, 100, limit);
		if (!Economy.add(server, player.getUUID(), amount)) {
			return Result.fail(Lang.tr("Seu bolso não comporta esse valor."));
		}
		loans.add(new BankData.Loan(data.nextId++, amount, amount, loanHours(), 0));
		data.markDirty();
		double due = amount * Math.pow(1 + com.cmsj.data.EconomySettings.bank().loanRate(), loanHours());
		return Result.ok(Lang.tr("Empréstimo de ") + Economy.format(amount) + Lang.tr(" no bolso. Se pagar no prazo (3 dias), deve cerca de ")
				+ Economy.format(Math.round(due)) + ".");
	}

	/** Paga o máximo possível de um empréstimo: primeiro da conta corrente, depois do bolso. */
	public static Result repay(ServerPlayer player, int id) {
		MinecraftServer server = player.level().getServer();
		BankData data = data(server);
		List<BankData.Loan> loans = data.loansOf(player.getUUID());
		BankData.Loan loan = loans.stream().filter(l -> l.id == id).findFirst().orElse(null);
		if (loan == null) {
			return Result.fail(Lang.tr("Empréstimo não encontrado."));
		}
		long paid = pay(server, player.getUUID(), loan, true);
		if (paid <= 0) {
			return Result.fail(Lang.tr("Sem dinheiro na conta nem no bolso para pagar."));
		}
		if (loan.debt < 0.5) {
			loans.remove(loan);
			data.markDirty();
			Advancements.grant(player, "loan_repaid");
			return Result.ok(Lang.tr("Empréstimo quitado! Pagou ") + Economy.format(paid) + ".");
		}
		data.markDirty();
		return Result.ok(Lang.tr("Pagou ") + Economy.format(paid) + Lang.tr(". Ainda deve ") + Economy.format(loan.debtCents()) + ".");
	}

	/** Tira o que der da conta (e do bolso, se {@code useWallet}) para abater a dívida. Retorna o valor pago. */
	private static long pay(MinecraftServer server, UUID player, BankData.Loan loan, boolean useWallet) {
		BankData data = data(server);
		long owed = loan.debtCents();
		long fromAccount = Math.min(owed, data.account(player));
		data.accounts.put(player, data.account(player) - fromAccount);
		long fromWallet = 0;
		if (useWallet && owed > fromAccount) {
			fromWallet = Math.min(owed - fromAccount, Economy.getBalance(server, player));
			Economy.add(server, player, -fromWallet);
		}
		long paid = fromAccount + fromWallet;
		loan.debt = Math.max(0, loan.debt - paid);
		data.markDirty();
		return paid;
	}

	private static void hourlyLoans(MinecraftServer server, BankData data) {
		for (var entry : data.loans.entrySet()) {
			UUID uuid = entry.getKey();
			ServerPlayer player = server.getPlayerList().getPlayer(uuid);
			if (player == null) {
				continue; // o tempo do empréstimo (e os juros) só corre com o dono online
			}
			var it = entry.getValue().iterator();
			while (it.hasNext()) {
				BankData.Loan loan = it.next();
				boolean overdue = loan.hoursLeft <= 0;
				loan.debt *= 1 + (overdue ? com.cmsj.data.EconomySettings.bank().overdueRate() : com.cmsj.data.EconomySettings.bank().loanRate()); // juros sobre juros
				loan.hoursLeft--;
				if (loan.hoursLeft == 12 && player != null) {
					Lang.say(player, () -> Component.literal(Lang.tr("[Banco] Faltam 12h para vencer seu empréstimo de ")
							+ Economy.format(loan.debtCents()) + ".").withStyle(ChatFormatting.GOLD));
				}
				if (loan.hoursLeft == 0) {
					// Vencimento: débito automático da conta corrente.
					long paid = pay(server, uuid, loan, false);
					if (loan.debt < 0.5) {
						it.remove();
						if (player != null) {
							Advancements.grant(player, "loan_repaid");
							Lang.say(player, () -> Component.literal(Lang.tr("[Banco] Empréstimo quitado no vencimento com ")
									+ Economy.format(paid) + Lang.tr(" da sua conta corrente.")).withStyle(ChatFormatting.GREEN));
						}
						continue;
					}
					loan.overdueHours = 1;
					ContractEngine.penalize(server, uuid, OVERDUE_PENALTY);
					if (player != null) {
						Advancements.grant(player, "loan_overdue");
						Lang.say(player, () -> Component.literal(Lang.tr("[Banco] Empréstimo VENCIDO: faltam ")
								+ Economy.format(loan.debtCents()) + ". -" + OVERDUE_PENALTY + Lang.tr(" de reputação e juros dobrados."))
								.withStyle(ChatFormatting.RED));
					}
				} else if (loan.hoursLeft < 0) {
					loan.overdueHours++;
					if (loan.overdueHours % MarketEngine.HOURS_PER_DAY == 0) {
						ContractEngine.penalize(server, uuid, OVERDUE_DAILY_PENALTY);
						if (player != null) {
							Lang.say(player, () -> Component.literal(Lang.tr("[Banco] Empréstimo atrasado há ")
									+ loan.overdueHours / MarketEngine.HOURS_PER_DAY + Lang.tr(" dia(s): -") + OVERDUE_DAILY_PENALTY
									+ Lang.tr(" de reputação. Deve ") + Economy.format(loan.debtCents()) + ".").withStyle(ChatFormatting.RED));
						}
					}
				}
			}
		}
		data.markDirty();
	}

	// ------------------------------------------------------------------ bolsa

	public static Result buyShares(ServerPlayer player, int companyId, long requested) {
		if (com.cmsj.firm.FirmFinanceEngine.isFirmStock(companyId)) {
			return com.cmsj.firm.FirmFinanceEngine.buyShares(player, companyId, requested); // empresa de jogador
		}
		MinecraftServer server = player.level().getServer();
		BankData data = data(server);
		BankData.Company company = data.company(companyId);
		if (company == null) {
			return Result.fail(Lang.tr("Empresa não encontrada."));
		}
		double price = company.price();
		long wallet = Economy.getBalance(server, player.getUUID());
		long affordable = (long) Math.floor(wallet / (price * (1 + com.cmsj.data.EconomySettings.bank().stockFee())));
		long shares = Math.min(Math.clamp(requested, 1, MAX_SHARES_PER_TRADE), affordable);
		if (shares <= 0) {
			return Result.fail(Lang.tr("Dinheiro no bolso insuficiente: 1 ação de ") + company.ticker + Lang.tr(" custa ")
					+ Economy.formatPrice(price * (1 + com.cmsj.data.EconomySettings.bank().stockFee())) + Lang.tr(" com a corretagem."));
		}
		long cost = Math.round(price * shares);
		long fee = Math.max(1, Math.round(cost * com.cmsj.data.EconomySettings.bank().stockFee()));
		Economy.add(server, player.getUUID(), -(cost + fee));
		com.cmsj.tax.TaxEngine.flow(server, "bolsa", -(cost + fee));
		BankData.Holding holding = data.holdingsOf(player.getUUID())
				.computeIfAbsent(String.valueOf(companyId), k -> new BankData.Holding(0, 0));
		holding.shares += shares;
		holding.cost += cost;
		data.markDirty();
		Advancements.grant(player, "first_stock");
		return Result.ok(Lang.tr("Comprou ") + shares + Lang.tr(" ações de ") + company.ticker + Lang.tr(" por ") + Economy.format(cost)
				+ " (+" + Economy.format(fee) + Lang.tr(" de corretagem)."));
	}

	public static Result sellShares(ServerPlayer player, int companyId, long requested) {
		if (com.cmsj.firm.FirmFinanceEngine.isFirmStock(companyId)) {
			return com.cmsj.firm.FirmFinanceEngine.sellShares(player, companyId, requested); // empresa de jogador
		}
		MinecraftServer server = player.level().getServer();
		BankData data = data(server);
		BankData.Company company = data.company(companyId);
		Map<String, BankData.Holding> holdings = data.holdingsOf(player.getUUID());
		BankData.Holding holding = holdings.get(String.valueOf(companyId));
		if (company == null || holding == null || holding.shares <= 0) {
			return Result.fail(Lang.tr("Você não tem ações dessa empresa."));
		}
		long shares = Math.min(Math.clamp(requested, 1, MAX_SHARES_PER_TRADE), holding.shares);
		long gross = Math.round(company.price() * shares);
		long fee = Math.max(1, Math.round(gross * com.cmsj.data.EconomySettings.bank().stockFee()));
		long net = Math.max(0, gross - fee);
		if (!Economy.add(server, player.getUUID(), net)) {
			return Result.fail(Lang.tr("Seu bolso não comporta esse valor."));
		}
		com.cmsj.tax.TaxEngine.flow(server, "bolsa", net);
		long costPart = Math.round((double) holding.cost * shares / holding.shares);
		holding.cost -= costPart;
		holding.shares -= shares;
		if (holding.shares <= 0) {
			holdings.remove(String.valueOf(companyId));
		}
		data.markDirty();
		long profit = net - costPart;
		if (costPart > 0 && profit >= costPart * 0.2) {
			Advancements.grant(player, "stock_profit");
		}
		return Result.ok(Lang.tr("Vendeu ") + shares + Lang.tr(" ações de ") + company.ticker + Lang.tr(" por ") + Economy.format(net)
				+ (profit >= 0 ? Lang.tr(" (lucro de ") + Economy.format(profit) + ")." : Lang.tr(" (prejuízo de ") + Economy.format(-profit) + ")."));
	}

	/** Valor de mercado da carteira do jogador (centavos). */
	public static long portfolioValue(BankData data, UUID player) {
		double total = 0;
		for (var e : data.holdingsOf(player).entrySet()) {
			BankData.Company c = data.company(Integer.parseInt(e.getKey()));
			if (c != null) {
				total += c.price() * e.getValue().shares;
			}
		}
		return Math.round(total);
	}

	private static void hourlyStocks(MinecraftServer server, BankData data) {
		MarketData market = MarketEngine.data(server);
		for (MarketCategory category : MarketCategory.values()) {
			String key = category.name();
			double sector = market.sectors.getOrDefault(key, 0.0);
			double sectorDelta = sector - data.lastSector.getOrDefault(key, sector);
			data.lastSector.put(key, sector);

			double eventLog = categoryEventLog(market, category);
			double eventDelta = eventLog - data.lastEvent.getOrDefault(key, eventLog);
			data.lastEvent.put(key, eventLog);

			for (BankData.Company company : data.companies) {
				if (!company.category.equals(key)) {
					continue;
				}
				double news = 0;
				if (RANDOM.nextDouble() < 0.004) {
					news = RANDOM.nextGaussian() * 0.10;
					announce(server, data, company, news);
				}
				// As ações reagem mais forte que as mercadorias ao humor do setor e aos eventos.
				company.dev = company.dev * 0.99
						+ company.beta * 2.0 * sectorDelta
						+ company.beta * 2.0 * eventDelta
						+ company.sigma * RANDOM.nextGaussian()
						+ news;
				company.dev = Math.clamp(company.dev, -2.0, 2.0);
				company.logFund += company.drift;
				company.record();
			}
		}
		data.markDirty();
	}

	/** Média (em log) do efeito dos eventos sobre os itens da categoria. */
	private static double categoryEventLog(MarketData market, MarketCategory category) {
		double sum = 0;
		int n = 0;
		for (MarketCatalog.Entry entry : MarketCatalog.all()) {
			if (entry.category() == category) {
				sum += Math.log(MarketEngine.eventEffect(market, entry));
				n++;
			}
		}
		return n == 0 ? 0 : sum / n;
	}

	/** Notícia grande: avisa quem tem ações da empresa. */
	private static void announce(MinecraftServer server, BankData data, BankData.Company company, double news) {
		if (Math.abs(news) < 0.08) {
			return;
		}
		String text = news > 0
				? company.name + " (" + company.ticker + Lang.tr(") anuncia resultado acima do esperado: ações sobem!")
				: company.name + " (" + company.ticker + Lang.tr(") tem problemas na produção: ações caem!");
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (data.holdingsOf(player.getUUID()).containsKey(String.valueOf(company.id))) {
				Lang.say(player, () -> Component.literal(Lang.tr("[Bolsa] ")).withStyle(news > 0 ? ChatFormatting.GREEN : ChatFormatting.RED)
						.append(Component.literal(text).withStyle(ChatFormatting.WHITE)));
			}
		}
	}

	// ------------------------------------------------------------------ hora a hora

	public static void hourly(MinecraftServer server) {
		BankData data = data(server);
		hourlyLoans(server, data);
		hourlyStocks(server, data);
		BankProducts.hourly(server, data);
		if (MarketEngine.data(server).totalHours % MarketEngine.HOURS_PER_DAY == 0) {
			payDividends(server, data);
		}
	}

	// ------------------------------------------------------------------ dividendos

	/**
	 * Sorteia quanto cada empresa paga de dividendo por dia. Cerca de 30% não pagam nada (apostam no
	 * crescimento); as outras pagam de 0,05% a 0,4% do preço da ação por dia. Fixo por empresa.
	 */
	private static void assignDividends(BankData data) {
		for (BankData.Company c : data.companies) {
			RandomSource r = RandomSource.create(77_000L + c.id);
			if (r.nextDouble() < 0.30) {
				c.dividendYield = 0;
			} else {
				// Quem cresce menos (drift baixo) tende a pagar mais.
				double base = 0.0005 + r.nextDouble() * 0.0035;
				c.dividendYield = Math.clamp(base - c.drift * 2, 0.0005, 0.004);
			}
		}
	}


	/** Prazo dos empréstimos, em horas do mercado ({@code settings.json}: bank.loan_days). */
	public static int loanHours() {
		return com.cmsj.data.EconomySettings.bank().loanDays() * MarketEngine.HOURS_PER_DAY;
	}

	/**
	 * Um "mês" do jogo tem poucos dias (7 por padrão, {@code settings.json}: bank.dividend_month_days):
	 * os rendimentos, pensados para 30 dias, rendem 30/N vezes mais por dia.
	 */
	public static double monthFactor() {
		return 30.0 / com.cmsj.data.EconomySettings.bank().dividendMonthDays();
	}

	/** Fração do preço da ação paga por dia de jogo, já ajustada ao mês curto. */
	public static double effectiveYield(BankData.Company company) {
		return Math.max(0, company.dividendYield) * monthFactor();
	}

	/** Dividendo diário por ação, em centavos. */
	public static double dividendPerShare(BankData.Company company) {
		return effectiveYield(company) * company.price();
	}

	/** Uma vez por dia: cada empresa paga dividendos a quem tem ações, direto na conta corrente. */
	private static void payDividends(MinecraftServer server, BankData data) {
		data.lastDividend.clear();
		for (var entry : data.holdings.entrySet()) {
			UUID uuid = entry.getKey();
			double total = 0;
			for (var h : entry.getValue().entrySet()) {
				BankData.Company c = data.company(Integer.parseInt(h.getKey()));
				if (c != null) {
					total += dividendPerShare(c) * h.getValue().shares;
				}
			}
			long cents = (long) Math.floor(total);
			if (cents <= 0) {
				continue;
			}
			long tax = com.cmsj.tax.TaxEngine.incomeTax(server, uuid, cents);
			credit(server, uuid, cents - tax);
			com.cmsj.tax.TaxEngine.flow(server, "dividendos", cents - tax);
			data.dividends.merge(uuid, cents, Long::sum);
			data.lastDividend.put(uuid, cents);
			ServerPlayer player = server.getPlayerList().getPlayer(uuid);
			if (player != null) {
				Lang.run(player, () -> player.sendSystemMessage(Component.literal(Lang.t("[Bolsa] Dividendos do dia: ",
						Lang.tr("[Stocks] Today's dividends: "))).withStyle(ChatFormatting.GREEN)
						.append(Component.literal("+" + Economy.format(cents - tax) + Lang.t(" na conta corrente", " to your checking account")
								+ (tax > 0 ? Lang.t(" (IR " + Economy.format(tax) + ").", " (income tax " + Economy.format(tax) + ").") : "."))
								.withStyle(ChatFormatting.GOLD))));
				Advancements.grant(player, "first_dividend");
			}
		}
		data.markDirty();
	}

	public static long dividendsTotal(BankData data, UUID player) {
		return data.dividends.getOrDefault(player, 0L);
	}

	/** Quanto a carteira do jogador renderia hoje em dividendos, aos preços atuais. */
	public static long expectedDividend(BankData data, UUID player) {
		double total = 0;
		for (var e : data.holdingsOf(player).entrySet()) {
			BankData.Company c = data.company(Integer.parseInt(e.getKey()));
			if (c != null) {
				total += dividendPerShare(c) * e.getValue().shares;
			}
		}
		return (long) Math.floor(total);
	}

	// ------------------------------------------------------------------ empresas

	private static final Map<MarketCategory, String[]> PREFIXES = Map.of(
			MarketCategory.BLOCKS, new String[]{"Construtora", "Pedreira", "Cerâmica", "Madeireira", "Vidraçaria", "Olaria"},
			MarketCategory.ORES, new String[]{"Mineradora", "Siderúrgica", "Fundição", "Metalúrgica", "Joalheria", "Carvoaria"},
			MarketCategory.TOOLS, new String[]{"Ferramentaria", "Forja", "Oficina", "Cutelaria", "Ferragens", "Utilidades"},
			MarketCategory.COMBAT, new String[]{"Arsenal", "Armaria", "Escudaria", "Arqueria", "Defesa", "Guarda"},
			MarketCategory.REDSTONE, new String[]{"Engenharia", "Mecânica", "Automação", "Circuitos", "Pistões", "Energia"},
			MarketCategory.FARMING, new String[]{"Agropecuária", "Fazendas", "Cooperativa", "Sementes", "Celeiros", "Pomares"},
			MarketCategory.FOOD, new String[]{"Padaria", "Alimentos", "Açougue", "Confeitaria", "Pescados", "Laticínios"},
			MarketCategory.MOB_DROPS, new String[]{"Curtume", "Alquimia", "Caçadores", "Fiação", "Essências", "Poções"},
			MarketCategory.MISC, new String[]{"Biblioteca", "Transportes", "Comércio", "Encantos", "Correios", "Navegação"}
	);

	private static final String[] PLACES = {
			"Vale Verde", "Pico Alto", "Rocha Firme", "Rio Claro", "Monte Azul", "Serra Negra", "Bom Sucesso",
			"Três Pinheiros", "Lago Fundo", "Pedra Branca", "Campo Belo", "Ponta Grossa", "Ilha Bela", "Boa Vista",
			"Ouro Fino", "Nova Aurora", "Ventania", "Brasa Viva", "Lua Cheia", "Sol Nascente", "Porto Seguro",
			"Fim do Mundo", "do Nether", "do End", "Abismo", "Mata Escura", "Duas Torres", "Pântano", "Deserto",
			"Neve Eterna", "Cristal", "Vila Nova", "Barra Funda", "Cachoeira", "Coral"
	};

	/** Cria as 100 empresas, com 48 horas de histórico. Os nomes saem iguais em todo mundo novo. */
	private static void generateCompanies(BankData data) {
		RandomSource names = RandomSource.create(26_03L);
		MarketCategory[] categories = MarketCategory.values();
		Set<String> usedNames = new HashSet<>();
		Set<String> usedTickers = new HashSet<>();
		for (int i = 0; i < 100; i++) {
			MarketCategory category = categories[i % categories.length];
			String[] prefixes = PREFIXES.get(category);
			String name;
			do {
				name = prefixes[names.nextInt(prefixes.length)] + " " + PLACES[names.nextInt(PLACES.length)];
			} while (!usedNames.add(name));
			String ticker = ticker(name, usedTickers);

			double price = Math.exp(Math.log(500) + names.nextDouble() * (Math.log(20000) - Math.log(500)));
			double drift = 0.00015 + names.nextGaussian() * 0.0002;
			double beta = 0.5 + names.nextDouble() * 1.3;
			double sigma = (0.006 + names.nextDouble() * 0.012) * category.volatility;
			BankData.Company company = new BankData.Company(i + 1, name, ticker, category.name(), Math.log(price), 0,
					drift, beta, sigma, List.of(), -1);
			for (int h = 0; h < BankData.HISTORY_SIZE; h++) {
				company.dev = company.dev * 0.99 + sigma * RANDOM.nextGaussian();
				company.logFund += drift;
				company.record();
			}
			data.companies.add(company);
		}
	}

	private static String ticker(String name, Set<String> used) {
		String plain = Normalizer.normalize(name, Normalizer.Form.NFD).replaceAll("[^A-Za-z ]", "").toUpperCase();
		String[] words = plain.split(" +");
		String first = words[0];
		String last = words[words.length - 1];
		String base = (first.substring(0, Math.min(2, first.length())) + last.substring(0, Math.min(2, last.length())));
		for (int n = 3; n < 100; n++) {
			String t = base + n;
			if (used.add(t)) {
				return t;
			}
		}
		return base + used.size();
	}

}
