package com.cmsj.tax;

import com.cmsj.Lang;
import com.cmsj.bank.BankData;
import com.cmsj.bank.BankEngine;
import com.cmsj.data.EconomySettings;
import com.cmsj.economy.Economy;
import com.cmsj.firm.FirmData;
import com.cmsj.firm.FirmEngine;
import com.cmsj.market.MarketEngine;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Impostos e Banco Central. Dinheiro novo nasce quando um NPC paga um jogador (vendas ao mercado,
 * clientes das lojas, contratos, dividendos, juros). Para segurar a inflação:
 * <ul>
 * <li>imposto sobre vendas ao mercado;</li>
 * <li>imposto de renda progressivo sobre a renda do dia (lojas, contratos, dividendos), com isenção;</li>
 * <li>imposto sobre o faturamento das empresas;</li>
 * <li>imposto sobre fortuna (saldo da conta acima de um limite), uma vez por dia;</li>
 * <li>juros da renda fixa menores quando a inflação está alta;</li>
 * <li>correção monetária dos preços fixos.</li>
 * </ul>
 * Todo dia o dinheiro por jogador ativo é medido; acima da meta a pressão sobe um degrau (e todas as
 * alíquotas junto), abaixo da metade da meta ela desce. O imposto arrecadado some da economia.
 */
public final class TaxEngine {
	private TaxEngine() {
	}

	private static final int HISTORY_DAYS = 14;
	/** Dias sem entrar para o jogador deixar de contar como ativo. */
	private static final int ACTIVE_DAYS = 7;

	public static TaxData data(MinecraftServer server) {
		return server.getDataStorage().computeIfAbsent(TaxData.TYPE);
	}

