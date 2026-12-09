package com.cmsj.tax;

import com.cmsj.data.EconomySettings;

/**
 * As alíquotas de hoje, num lugar que servidor e cliente leem: o servidor preenche a partir de
 * {@link TaxData} e o cliente a partir do snapshot do mercado (para mostrar preços já com imposto).
 */
public final class TaxState {
	private TaxState() {
	}

	public static volatile boolean enabled = true;
	/** Imposto sobre vendas ao mercado NPC. */
	public static volatile double salesTax;
	/** Alíquota da 1ª faixa do IR (a 2ª é o dobro). */
	public static volatile double incomeRate;
	/** Imposto sobre o faturamento das empresas (vendas a clientes NPC). */
	public static volatile double companyTax;
	/** Imposto diário sobre o saldo acima do limite. */
	public static volatile double wealthTax;
	/** Multiplica o rendimento da renda fixa (1 = normal). */
	public static volatile double rateFactor = 1;
	/** Correção monetária dos preços fixos (1 = sem correção). */
	public static volatile double priceIndex = 1;

	/** Preço fixo com a correção monetária. */
	public static long index(long cents) {
		return priceIndex <= 1.0001 ? cents : Math.round(cents * priceIndex);
	}

	/** Recalcula as alíquotas a partir da pressão (0 a 1) e do índice de preços. */
	public static void apply(double pressure, double index) {
		var s = EconomySettings.taxes();
		enabled = s.enabled();
		if (!s.enabled()) {
			salesTax = 0;
			incomeRate = 0;
			companyTax = 0;
			wealthTax = 0;
			rateFactor = 1;
			priceIndex = 1;
			return;
		}
		double p = Math.clamp(pressure, 0, 1);
		salesTax = lerp(s.salesMin(), s.salesMax(), p);
		incomeRate = lerp(s.income().min(), s.income().max(), p);
		companyTax = lerp(s.companyMin(), s.companyMax(), p);
		wealthTax = s.wealth().enabled() ? s.wealth().max() * p : 0;
		rateFactor = lerp(1, s.fixedIncomeMinFactor(), p);
		priceIndex = s.indexation().enabled() ? Math.max(1, index) : 1;
	}

	/** Imposto de renda sobre a renda acumulada do dia (marginal: só a parte acima de cada faixa). */
	public static long incomeTaxFor(long dayIncome) {
		var income = EconomySettings.taxes().income();
		if (!enabled || dayIncome <= income.exempt()) {
			return 0;
		}
		long first = Math.min(dayIncome, income.bracket2()) - income.exempt();
		long second = Math.max(0, dayIncome - income.bracket2());
		return Math.round(first * incomeRate + second * incomeRate * 2);
	}

	private static double lerp(double a, double b, double t) {
		return a + (b - a) * t;
	}
}
