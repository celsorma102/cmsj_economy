package com.cmsj.data;

import com.cmsj.CMSJ_economy;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

import java.io.Reader;
import java.util.List;
import java.util.Map;

/**
 * Números de balanceamento, lidos de {@code data/cmsj_economy/cmsj_economy/settings.json}. Os datapacks
 * se somam: cada um só precisa trazer os campos que quer mudar (os objetos são mesclados campo a
 * campo, o datapack de cima vence). Valores em dinheiro são em centavos; taxas são frações (0.05 = 5%).
 */
public final class EconomySettings {
	public static final Identifier ID = CMSJ_economy.id("settings");
	private static final Identifier FILE = CMSJ_economy.id("cmsj_economy/settings.json");

	public record Bank(long startingBalance, double deathLoss, int maxLoans, int loanDays, double loanRate,
			double overdueRate, double stockFee, int dividendMonthDays) {
		static final Bank DEFAULT = new Bank(0, 0.90, 2, 3, 0.0025, 0.005, 0.005, 7);
		static final Codec<Bank> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.LONG.optionalFieldOf("starting_balance", DEFAULT.startingBalance).forGetter(Bank::startingBalance),
				Codec.doubleRange(0, 1).optionalFieldOf("death_loss", DEFAULT.deathLoss).forGetter(Bank::deathLoss),
				Codec.intRange(0, 100).optionalFieldOf("max_loans", DEFAULT.maxLoans).forGetter(Bank::maxLoans),
				Codec.intRange(1, 365).optionalFieldOf("loan_days", DEFAULT.loanDays).forGetter(Bank::loanDays),
				Codec.doubleRange(0, 1).optionalFieldOf("loan_rate_per_hour", DEFAULT.loanRate).forGetter(Bank::loanRate),
				Codec.doubleRange(0, 1).optionalFieldOf("overdue_rate_per_hour", DEFAULT.overdueRate).forGetter(Bank::overdueRate),
				Codec.doubleRange(0, 1).optionalFieldOf("stock_fee", DEFAULT.stockFee).forGetter(Bank::stockFee),
				Codec.intRange(1, 365).optionalFieldOf("dividend_month_days", DEFAULT.dividendMonthDays).forGetter(Bank::dividendMonthDays)
		).apply(i, Bank::new));
	}

	public record Market(double eventChance, int maxEvents, double priceMinMultiplier, double priceMaxMultiplier,
			double auctionChance, int maxAuctions) {
		static final Market DEFAULT = new Market(0.45, 2, 0.05, 4.0, 0.03, 3);
		static final Codec<Market> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.doubleRange(0, 1).optionalFieldOf("event_chance_per_day", DEFAULT.eventChance).forGetter(Market::eventChance),
				Codec.intRange(0, 20).optionalFieldOf("max_events", DEFAULT.maxEvents).forGetter(Market::maxEvents),
				Codec.doubleRange(0.01, 1).optionalFieldOf("price_min_multiplier", DEFAULT.priceMinMultiplier).forGetter(Market::priceMinMultiplier),
				Codec.doubleRange(1, 100).optionalFieldOf("price_max_multiplier", DEFAULT.priceMaxMultiplier).forGetter(Market::priceMaxMultiplier),
				Codec.doubleRange(0, 1).optionalFieldOf("auction_chance_per_hour", DEFAULT.auctionChance).forGetter(Market::auctionChance),
				Codec.intRange(0, 20).optionalFieldOf("max_auctions", DEFAULT.maxAuctions).forGetter(Market::maxAuctions)
		).apply(i, Market::new));
	}

	public record Contracts(int boardMin, int boardPerExtraPlayer, int boardMax, double newContractChance) {
		static final Contracts DEFAULT = new Contracts(6, 2, 16, 0.35);
		static final Codec<Contracts> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.intRange(1, 64).optionalFieldOf("board_min", DEFAULT.boardMin).forGetter(Contracts::boardMin),
				Codec.intRange(0, 64).optionalFieldOf("board_per_extra_player", DEFAULT.boardPerExtraPlayer).forGetter(Contracts::boardPerExtraPlayer),
				Codec.intRange(1, 64).optionalFieldOf("board_max", DEFAULT.boardMax).forGetter(Contracts::boardMax),
				Codec.doubleRange(0, 1).optionalFieldOf("new_contract_chance_per_hour", DEFAULT.newContractChance).forGetter(Contracts::newContractChance)
		).apply(i, Contracts::new));
	}

	/**
	 * Lojas. Cada cliente NPC compra com chance {@code customerBuyChance} e traz um orçamento sorteado
	 * em torno de {@code customerBudget} (centavos): leva quantas unidades o orçamento paga, até
	 * {@code maxPerCustomer} (e meia pilha). Item mais caro que o orçamento só vende às vezes (chance
	 * orçamento ÷ preço). A loja vende no máximo {@code maxItemsPerHour} itens por hora.
	 */
	public record Shops(double buyRange, int villageRadius, int caixaRadius, int rankingDays, List<Long> rankingPrizes,
			double customerBuyChance, int maxPerCustomer, int maxItemsPerHour, long customerBudget) {
		static final Shops DEFAULT = new Shops(8.0, 48, 8, 7, List.of(50000L, 25000L, 10000L), 0.5, 32, 64, 2000);
		static final Codec<Shops> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.doubleRange(1, 64).optionalFieldOf("player_buy_range", DEFAULT.buyRange).forGetter(Shops::buyRange),
				Codec.intRange(0, 256).optionalFieldOf("village_radius", DEFAULT.villageRadius).forGetter(Shops::villageRadius),
				Codec.intRange(0, 32).optionalFieldOf("caixa_radius", DEFAULT.caixaRadius).forGetter(Shops::caixaRadius),
				Codec.intRange(1, 365).optionalFieldOf("ranking_days", DEFAULT.rankingDays).forGetter(Shops::rankingDays),
				Codec.LONG.listOf().optionalFieldOf("ranking_prizes", DEFAULT.rankingPrizes).forGetter(Shops::rankingPrizes),
				Codec.doubleRange(0, 1).optionalFieldOf("customer_buy_chance", DEFAULT.customerBuyChance).forGetter(Shops::customerBuyChance),
				Codec.intRange(1, 64).optionalFieldOf("max_per_customer", DEFAULT.maxPerCustomer).forGetter(Shops::maxPerCustomer),
				Codec.intRange(1, 10000).optionalFieldOf("max_items_per_hour", DEFAULT.maxItemsPerHour).forGetter(Shops::maxItemsPerHour),
				Codec.LONG.optionalFieldOf("customer_budget", DEFAULT.customerBudget).forGetter(Shops::customerBudget)
		).apply(i, Shops::new));

		/** Prêmio da posição {@code index} (0 = primeiro lugar), ou 0. */
		public long prize(int index) {
			return index < rankingPrizes.size() ? rankingPrizes.get(index) : 0;
		}
	}

	public record News(long editionPrice, long adPrice, int adHours, double fakeRumorChance) {
		static final News DEFAULT = new News(200, 2000, 24, 0.30);
		static final Codec<News> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.LONG.optionalFieldOf("edition_price", DEFAULT.editionPrice).forGetter(News::editionPrice),
				Codec.LONG.optionalFieldOf("ad_price", DEFAULT.adPrice).forGetter(News::adPrice),
				Codec.intRange(1, 24 * 30).optionalFieldOf("ad_hours", DEFAULT.adHours).forGetter(News::adHours),
				Codec.doubleRange(0, 1).optionalFieldOf("fake_rumor_chance", DEFAULT.fakeRumorChance).forGetter(News::fakeRumorChance)
		).apply(i, News::new));
	}

	/** Um prazo da renda fixa: {@code rate} é o rendimento total no prazo (0.09 = 9%). */
	public record Term(int days, double rate) {
		static final Codec<Term> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.intRange(1, 365).fieldOf("days").forGetter(Term::days),
				Codec.doubleRange(0, 10).fieldOf("rate").forGetter(Term::rate)
		).apply(i, Term::new));

		/** Rendimento de hoje: o Banco Central corta os juros quando a inflação está alta. */
		public double effectiveRate() {
			return rate * com.cmsj.tax.TaxState.rateFactor;
		}
	}

	public record FixedIncome(List<Term> terms, long minAmount, int maxActive) {
		static final FixedIncome DEFAULT = new FixedIncome(
				List.of(new Term(1, 0.01), new Term(3, 0.035), new Term(7, 0.09)), 1000, 3);
		static final Codec<FixedIncome> CODEC = RecordCodecBuilder.create(i -> i.group(
				Term.CODEC.listOf(0, 3).optionalFieldOf("terms", DEFAULT.terms).forGetter(FixedIncome::terms),
				Codec.LONG.optionalFieldOf("min_amount", DEFAULT.minAmount).forGetter(FixedIncome::minAmount),
				Codec.intRange(0, 10).optionalFieldOf("max_active", DEFAULT.maxActive).forGetter(FixedIncome::maxActive)
		).apply(i, FixedIncome::new));
	}

	/** Plano de seguro: cobre até {@code coverage} centavos do bolso por {@code dailyPrice} a cada dia. */
	public record Plan(long coverage, long dailyPrice) {
		static final Codec<Plan> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.LONG.fieldOf("coverage").forGetter(Plan::coverage),
				Codec.LONG.fieldOf("daily_price").forGetter(Plan::dailyPrice)
		).apply(i, Plan::new));
	}

	public record Insurance(double deathLoss, List<Plan> plans) {
		static final Insurance DEFAULT = new Insurance(0.30, List.of(new Plan(50000, 300), new Plan(500000, 2000)));
		static final Codec<Insurance> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.doubleRange(0, 1).optionalFieldOf("death_loss", DEFAULT.deathLoss).forGetter(Insurance::deathLoss),
				Plan.CODEC.listOf(0, 3).optionalFieldOf("plans", DEFAULT.plans).forGetter(Insurance::plans)
		).apply(i, Insurance::new));
	}

	/**
	 * Terrenos: um chunk inteiro (toda a altura) por compra. Preço sobe a cada chunk que o jogador já
	 * tem; o IPTU é cobrado a cada 24 h com o dono online.
	 */
	public record Land(long price, double priceGrowth, double refund, long dailyTax, int maxPlots, int graceDays,
			int structureMargin, int mapRadius, boolean protectExplosions, List<String> dimensions) {
		static final Land DEFAULT = new Land(15000, 0.20, 0.50, 200, 25, 3, 1, 7, true,
				List.of("minecraft:overworld", "minecraft:the_nether"));
		static final Codec<Land> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.LONG.optionalFieldOf("price", DEFAULT.price).forGetter(Land::price),
				Codec.doubleRange(0, 10).optionalFieldOf("price_growth", DEFAULT.priceGrowth).forGetter(Land::priceGrowth),
				Codec.doubleRange(0, 1).optionalFieldOf("refund", DEFAULT.refund).forGetter(Land::refund),
				Codec.LONG.optionalFieldOf("daily_tax", DEFAULT.dailyTax).forGetter(Land::dailyTax),
				Codec.intRange(0, 1000).optionalFieldOf("max_plots", DEFAULT.maxPlots).forGetter(Land::maxPlots),
				Codec.intRange(0, 365).optionalFieldOf("grace_days", DEFAULT.graceDays).forGetter(Land::graceDays),
				Codec.intRange(0, 4).optionalFieldOf("structure_margin", DEFAULT.structureMargin).forGetter(Land::structureMargin),
				Codec.intRange(2, 10).optionalFieldOf("map_radius", DEFAULT.mapRadius).forGetter(Land::mapRadius),
				Codec.BOOL.optionalFieldOf("protect_explosions", DEFAULT.protectExplosions).forGetter(Land::protectExplosions),
				Codec.STRING.listOf().optionalFieldOf("dimensions", DEFAULT.dimensions).forGetter(Land::dimensions)
		).apply(i, Land::new));

		/** Preço do próximo chunk para quem já tem {@code owned} (com a correção monetária). */
		public long priceFor(int owned) {
			return com.cmsj.tax.TaxState.index(Math.round(price * (1 + priceGrowth * owned)));
		}
	}

	/**
	 * Melhorias de terrenos (por propriedade) e de lojas (por loja), pagas uma vez, em centavos. A viagem
	 * custa {@code travelBase} + {@code travelPer100Blocks} a cada 100 blocos, ou + {@code travelDimension} se
	 * mudar de dimensão.
	 */
	public record Upgrades(long lighting, long welcome, long travelPoint, long travelBase, long travelPer100Blocks,
			long travelDimension, long storage, long facade, long counter, int counterOffers, long typeChange) {
		static final Upgrades DEFAULT = new Upgrades(200000, 50000, 1000000, 2000, 100, 10000, 250000, 50000, 600000, 6, 10000);
		private static final Codec<Long> PRICE = Codec.LONG.validate(v -> v >= 0 ? com.mojang.serialization.DataResult.success(v)
				: com.mojang.serialization.DataResult.error(() -> "preço negativo: " + v));
		static final Codec<Upgrades> CODEC = RecordCodecBuilder.create(i -> i.group(
				PRICE.optionalFieldOf("land_lighting", DEFAULT.lighting).forGetter(Upgrades::lighting),
				PRICE.optionalFieldOf("land_welcome", DEFAULT.welcome).forGetter(Upgrades::welcome),
				PRICE.optionalFieldOf("land_travel_point", DEFAULT.travelPoint).forGetter(Upgrades::travelPoint),
				PRICE.optionalFieldOf("travel_base", DEFAULT.travelBase).forGetter(Upgrades::travelBase),
				PRICE.optionalFieldOf("travel_per_100_blocks", DEFAULT.travelPer100Blocks).forGetter(Upgrades::travelPer100Blocks),
				PRICE.optionalFieldOf("travel_dimension", DEFAULT.travelDimension).forGetter(Upgrades::travelDimension),
				PRICE.optionalFieldOf("shop_storage", DEFAULT.storage).forGetter(Upgrades::storage),
				PRICE.optionalFieldOf("shop_facade", DEFAULT.facade).forGetter(Upgrades::facade),
				PRICE.optionalFieldOf("shop_counter", DEFAULT.counter).forGetter(Upgrades::counter),
				Codec.intRange(1, 6).optionalFieldOf("counter_offers", DEFAULT.counterOffers).forGetter(Upgrades::counterOffers),
				PRICE.optionalFieldOf("shop_type_change", DEFAULT.typeChange).forGetter(Upgrades::typeChange)
		).apply(i, Upgrades::new));
	}

	public record Licenses(long price, int days, double sellBonus, int maxActive) {
		static final Licenses DEFAULT = new Licenses(5000, 7, 0.10, 2);
		static final Codec<Licenses> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.LONG.optionalFieldOf("price", DEFAULT.price).forGetter(Licenses::price),
				Codec.intRange(1, 365).optionalFieldOf("days", DEFAULT.days).forGetter(Licenses::days),
				Codec.doubleRange(0, 1).optionalFieldOf("sell_bonus", DEFAULT.sellBonus).forGetter(Licenses::sellBonus),
				Codec.intRange(0, 9).optionalFieldOf("max_active", DEFAULT.maxActive).forGetter(Licenses::maxActive)
		).apply(i, Licenses::new));

		/** Preço com a correção monetária. */
		public long cost() {
			return com.cmsj.tax.TaxState.index(price);
		}
	}

	/**
	 * Lojas da empresa em terreno da empresa: {@code customers} a mais por hora, e {@code mallCustomers} a cada
	 * marco de tipos de loja diferentes no mesmo lugar (centro comercial).
	 */
	public record FirmLand(int customers, int mallCustomers, int mallTypes1, int mallTypes2) {
		static final FirmLand DEFAULT = new FirmLand(1, 1, 3, 5);
		static final Codec<FirmLand> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.intRange(0, 20).optionalFieldOf("customers", DEFAULT.customers).forGetter(FirmLand::customers),
				Codec.intRange(0, 20).optionalFieldOf("mall_customers", DEFAULT.mallCustomers).forGetter(FirmLand::mallCustomers),
				Codec.intRange(1, 9).optionalFieldOf("mall_types_1", DEFAULT.mallTypes1).forGetter(FirmLand::mallTypes1),
				Codec.intRange(1, 9).optionalFieldOf("mall_types_2", DEFAULT.mallTypes2).forGetter(FirmLand::mallTypes2)
		).apply(i, FirmLand::new));
	}

	/**
	 * Empresas de jogadores: abertas com custo e nível de carreira mínimo. A especialidade (uma
	 * categoria do mercado) faz as lojas da empresa venderem mais desses produtos.
	 */
	public record Firms(long price, int minCareerLevel, double specialtyBonus, double subSpecialtyBonus, int customerBonus,
			double withdrawFee, int maxMembers, long subChangePrice, FirmFinance finance, FirmLand land) {
		static final Firms DEFAULT = new Firms(50000, 8, 0.15, 0.10, 1, 0.05, 10, 10000, FirmFinance.DEFAULT, FirmLand.DEFAULT);
		static final Codec<Firms> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.LONG.optionalFieldOf("price", DEFAULT.price).forGetter(Firms::price),
				Codec.intRange(0, 1000).optionalFieldOf("min_career_level", DEFAULT.minCareerLevel).forGetter(Firms::minCareerLevel),
				Codec.doubleRange(0, 5).optionalFieldOf("specialty_bonus", DEFAULT.specialtyBonus).forGetter(Firms::specialtyBonus),
				Codec.doubleRange(0, 5).optionalFieldOf("sub_specialty_bonus", DEFAULT.subSpecialtyBonus).forGetter(Firms::subSpecialtyBonus),
				Codec.intRange(0, 20).optionalFieldOf("customer_bonus", DEFAULT.customerBonus).forGetter(Firms::customerBonus),
				Codec.doubleRange(0, 1).optionalFieldOf("withdraw_fee", DEFAULT.withdrawFee).forGetter(Firms::withdrawFee),
				Codec.intRange(1, 100).optionalFieldOf("max_members", DEFAULT.maxMembers).forGetter(Firms::maxMembers),
				Codec.LONG.optionalFieldOf("sub_change_price", DEFAULT.subChangePrice).forGetter(Firms::subChangePrice),
				FirmFinance.CODEC.optionalFieldOf("finance", DEFAULT.finance).forGetter(Firms::finance),
				FirmLand.CODEC.optionalFieldOf("land", DEFAULT.land).forGetter(Firms::land)
		).apply(i, Firms::new));

		/** Custo de abrir, com a correção monetária. */
		public long openCost() {
			return com.cmsj.tax.TaxState.index(price);
		}

		/** Custo de trocar a sub-área, com a correção monetária. */
		public long subChangeCost() {
			return com.cmsj.tax.TaxState.index(subChangePrice);
		}
	}

	/**
	 * Empresas, fase 2: abrir capital (IPO), empréstimo empresarial e salários. O preço da ação é
	 * (caixa - dívida + {@code valuation_days} × faturamento do dia) ÷ {@code total_shares}.
	 */
	public record FirmFinance(long ipoFee, long ipoMinRevenue, int totalShares, int valuationDays, int maxFloat,
			int maxPayout, double loanLimitDays, double loanDailyRate, int loanDays, long maxSalary, boolean npcInvestors,
			double npcTradeShare) {
		static final FirmFinance DEFAULT = new FirmFinance(50000, 200000, 1000, 7, 49, 50, 3.0, 0.06, 7, 100000, true, 0.03);
		static final Codec<FirmFinance> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.LONG.optionalFieldOf("ipo_fee", DEFAULT.ipoFee).forGetter(FirmFinance::ipoFee),
				Codec.LONG.optionalFieldOf("ipo_min_revenue", DEFAULT.ipoMinRevenue).forGetter(FirmFinance::ipoMinRevenue),
				Codec.intRange(10, 1_000_000).optionalFieldOf("total_shares", DEFAULT.totalShares).forGetter(FirmFinance::totalShares),
				Codec.intRange(0, 100).optionalFieldOf("valuation_days", DEFAULT.valuationDays).forGetter(FirmFinance::valuationDays),
				Codec.intRange(1, 100).optionalFieldOf("max_float", DEFAULT.maxFloat).forGetter(FirmFinance::maxFloat),
				Codec.intRange(0, 100).optionalFieldOf("max_payout", DEFAULT.maxPayout).forGetter(FirmFinance::maxPayout),
				Codec.doubleRange(0, 100).optionalFieldOf("loan_limit_days", DEFAULT.loanLimitDays).forGetter(FirmFinance::loanLimitDays),
				Codec.doubleRange(0, 1).optionalFieldOf("loan_daily_rate", DEFAULT.loanDailyRate).forGetter(FirmFinance::loanDailyRate),
				Codec.intRange(1, 100).optionalFieldOf("loan_days", DEFAULT.loanDays).forGetter(FirmFinance::loanDays),
				Codec.LONG.optionalFieldOf("max_salary", DEFAULT.maxSalary).forGetter(FirmFinance::maxSalary),
				Codec.BOOL.optionalFieldOf("npc_investors", DEFAULT.npcInvestors).forGetter(FirmFinance::npcInvestors),
				Codec.doubleRange(0, 1).optionalFieldOf("npc_trade_share", DEFAULT.npcTradeShare).forGetter(FirmFinance::npcTradeShare)
		).apply(i, FirmFinance::new));
	}

	/** Imposto de renda progressivo: isento até {@code exempt} por dia; a 2ª faixa paga o dobro. */
	public record IncomeTax(long exempt, long bracket2, double min, double max) {
		static final IncomeTax DEFAULT = new IncomeTax(5000, 25000, 0.05, 0.10);
		static final Codec<IncomeTax> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.LONG.optionalFieldOf("exempt", DEFAULT.exempt).forGetter(IncomeTax::exempt),
				Codec.LONG.optionalFieldOf("bracket2", DEFAULT.bracket2).forGetter(IncomeTax::bracket2),
				Codec.doubleRange(0, 0.5).optionalFieldOf("min", DEFAULT.min).forGetter(IncomeTax::min),
				Codec.doubleRange(0, 0.5).optionalFieldOf("max", DEFAULT.max).forGetter(IncomeTax::max)
		).apply(i, IncomeTax::new));
	}

	/** Imposto sobre fortuna: sobre o saldo da conta acima de {@code threshold}, uma vez por dia. */
	public record WealthTax(boolean enabled, long threshold, double max) {
		static final WealthTax DEFAULT = new WealthTax(true, 500000, 0.002);
		static final Codec<WealthTax> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.BOOL.optionalFieldOf("enabled", DEFAULT.enabled).forGetter(WealthTax::enabled),
				Codec.LONG.optionalFieldOf("threshold", DEFAULT.threshold).forGetter(WealthTax::threshold),
				Codec.doubleRange(0, 0.05).optionalFieldOf("max", DEFAULT.max).forGetter(WealthTax::max)
		).apply(i, WealthTax::new));
	}

	/**
	 * Correção monetária: preços fixos (terreno, licença, empresa) acompanham o dinheiro médio por
	 * jogador, a partir de {@code reference}.
	 */
	public record Indexation(boolean enabled, long reference, double max, double dailyStep) {
		static final Indexation DEFAULT = new Indexation(true, 300000, 5.0, 0.05);
		static final Codec<Indexation> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.BOOL.optionalFieldOf("enabled", DEFAULT.enabled).forGetter(Indexation::enabled),
				Codec.LONG.optionalFieldOf("reference", DEFAULT.reference).forGetter(Indexation::reference),
				Codec.doubleRange(1, 100).optionalFieldOf("max", DEFAULT.max).forGetter(Indexation::max),
				Codec.doubleRange(0, 1).optionalFieldOf("daily_step", DEFAULT.dailyStep).forGetter(Indexation::dailyStep)
		).apply(i, Indexation::new));
	}

	/**
	 * Impostos e Banco Central: todo dia mede quanto o dinheiro por jogador cresceu; acima da meta, a
	 * "pressão" sobe um degrau e todas as alíquotas sobem junto (abaixo da metade da meta, descem).
	 */
	public record Taxes(boolean enabled, double targetGrowth, double step, double startPressure, double salesMin,
			double salesMax, double companyMin, double companyMax, double fixedIncomeMinFactor, IncomeTax income,
			WealthTax wealth, Indexation indexation) {
		static final Taxes DEFAULT = new Taxes(true, 0.03, 0.05, 0.2, 0.0, 0.08, 0.02, 0.06, 0.5, IncomeTax.DEFAULT,
				WealthTax.DEFAULT, Indexation.DEFAULT);
		static final Codec<Taxes> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.BOOL.optionalFieldOf("enabled", DEFAULT.enabled).forGetter(Taxes::enabled),
				Codec.doubleRange(0, 1).optionalFieldOf("target_growth", DEFAULT.targetGrowth).forGetter(Taxes::targetGrowth),
				Codec.doubleRange(0, 1).optionalFieldOf("step", DEFAULT.step).forGetter(Taxes::step),
				Codec.doubleRange(0, 1).optionalFieldOf("start_pressure", DEFAULT.startPressure).forGetter(Taxes::startPressure),
				Codec.doubleRange(0, 0.5).optionalFieldOf("sales_min", DEFAULT.salesMin).forGetter(Taxes::salesMin),
				Codec.doubleRange(0, 0.5).optionalFieldOf("sales_max", DEFAULT.salesMax).forGetter(Taxes::salesMax),
				Codec.doubleRange(0, 0.5).optionalFieldOf("company_min", DEFAULT.companyMin).forGetter(Taxes::companyMin),
				Codec.doubleRange(0, 0.5).optionalFieldOf("company_max", DEFAULT.companyMax).forGetter(Taxes::companyMax),
				Codec.doubleRange(0, 1).optionalFieldOf("fixed_income_min_factor", DEFAULT.fixedIncomeMinFactor).forGetter(Taxes::fixedIncomeMinFactor),
				IncomeTax.CODEC.optionalFieldOf("income", DEFAULT.income).forGetter(Taxes::income),
				WealthTax.CODEC.optionalFieldOf("wealth", DEFAULT.wealth).forGetter(Taxes::wealth),
				Indexation.CODEC.optionalFieldOf("indexation", DEFAULT.indexation).forGetter(Taxes::indexation)
		).apply(i, Taxes::new));
	}

	public record Values(Bank bank, Market market, Contracts contracts, Shops shops, News news,
			FixedIncome fixedIncome, Insurance insurance, Licenses licenses, Land land, Firms firms, Taxes taxes, Upgrades upgrades) {
		static final Values DEFAULT = new Values(Bank.DEFAULT, Market.DEFAULT, Contracts.DEFAULT, Shops.DEFAULT, News.DEFAULT,
				FixedIncome.DEFAULT, Insurance.DEFAULT, Licenses.DEFAULT, Land.DEFAULT, Firms.DEFAULT,
				Taxes.DEFAULT, Upgrades.DEFAULT);
		public static final Codec<Values> CODEC = RecordCodecBuilder.create(i -> i.group(
				Bank.CODEC.optionalFieldOf("bank", Bank.DEFAULT).forGetter(Values::bank),
				Market.CODEC.optionalFieldOf("market", Market.DEFAULT).forGetter(Values::market),
				Contracts.CODEC.optionalFieldOf("contracts", Contracts.DEFAULT).forGetter(Values::contracts),
				Shops.CODEC.optionalFieldOf("shops", Shops.DEFAULT).forGetter(Values::shops),
				News.CODEC.optionalFieldOf("news", News.DEFAULT).forGetter(Values::news),
				FixedIncome.CODEC.optionalFieldOf("fixed_income", FixedIncome.DEFAULT).forGetter(Values::fixedIncome),
				Insurance.CODEC.optionalFieldOf("insurance", Insurance.DEFAULT).forGetter(Values::insurance),
				Licenses.CODEC.optionalFieldOf("licenses", Licenses.DEFAULT).forGetter(Values::licenses),
				Land.CODEC.optionalFieldOf("land", Land.DEFAULT).forGetter(Values::land),
				Firms.CODEC.optionalFieldOf("companies", Firms.DEFAULT).forGetter(Values::firms),
				Taxes.CODEC.optionalFieldOf("taxes", Taxes.DEFAULT).forGetter(Values::taxes),
				Upgrades.CODEC.optionalFieldOf("upgrades", Upgrades.DEFAULT).forGetter(Values::upgrades)
		).apply(i, Values::new));
	}

	private static Values current = Values.DEFAULT;

	private EconomySettings() {
	}

	public static Values get() {
		return current;
	}

	/** Usado pelo cliente ao receber os valores do servidor ({@link SettingsSync}). */
	public static void setCurrent(Values values) {
		current = values;
	}

	public static Bank bank() {
		return current.bank;
	}

	public static Market market() {
		return current.market;
	}

	public static Contracts contracts() {
		return current.contracts;
	}

	public static Shops shops() {
		return current.shops;
	}

	public static News news() {
		return current.news;
	}

	public static FixedIncome fixedIncome() {
		return current.fixedIncome;
	}

	public static Insurance insurance() {
		return current.insurance;
	}

	public static Licenses licenses() {
		return current.licenses;
	}

	public static Land land() {
		return current.land;
	}

	public static Firms firms() {
		return current.firms;
	}

	public static Upgrades upgrades() {
		return current.upgrades;
	}

	public static Taxes taxes() {
		return current.taxes;
	}

	/** Lê e mescla todas as cópias do arquivo, de baixo para cima na lista de datapacks. */
	public static final class Loader extends SimplePreparableReloadListener<Values> {
		@Override
		protected Values prepare(ResourceManager manager, ProfilerFiller profiler) {
			JsonObject merged = new JsonObject();
			for (Resource resource : manager.getResourceStack(FILE)) {
				try (Reader reader = resource.openAsReader()) {
					merge(merged, JsonParser.parseReader(reader).getAsJsonObject());
				} catch (Exception e) {
					CMSJ_economy.LOGGER.error("settings.json do pack {} inválido, ignorado: {}", resource.sourcePackId(), e.getMessage());
				}
			}
			return Values.CODEC.parse(JsonOps.INSTANCE, merged)
					.resultOrPartial(error -> CMSJ_economy.LOGGER.error("settings.json: {}", error))
					.orElse(Values.DEFAULT);
		}

		@Override
		protected void apply(Values values, ResourceManager manager, ProfilerFiller profiler) {
			current = values;
		}

		private static void merge(JsonObject into, JsonObject from) {
			for (Map.Entry<String, JsonElement> entry : from.entrySet()) {
				JsonElement old = into.get(entry.getKey());
				if (old != null && old.isJsonObject() && entry.getValue().isJsonObject()) {
					merge(old.getAsJsonObject(), entry.getValue().getAsJsonObject());
				} else {
					into.add(entry.getKey(), entry.getValue().deepCopy());
				}
			}
		}
	}
}