	public static void register() {
		ServerLifecycleEvents.SERVER_STARTED.register(TaxEngine::sync);
		ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, success) -> sync(server));
	}

	/** Atualiza as alíquotas de {@link TaxState} a partir do que está salvo. */
	public static void sync(MinecraftServer server) {
		TaxData data = data(server);
		if (!data.initialized) {
			data.initialized = true;
			data.pressure = EconomySettings.taxes().startPressure();
			data.markDirty();
		}
		TaxState.apply(data.pressure, data.priceIndex);
	}

	private static long today(MinecraftServer server) {
		return MarketEngine.data(server).totalHours / MarketEngine.HOURS_PER_DAY;
	}

	// ------------------------------------------------------------------ cobrança

	private static void collect(MinecraftServer server, UUID player, long tax) {
		if (tax <= 0) {
			return;
		}
		TaxData data = data(server);
		data.collectedToday += tax;
		data.collectedTotal += tax;
		if (player != null) {
			data.taxToday.merge(player, tax, Long::sum);
			data.taxTotal.merge(player, tax, Long::sum);
		}
		data.markDirty();
	}

	/** Imposto sobre uma venda ao mercado NPC (já registrado como pago). */
	public static long salesTax(MinecraftServer server, UUID player, long gross) {
		if (!TaxState.enabled || gross <= 0) {
			return 0;
		}
		long tax = Math.round(gross * TaxState.salesTax);
		collect(server, player, tax);
		return tax;
	}

	/** Imposto de renda sobre {@code gross} recebido agora (marginal sobre a renda do dia). */
	public static long incomeTax(MinecraftServer server, UUID player, long gross) {
		if (!TaxState.enabled || gross <= 0) {
			return 0;
		}
		TaxData data = data(server);
		long before = data.incomeToday.getOrDefault(player, 0L);
		long after = before + gross;
		data.incomeToday.put(player, after);
		long tax = Math.min(gross, TaxState.incomeTaxFor(after) - TaxState.incomeTaxFor(before));
		data.markDirty();
		collect(server, player, tax);
		return Math.max(0, tax);
	}

	/** Imposto sobre o faturamento de empresa vindo de clientes NPC. */
	public static long companyTax(MinecraftServer server, long gross) {
		if (!TaxState.enabled || gross <= 0) {
			return 0;
		}
		long tax = Math.round(gross * TaxState.companyTax);
		collect(server, null, tax);
		return tax;
	}

	// ------------------------------------------------------------------ hora a hora e dia a dia

	public static void hourly(MinecraftServer server) {
		TaxData data = data(server);
		long today = today(server);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Long last = data.lastSeen.put(player.getUUID(), today);
			if (last == null || last != today) {
				data.markDirty();
			}
		}
	}

	/** Todo o dinheiro do mundo: bolsos, contas, renda fixa e caixas das empresas. */
	public static long moneySupply(MinecraftServer server) {
		long total = Economy.totalWallets(server);
		BankData bank = BankEngine.data(server);
		for (long v : bank.accounts.values()) {
			total += v;
		}
		for (List<BankData.Investment> list : bank.investments.values()) {
			for (BankData.Investment inv : list) {
				total += inv.principal;
			}
		}
		for (FirmData.Firm firm : FirmEngine.data(server).firms.values()) {
			total += firm.cash;
		}
		return total;
	}

	public static int activePlayers(MinecraftServer server) {
		long today = today(server);
		TaxData data = data(server);
		int active = 0;
		for (long day : data.lastSeen.values()) {
			if (day >= today - ACTIVE_DAYS) {
				active++;
			}
		}
		return Math.max(1, active);
	}

	/** Virada do dia (chamado pelo mercado antes do jornal fechar a edição). */
	/**
	 * Registra dinheiro que entrou (+) ou saiu (-) da economia, por origem. Transferências entre
	 * jogadores e empresas não contam.
	 */
	public static void flow(MinecraftServer server, String source, long cents) {
		if (cents == 0) {
			return;
		}
		TaxData data = data(server);
		data.flowsToday.merge(source, cents, Long::sum);
		data.markDirty();
	}

	/** Uma linha por dia no log: quanto dinheiro foi criado e destruído, e de onde. */
	private static void logFlows(TaxData data) {
		long created = 0;
		long destroyed = 0;
		StringBuilder in = new StringBuilder();
		StringBuilder out = new StringBuilder();
		for (Map.Entry<String, Long> e : data.flowsToday.entrySet()) {
			long v = e.getValue();
			if (v >= 0) {
				created += v;
				in.append(in.isEmpty() ? "" : ", ").append(e.getKey()).append(' ').append(Economy.format(v));
			} else {
				destroyed -= v;
				out.append(out.isEmpty() ? "" : ", ").append(e.getKey()).append(' ').append(Economy.format(-v));
			}
		}
		com.cmsj.CMSJ_economy.LOGGER.info("Economia do dia: criado {} [{}], destruído {} [{}], saldo {}{}",
				Economy.format(created), in, Economy.format(destroyed), out, created >= destroyed ? "+" : "-",
				Economy.format(Math.abs(created - destroyed)));
		data.flowsToday.clear();
	}

	public static void daily(MinecraftServer server) {
		var settings = EconomySettings.taxes();
		TaxData data = data(server);
		sync(server);
		hourly(server); // quem está online agora conta como ativo hoje

		if (settings.enabled()) {
			chargeWealthTax(server, data);
		}

		long perCapita = moneySupply(server) / activePlayers(server);
		int move = 0;
		if (data.perCapita > 0) {
			double growth = (perCapita - data.perCapita) / (double) data.perCapita;
			data.history.add((float) growth);
			while (data.history.size() > HISTORY_DAYS) {
				data.history.removeFirst();
			}
			if (settings.enabled()) {
				// Média dos últimos 3 dias: um jogador rico num dia não vira o imposto de todos.
				double trend = 0;
				int n = Math.min(3, data.history.size());
				for (int k = data.history.size() - n; k < data.history.size(); k++) {
					trend += data.history.get(k);
				}
				trend /= Math.max(1, n);
				double before = data.pressure;
				if (trend > settings.targetGrowth()) {
					data.pressure = Math.min(1, data.pressure + settings.step());
				} else if (trend < settings.targetGrowth() / 2) {
					data.pressure = Math.max(0, data.pressure - settings.step());
				}
				move = Double.compare(data.pressure, before);
			}
		}
		data.perCapita = perCapita;
		data.lastMove = move;

		// Correção monetária: anda devagar até o dinheiro por jogador ÷ referência (nunca abaixo de 1).
		var idx = settings.indexation();
		if (idx.enabled() && idx.reference() > 0) {
			double target = Math.clamp(perCapita / (double) idx.reference(), 1, idx.max());
			double step = data.priceIndex * idx.dailyStep();
			data.priceIndex = Math.clamp(target, data.priceIndex - step, data.priceIndex + step);
		}

		logFlows(data);
		data.collectedYesterday = data.collectedToday;
		data.collectedToday = 0;
		data.incomeToday.clear();
		data.taxToday.clear();
		long today = today(server);
		data.lastSeen.values().removeIf(day -> day < today - 60);
		data.markDirty();
		TaxState.apply(data.pressure, data.priceIndex);
		com.cmsj.CMSJ_economy.LOGGER.info("Banco Central: dinheiro por jogador {} (crescimento {}), pressão {}, índice {}",
				Economy.format(perCapita), pct(data.lastGrowth()), pct(data.pressure), String.format(java.util.Locale.ROOT, "%.3f", data.priceIndex));

		if (settings.enabled() && move != 0) {
			double growth = data.lastGrowth();
			final int m = move;
			MarketEngine.broadcast(server, () -> Component.literal(Lang.t("[Banco Central] ", "[Central Bank] "))
					.withStyle(ChatFormatting.AQUA)
					.append(Component.literal(m > 0
							? Lang.t("Inflação de " + pct(growth) + " (meta " + pct(settings.targetGrowth()) + "): impostos sobem. ",
									"Inflation at " + pct(growth) + " (target " + pct(settings.targetGrowth()) + "): taxes go up. ")
							: Lang.t("Inflação de " + pct(growth) + ": impostos caem. ", "Inflation at " + pct(growth) + ": taxes go down."))
							.withStyle(m > 0 ? ChatFormatting.RED : ChatFormatting.GREEN))
					.append(Component.literal(Lang.t("Vendas " + pct(TaxState.salesTax) + " • IR " + pct(TaxState.incomeRate) + "/"
							+ pct(TaxState.incomeRate * 2), "Sales " + pct(TaxState.salesTax) + " • Income " + pct(TaxState.incomeRate)
							+ "/" + pct(TaxState.incomeRate * 2))).withStyle(ChatFormatting.GRAY)));
		}
	}

	/** Imposto sobre fortuna: parte do saldo da conta acima do limite. */
	private static void chargeWealthTax(MinecraftServer server, TaxData data) {
		var wealth = EconomySettings.taxes().wealth();
		if (!wealth.enabled() || TaxState.wealthTax <= 0) {
			return;
		}
		BankData bank = BankEngine.data(server);
		for (Map.Entry<UUID, Long> e : bank.accounts.entrySet()) {
			long above = e.getValue() - wealth.threshold();
			if (above <= 0) {
				continue;
			}
			long tax = Math.round(above * TaxState.wealthTax);
			if (tax <= 0) {
				continue;
			}
			e.setValue(e.getValue() - tax);
			collect(server, e.getKey(), tax);
			flow(server, "fortuna", -tax);
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			if (player != null) {
				Lang.say(player, () -> Component.literal(Lang.t("[Impostos] Imposto sobre fortuna: -", "[Taxes] Wealth tax: -")
						+ Economy.format(tax) + Lang.t(" da conta (saldo acima de ", " from your account (balance above ")
						+ Economy.format(wealth.threshold()) + ").").withStyle(ChatFormatting.GRAY));
			}
		}
		bank.markDirty();
	}

	public static String pct(double fraction) {
		return String.format(java.util.Locale.ROOT, "%.1f%%", fraction * 100).replace(".0%", "%");
	}
}
