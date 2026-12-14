package com.cmsj.firm;

import com.cmsj.Lang;
import com.cmsj.bank.BankEngine;
import com.cmsj.data.EconomySettings;
import com.cmsj.economy.Economy;
import com.cmsj.market.MarketEngine;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Empresas, fase 2: salários pagos pelo caixa, empréstimo empresarial e capital aberto (ações na
 * bolsa com preço pelo caixa e pelo faturamento real, e dividendos do faturamento).
 * <p>
 * Na bolsa, as ações de empresa de jogador usam ids a partir de {@link #STOCK_BASE} para baixo, para
 * não colidir com as empresas NPC nem com o -1 ("nenhuma") da tela.
 */
public final class FirmFinanceEngine {
	private FirmFinanceEngine() {
	}

	private static final int PRICE_HISTORY = 48;
	private static final long MAX_SHARES_PER_TRADE = 100_000;

	private static FirmEngine.Result ok(String message) {
		return new FirmEngine.Result(true, message);
	}

	private static FirmEngine.Result fail(String message) {
		return new FirmEngine.Result(false, message);
	}

	private static EconomySettings.FirmFinance settings() {
		return EconomySettings.firms().finance();
	}

	public static final int STOCK_BASE = -1000;

	public static int stockId(FirmData.Firm firm) {
		return STOCK_BASE - firm.id;
	}

	public static boolean isFirmStock(int stockId) {
		return stockId <= STOCK_BASE;
	}

	public static FirmData.Firm firmOfStock(MinecraftServer server, int stockId) {
		FirmData.Firm firm = FirmEngine.get(server, STOCK_BASE - stockId);
		return firm != null && firm.finance.listed ? firm : null;
	}

	// ------------------------------------------------------------------ preço e limites

	/** Preço por ação: (caixa - dívida + N dias de faturamento) ÷ total de ações. */
	public static double sharePrice(FirmData.Firm firm) {
		var s = settings();
		double value = firm.cash - firm.finance.loanDebt + (double) s.valuationDays() * firm.revenueToday();
		return Math.max(10, value / s.totalShares() * (1 + 0.25 * momentum(firm)));
	}

	/**
	 * Expectativa do mercado, de -1 a +1: vendas das últimas 24 h contra o último dia fechado, e
	 * empréstimo atrasado. Mexe até 25% no preço da ação, para cima ou para baixo.
	 */
	private static double momentum(FirmData.Firm firm) {
		FirmData.Finance f = firm.finance;
		if (f.lastDayRevenue <= 0) {
			return 0;
		}
		double growth = Math.clamp((firm.revenueToday() - f.lastDayRevenue) / (double) f.lastDayRevenue, -1, 1);
		return Math.clamp(growth - (f.loanOverdue > 0 ? 0.5 : 0), -1, 1);
	}

	/** Dividendo por ação do último dia fechado (centavos). */
	public static double dividendPerShare(FirmData.Firm firm) {
		if (!firm.finance.listed || firm.finance.payout <= 0) {
			return 0;
		}
		return firm.finance.lastDayRevenue * firm.finance.payout / 100.0 / settings().totalShares();
	}

	public static long loanLimit(FirmData.Firm firm) {
		return Math.max(0, Math.round((settings().loanLimitDays() + FirmLevels.extraLoanDays(firm)) * firm.revenueToday()));
	}

	public static long ipoCost() {
		return com.cmsj.tax.TaxState.index(settings().ipoFee());
	}

	// ------------------------------------------------------------------ salários

	/** Salário de hoje; depois conta um dia do prazo do contrato. */
	private static long daySalary(FirmData.Finance f, FirmData.Member m) {
		long salary = f.salaryOf(m);
		FirmData.Contract c = m.contract;
		if (c.daysLeft() > 0) {
			m.contract = c.daysLeft() == 1 ? FirmData.Contract.STANDARD
					: new FirmData.Contract(c.role(), c.salary(), c.daysLeft() - 1, c.commission(), c.penalty());
		}
		return salary;
	}

	/** Avisa a comissão do dia e o fim do contrato. */
	private static void endOfDay(MinecraftServer server, FirmData.Firm firm, UUID uuid, FirmData.Member m) {
		if (m.commissionToday > 0) {
			long today = m.commissionToday;
			m.commissionToday = 0;
			notify(server, uuid, () -> Lang.t("[Empresa] Suas comissões do dia: " + Economy.format(today) + ".",
					"[Company] Your commissions today: " + Economy.format(today) + "."), ChatFormatting.GREEN);
		}
		if (m.contract.daysLeft() == 1) {
			notify(server, uuid, () -> Lang.t("[Empresa] Seu contrato com " + firm.name + " terminou. Você continua na empresa, com o salário do cargo.",
					"[Company] Your contract with " + firm.name + " ended. You stay in the company with the role's salary."), ChatFormatting.GOLD);
			firm.members.forEach((id, other) -> {
				if (FirmData.isOwner(other.role)) {
					notify(server, id, () -> Lang.t("[Empresa] O contrato de " + m.name + " terminou. Envie outra proposta para renovar.",
							"[Company] " + m.name + "'s contract ended. Send a new offer to renew it."), ChatFormatting.GOLD);
				}
			});
		}
	}

	/** Paga um membro com o caixa (até onde der), com imposto de renda. Devolve o bruto pago. */
	private static long payFromCash(MinecraftServer server, FirmData.Firm firm, UUID uuid, long cents) {
		long paid = Math.clamp(cents, 0, Math.max(0, firm.cash));
		if (paid > 0) {
			firm.cash -= paid;
			BankEngine.credit(server, uuid, paid - com.cmsj.tax.TaxEngine.incomeTax(server, uuid, paid));
		}
		return paid;
	}

	/** Comissão sobre {@code net}, o que as unidades repostas pelo membro renderam ao caixa. */
	public static void commission(MinecraftServer server, FirmData.Firm firm, UUID uuid, long net) {
		FirmData.Member m = firm.members.get(uuid);
		if (m == null || FirmData.isOwner(m.role) || m.contract.commission() <= 0) {
			return;
		}
		long paid = payFromCash(server, firm, uuid, net * m.contract.commission() / 100);
		m.commissionToday += paid;
		m.commissionTotal += paid;
		FirmEngine.data(server).markDirty();
	}

	/**
	 * Acerto de saída: o caixa paga o salário atrasado e quem encerrou o contrato antes do prazo paga a multa
	 * ({@code fired}: foi a empresa). Cada lado paga até onde tem. Devolve {atrasado pago, multa paga}.
	 */
	static long[] settleExit(MinecraftServer server, FirmData.Firm firm, UUID uuid, FirmData.Member m, boolean fired) {
		Long owed = firm.finance.owedSalary.remove(uuid);
		long back = owed == null ? 0 : payFromCash(server, firm, uuid, owed);
		long penalty = 0;
		if (m.contract.hasPenalty()) {
			if (fired) {
				penalty = payFromCash(server, firm, uuid, m.contract.penalty());
			} else {
				penalty = com.cmsj.land.LandEngine.charge(server, uuid, m.contract.penalty(), true, "empresas");
				com.cmsj.tax.TaxEngine.flow(server, "empresas", penalty); // não sai do jogo: vai para o caixa
				firm.cash += penalty;
			}
		}
		m.contract = FirmData.Contract.STANDARD;
		return new long[] {back, penalty};
	}

	public static FirmEngine.Result setSalary(ServerPlayer player, int role, long cents) {
		MinecraftServer server = player.level().getServer();
		FirmData.Firm firm = FirmEngine.of(server, player.getUUID());
		if (firm == null || !FirmData.isOwner(firm.roleOf(player.getUUID()))) {
			return fail(Lang.t("Só CEO e COO definem salários.", "Only the CEO and COO set salaries."));
		}
		long value = Math.clamp(cents, 0, settings().maxSalary());
		if (role == FirmData.MANAGER) {
			firm.finance.salaryManager = value;
		} else if (role == FirmData.EMPLOYEE) {
			firm.finance.salaryEmployee = value;
		} else {
			return fail(Lang.t("Cargo inválido.", "Invalid role."));
		}
		FirmEngine.data(server).markDirty();
		return ok(Lang.t("Salário de " + FirmEngine.roleName(role).toLowerCase() + ": " + Economy.format(value) + " por dia.",
				FirmEngine.roleName(role) + " salary: " + Economy.format(value) + " per day."));
	}

	// ------------------------------------------------------------------ empréstimo

	public static FirmEngine.Result takeLoan(ServerPlayer player, long cents) {
		MinecraftServer server = player.level().getServer();
		FirmData.Firm firm = FirmEngine.of(server, player.getUUID());
		if (firm == null || !FirmData.isOwner(firm.roleOf(player.getUUID()))) {
			return fail(Lang.t("Só CEO e COO pegam empréstimo.", "Only the CEO and COO take loans."));
		}
		if (firm.finance.loanOverdue > 0) {
			return fail(Lang.t("Empréstimo atrasado: quite antes de pegar mais.", "Overdue loan: pay it off before borrowing more."));
		}
		long available = loanLimit(firm) - firm.finance.loanDebt;
		if (cents <= 0) {
			return fail(Lang.t("Digite um valor.", "Type an amount."));
		}
		if (cents > available) {
			return fail(Lang.t("O banco empresta até " + Economy.format(Math.max(0, available)) + " (" + settings().loanLimitDays()
					+ "× o faturamento do dia).", "The bank lends up to " + Economy.format(Math.max(0, available)) + " ("
					+ settings().loanLimitDays() + "× the day's sales)."));
		}
		firm.finance.loanDebt += cents;
		if (firm.finance.loanDaysLeft <= 0) {
			firm.finance.loanDaysLeft = settings().loanDays();
		}
		firm.cash += cents;
		FirmEngine.data(server).markDirty();
		return ok(Lang.t("Empréstimo de " + Economy.format(cents) + " no caixa. Juros de " + pct(settings().loanDailyRate())
				+ " ao dia; parcelas sobem do caixa por " + firm.finance.loanDaysLeft + " dias.",
				"Loan of " + Economy.format(cents) + " in the cash. " + pct(settings().loanDailyRate())
						+ " interest a day; installments come from the cash for " + firm.finance.loanDaysLeft + " days."));
	}

	public static FirmEngine.Result repayLoan(ServerPlayer player, long cents) {
		MinecraftServer server = player.level().getServer();
		FirmData.Firm firm = FirmEngine.of(server, player.getUUID());
		if (firm == null || !FirmData.isBoss(firm.roleOf(player.getUUID()))) {
			return fail(Lang.t("Só CEO, COO ou gerente pagam contas da empresa.", "Only the CEO, COO or a manager pays company bills."));
		}
		if (firm.finance.loanDebt <= 0) {
			return fail(Lang.t("A empresa não deve nada ao banco.", "The company owes the bank nothing."));
		}
		long pay = Math.min(cents <= 0 ? firm.finance.loanDebt : cents, Math.min(firm.finance.loanDebt, firm.cash));
		if (pay <= 0) {
			return fail(Lang.t("O caixa está vazio.", "The cash is empty."));
		}
		firm.cash -= pay;
		firm.finance.loanDebt -= pay;
		if (firm.finance.loanDebt <= 0) {
			firm.finance.loanDebt = 0;
			firm.finance.loanDaysLeft = 0;
			firm.finance.loanOverdue = 0;
		}
		FirmEngine.data(server).markDirty();
		return ok(firm.finance.loanDebt == 0 ? Lang.t("Empréstimo quitado!", "Loan paid off!")
				: Lang.t("Pago " + Economy.format(pay) + ". Ainda deve " + Economy.format(firm.finance.loanDebt) + ".",
						"Paid " + Economy.format(pay) + ". Still owes " + Economy.format(firm.finance.loanDebt) + "."));
	}

	// ------------------------------------------------------------------ capital aberto

	public static FirmEngine.Result ipo(ServerPlayer player, int floatPercent) {
		MinecraftServer server = player.level().getServer();
		FirmData.Firm firm = FirmEngine.of(server, player.getUUID());
		var s = settings();
		if (firm == null || !FirmData.isOwner(firm.roleOf(player.getUUID()))) {
			return fail(Lang.t("Só CEO e COO abrem o capital.", "Only the CEO and COO can go public."));
		}
		if (firm.finance.listed) {
			return fail(Lang.t("A empresa já está na bolsa.", "The company is already listed."));
		}
		if (firm.revenueTotal < s.ipoMinRevenue()) {
			return fail(Lang.t("Para abrir capital, a empresa precisa ter faturado " + Economy.format(s.ipoMinRevenue()) + ".",
					"To go public the company must have " + Economy.format(s.ipoMinRevenue()) + " in total sales."));
		}
		if (floatPercent < 1 || floatPercent > s.maxFloat()) {
			return fail(Lang.t("Ofereça de 1% a " + s.maxFloat() + "% das ações.", "Offer 1% to " + s.maxFloat() + "% of the shares."));
		}
		long fee = ipoCost();
		if (firm.cash < fee) {
			return fail(Lang.t("Abrir capital custa " + Economy.format(fee) + " do caixa.", "Going public costs " + Economy.format(fee)
					+ " from the cash."));
		}
		firm.cash -= fee;
		com.cmsj.tax.TaxEngine.flow(server, "empresas", -fee);
		firm.finance.listed = true;
		firm.finance.floatShares = (long) s.totalShares() * floatPercent / 100;
		firm.finance.priceHistory.clear();
		firm.finance.priceHistory.add((float) sharePrice(firm));
		FirmEngine.data(server).markDirty();
		String ticker = firm.ticker;
		MarketEngine.broadcast(server, () -> Component.literal(Lang.t("[Bolsa] ", "[Stocks] ")).withStyle(ChatFormatting.GOLD)
				.append(Component.literal(Lang.t(firm.name + " (" + ticker + ") abriu capital! Ações em Finanças › Ações.",
						firm.name + " (" + ticker + ") went public! Shares in Finance › Stocks.")).withStyle(ChatFormatting.YELLOW)));
		return ok(Lang.t("Capital aberto: " + firm.finance.floatShares + " ações à venda na bolsa.",
				"Gone public: " + firm.finance.floatShares + " shares for sale on the exchange."));
	}

	public static FirmEngine.Result setPayout(ServerPlayer player, int percent) {
		MinecraftServer server = player.level().getServer();
		FirmData.Firm firm = FirmEngine.of(server, player.getUUID());
		if (firm == null || !FirmData.isOwner(firm.roleOf(player.getUUID())) || !firm.finance.listed) {
			return fail(Lang.t("Só CEO e COO de empresa na bolsa definem dividendos.", "Only the CEO and COO of a listed company set dividends."));
		}
		firm.finance.payout = Math.clamp(percent, 0, settings().maxPayout());
		FirmEngine.data(server).markDirty();
		return ok(Lang.t("Dividendos: " + firm.finance.payout + "% do faturamento do dia.",
				"Dividends: " + firm.finance.payout + "% of the day's sales."));
	}

	/** Compra ações do lote oferecido: o dinheiro (do bolso) vai para o caixa da empresa. */
	public static BankEngine.Result buyShares(ServerPlayer player, int stockId, long requested) {
		MinecraftServer server = player.level().getServer();
		FirmData.Firm firm = firmOfStock(server, stockId);
		if (firm == null) {
			return BankEngine.Result.fail(Lang.tr("Empresa não encontrada."));
		}
		if (FirmData.isOwner(firm.roleOf(player.getUUID()))) {
			return BankEngine.Result.fail(Lang.t("CEO e COO não podem comprar ações da própria empresa.",
					"The CEO and COO can't buy shares of their own company."));
		}
		double price = sharePrice(firm);
		double fee = EconomySettings.bank().stockFee();
		long available = firm.finance.floatShares - firm.finance.soldShares();
		if (available <= 0) {
			return BankEngine.Result.fail(Lang.t("Todas as ações oferecidas já foram vendidas. Espere alguém vender.",
					"All offered shares are sold. Wait for someone to sell."));
		}
		long wallet = Economy.getBalance(server, player.getUUID());
		long affordable = (long) Math.floor(wallet / (price * (1 + fee)));
		long shares = Math.min(Math.min(Math.clamp(requested, 1, MAX_SHARES_PER_TRADE), affordable), available);
		if (shares <= 0) {
			return BankEngine.Result.fail(Lang.tr("Dinheiro no bolso insuficiente: 1 ação de ") + firm.ticker + Lang.tr(" custa ")
					+ Economy.formatPrice(price * (1 + fee)) + Lang.tr(" com a corretagem."));
		}
		long cost = Math.round(price * shares);
		long feeCents = Math.max(1, Math.round(cost * fee));
		Economy.add(server, player.getUUID(), -(cost + feeCents));
		firm.cash += cost;
		FirmData.Holding holding = firm.finance.shareholders.computeIfAbsent(player.getUUID(), k -> new FirmData.Holding(0, 0));
		holding.shares += shares;
		holding.cost += cost;
		FirmEngine.data(server).markDirty();
		com.cmsj.Advancements.grant(player, "first_stock");
		return BankEngine.Result.ok(Lang.tr("Comprou ") + shares + Lang.tr(" ações de ") + firm.ticker + Lang.tr(" por ")
				+ Economy.format(cost) + " (+" + Economy.format(feeCents) + Lang.tr(" de corretagem)."));
	}

	/** Vende de volta para a empresa, que paga com o caixa (se tiver). */
	public static BankEngine.Result sellShares(ServerPlayer player, int stockId, long requested) {
		MinecraftServer server = player.level().getServer();
		FirmData.Firm firm = firmOfStock(server, stockId);
		FirmData.Holding holding = firm == null ? null : firm.finance.shareholders.get(player.getUUID());
		if (holding == null || holding.shares <= 0) {
			return BankEngine.Result.fail(Lang.tr("Você não tem ações dessa empresa."));
		}
		long shares = Math.min(Math.clamp(requested, 1, MAX_SHARES_PER_TRADE), holding.shares);
		long gross = Math.round(sharePrice(firm) * shares);
		if (gross > firm.cash) {
			return BankEngine.Result.fail(Lang.t("O caixa de " + firm.name + " não tem " + Economy.format(gross)
					+ " para recomprar agora. Tente vender menos.", firm.name + "'s cash doesn't have " + Economy.format(gross)
					+ " to buy back now. Try selling fewer."));
		}
		long fee = Math.max(1, Math.round(gross * EconomySettings.bank().stockFee()));
		long net = Math.max(0, gross - fee);
		if (!Economy.add(server, player.getUUID(), net)) {
			return BankEngine.Result.fail(Lang.tr("Seu bolso não comporta esse valor."));
		}
		firm.cash -= gross;
		long costPart = Math.round((double) holding.cost * shares / holding.shares);
		holding.cost -= costPart;
		holding.shares -= shares;
		if (holding.shares <= 0) {
			firm.finance.shareholders.remove(player.getUUID());
		}
		FirmEngine.data(server).markDirty();
		long profit = net - costPart;
		return BankEngine.Result.ok(Lang.tr("Vendeu ") + shares + Lang.tr(" ações de ") + firm.ticker + Lang.tr(" por ")
				+ Economy.format(net) + (profit >= 0 ? Lang.tr(" (lucro de ") + Economy.format(profit) + ")."
				: Lang.tr(" (prejuízo de ") + Economy.format(-profit) + ")."));
	}

	/**
	 * Ao fechar a empresa: quita o empréstimo e recompra as ações do público com o caixa. Retorna
	 * falso (sem mexer em nada) se o caixa não cobre o empréstimo.
	 */
	public static boolean settleOnClose(MinecraftServer server, FirmData.Firm firm) {
		FirmData.Finance f = firm.finance;
		if (f.loanDebt > firm.cash) {
			return false;
		}
		firm.cash -= f.loanDebt;
		f.loanDebt = 0;
		if (f.listed) {
			double price = sharePrice(firm);
			long sold = f.soldShares();
			long owed = Math.round(price * sold);
			double ratio = owed <= 0 ? 0 : Math.min(1, firm.cash / (double) owed);
			for (Map.Entry<UUID, FirmData.Holding> e : f.shareholders.entrySet()) {
				long pay = (long) Math.floor(price * e.getValue().shares * ratio);
				firm.cash -= pay;
				BankEngine.credit(server, e.getKey(), pay);
				String name = firm.name;
				notify(server, e.getKey(), () -> Lang.t("[Bolsa] " + name + " fechou: suas ações foram recompradas por "
						+ Economy.format(pay) + " (na conta).", "[Stocks] " + name + " closed: your shares were bought back for "
						+ Economy.format(pay) + " (to your account)."), ChatFormatting.GOLD);
			}
			firm.cash -= Math.min(firm.cash, (long) Math.floor(price * f.npcShares * ratio));
			f.npcShares = 0;
			f.shareholders.clear();
			f.listed = false;
		}
		return true;
	}

	// ------------------------------------------------------------------ carteira (aba Ações)

	public static long portfolioValue(MinecraftServer server, UUID player) {
		double total = 0;
		for (FirmData.Firm firm : FirmEngine.data(server).firms.values()) {
			FirmData.Holding h = firm.finance.shareholders.get(player);
			if (h != null) {
				total += sharePrice(firm) * h.shares;
			}
		}
		return Math.round(total);
	}

	public static long portfolioCost(MinecraftServer server, UUID player) {
		long total = 0;
		for (FirmData.Firm firm : FirmEngine.data(server).firms.values()) {
			FirmData.Holding h = firm.finance.shareholders.get(player);
			if (h != null) {
				total += h.cost;
			}
		}
		return total;
	}

	public static long expectedDividend(MinecraftServer server, UUID player) {
		double total = 0;
		for (FirmData.Firm firm : FirmEngine.data(server).firms.values()) {
			FirmData.Holding h = firm.finance.shareholders.get(player);
			if (h != null) {
				total += dividendPerShare(firm) * h.shares;
			}
		}
		return (long) Math.floor(total);
	}

	// ------------------------------------------------------------------ hora a hora e dia a dia

	public static void hourly(MinecraftServer server) {
		FirmData data = FirmEngine.data(server);
		boolean newDay = MarketEngine.data(server).totalHours % MarketEngine.HOURS_PER_DAY == 0;
		for (FirmData.Firm firm : data.firms.values()) {
			if (firm.finance.listed) {
				npcTrade(server, firm);
				firm.finance.priceHistory.add((float) sharePrice(firm));
				while (firm.finance.priceHistory.size() > PRICE_HISTORY) {
					firm.finance.priceHistory.removeFirst();
				}
			}
			if (newDay) {
				daily(server, firm);
			}
		}
		data.markDirty();
	}

	private static void daily(MinecraftServer server, FirmData.Firm firm) {
		FirmData.Finance f = firm.finance;
		f.lastDayRevenue = firm.revenueToday();
		var s = settings();

		// 1) Banco: juros e parcela do empréstimo.
		if (f.loanDebt > 0) {
			f.loanDebt = Math.round(f.loanDebt * (1 + s.loanDailyRate()));
			long installment = (long) Math.ceil(f.loanDebt / (double) Math.max(1, f.loanDaysLeft));
			long paid = Math.min(firm.cash, installment);
			firm.cash -= paid;
			f.loanDebt -= paid;
			f.loanDaysLeft = Math.max(0, f.loanDaysLeft - 1);
			if (f.loanDebt <= 0) {
				f.loanDebt = 0;
				f.loanDaysLeft = 0;
				f.loanOverdue = 0;
			} else if (paid < installment) {
				f.loanOverdue++;
				long debt = f.loanDebt;
				notifyMembers(server, firm, () -> Lang.t("[Empresa] Caixa sem dinheiro para a parcela do empréstimo. Dívida: "
						+ Economy.format(debt) + ". Saques e dividendos bloqueados.", "[Company] Not enough cash for the loan installment. Debt: "
						+ Economy.format(debt) + ". Withdrawals and dividends are blocked."), ChatFormatting.RED);
			} else {
				f.loanOverdue = 0;
			}
		}

		// 2) Salários (primeiro o que ficou devendo).
		for (Map.Entry<UUID, FirmData.Member> e : firm.members.entrySet()) {
			UUID uuid = e.getKey();
			endOfDay(server, firm, uuid, e.getValue());
			long due = daySalary(f, e.getValue()) + f.owedSalary.getOrDefault(uuid, 0L);
			if (due <= 0) {
				continue;
			}
			long paid = Math.min(firm.cash, due);
			firm.cash -= paid;
			// Salário é renda: paga imposto de renda como lojas, contratos e dividendos.
			long salaryTax = paid > 0 ? com.cmsj.tax.TaxEngine.incomeTax(server, uuid, paid) : 0;
			if (paid > 0) {
				BankEngine.credit(server, uuid, paid - salaryTax);
			}
			long owed = due - paid;
			if (owed > 0) {
				f.owedSalary.put(uuid, owed);
			} else {
				f.owedSalary.remove(uuid);
			}
			String name = firm.name;
			notify(server, uuid, () -> owed > 0
					? Lang.t("[Empresa] Salário de " + name + ": " + Economy.format(paid) + " (faltou " + Economy.format(owed)
							+ ", fica para amanhã).", "[Company] Salary from " + name + ": " + Economy.format(paid) + " ("
							+ Economy.format(owed) + " short, paid tomorrow).")
					: Lang.t("[Empresa] Salário de " + name + ": +" + Economy.format(paid - salaryTax) + " na conta"
							+ (salaryTax > 0 ? " (IR " + Economy.format(salaryTax) + ")." : "."), "[Company] Salary from " + name + ": +"
							+ Economy.format(paid - salaryTax) + " to your account" + (salaryTax > 0 ? " (income tax "
							+ Economy.format(salaryTax) + ")." : ".")),
					owed > 0 ? ChatFormatting.RED : ChatFormatting.GREEN);
		}
		f.owedSalary.keySet().removeIf(uuid -> !firm.members.containsKey(uuid));

		// 3) Dividendos aos acionistas (não com empréstimo atrasado). A parte dos NPCs sai do jogo.
		double perShare = dividendPerShare(firm);
		if (perShare > 0 && f.loanOverdue == 0) {
			long npc = Math.min(firm.cash, (long) Math.floor(perShare * f.npcShares));
			firm.cash -= npc;
			com.cmsj.tax.TaxEngine.flow(server, "investidores NPC", -npc);
			f.dividendsPaid += npc;
			for (Map.Entry<UUID, FirmData.Holding> e : f.shareholders.entrySet()) {
				long gross = Math.min(firm.cash, (long) Math.floor(perShare * e.getValue().shares));
				if (gross <= 0) {
					continue;
				}
				firm.cash -= gross;
				f.dividendsPaid += gross;
				long tax = com.cmsj.tax.TaxEngine.incomeTax(server, e.getKey(), gross);
				BankEngine.credit(server, e.getKey(), gross - tax);
				String ticker = firm.ticker;
				notify(server, e.getKey(), () -> Lang.t("[Bolsa] Dividendos de " + ticker + ": +" + Economy.format(gross - tax)
						+ " na conta" + (tax > 0 ? " (IR " + Economy.format(tax) + ")." : "."), "[Stocks] Dividends from " + ticker
						+ ": +" + Economy.format(gross - tax) + " to your account" + (tax > 0 ? " (income tax " + Economy.format(tax)
						+ ")." : ".")), ChatFormatting.GREEN);
			}
		}
	}

	// ------------------------------------------------------------------ investidores NPC

	private static final java.util.Random RANDOM = new java.util.Random();

	/**
	 * Humor dos investidores NPC, de -1 (vendem) a +1 (compram): vendas das últimas 24 h contra o
	 * último dia fechado, dividendos (rendimento diário) e empréstimo atrasado.
	 */
	public static double sentiment(FirmData.Firm firm) {
		FirmData.Finance f = firm.finance;
		double growth = momentum(firm); // 0 no primeiro dia: sem euforia logo após o IPO
		double price = sharePrice(firm);
		double yield = price <= 0 ? 0 : dividendPerShare(firm) / price;
		double score = 0.6 * growth + Math.min(0.5, yield * 25) + (firm.revenueToday() > 0 ? 0.05 : -0.3);
		if (f.loanOverdue > 0) {
			score -= 0.3;
		}
		return Math.clamp(score, -1, 1);
	}

	/** A cada hora, investidores NPC compram (dinheiro entra no caixa) ou vendem (sai do caixa). */
	private static void npcTrade(MinecraftServer server, FirmData.Firm firm) {
		FirmData.Finance f = firm.finance;
		f.lastNpcTrade = 0;
		if (!settings().npcInvestors() || !f.listed) {
			return;
		}
		double mood = sentiment(firm) + RANDOM.nextGaussian() * 0.15;
		long lot = Math.round(Math.abs(mood) * f.floatShares * settings().npcTradeShare());
		if (lot <= 0) {
			return;
		}
		double price = sharePrice(firm);
		if (mood > 0) {
			long shares = Math.min(lot, f.floatShares - f.soldShares());
			// Teto: numa hora, NPCs não põem mais que 1/24 das vendas do dia (o dinheiro deles é novo).
			long budget = firm.revenueToday() / MarketEngine.HOURS_PER_DAY;
			shares = Math.min(shares, (long) Math.floor(budget / price));
			if (shares > 0) {
				long paid = Math.round(price * shares);
				f.npcShares += shares;
				firm.cash += paid;
				f.lastNpcTrade = shares;
				com.cmsj.tax.TaxEngine.flow(server, "investidores NPC", paid);
			}
		} else {
			long shares = Math.min(lot, f.npcShares);
			shares = Math.min(shares, (long) Math.floor(firm.cash / price));
			if (shares > 0) {
				long paid = Math.round(price * shares);
				f.npcShares -= shares;
				firm.cash -= paid;
				f.lastNpcTrade = -shares;
				com.cmsj.tax.TaxEngine.flow(server, "investidores NPC", -paid);
			}
		}
	}

	// ------------------------------------------------------------------ util

	public static String pct(double fraction) {
		return String.format(java.util.Locale.ROOT, "%.1f%%", fraction * 100).replace(".0%", "%");
	}

	private static void notify(MinecraftServer server, UUID uuid, Supplier<String> message, ChatFormatting color) {
		ServerPlayer player = server.getPlayerList().getPlayer(uuid);
		if (player != null) {
			Lang.say(player, () -> Component.literal(message.get()).withStyle(color));
		}
	}

	private static void notifyMembers(MinecraftServer server, FirmData.Firm firm, Supplier<String> message, ChatFormatting color) {
		for (UUID uuid : firm.members.keySet()) {
			notify(server, uuid, message, color);
		}
	}
}
