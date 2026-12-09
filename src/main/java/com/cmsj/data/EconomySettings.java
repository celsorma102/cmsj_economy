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
		static final Market DEFAULT = new Market(0.45, 2, 0.25, 4.0, 0.03, 3);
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

	public record Shops(double buyRange, int villageRadius, int caixaRadius, int rankingDays, List<Long> rankingPrizes) {
		static final Shops DEFAULT = new Shops(8.0, 48, 8, 7, List.of(50000L, 25000L, 10000L));
		static final Codec<Shops> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.doubleRange(1, 64).optionalFieldOf("player_buy_range", DEFAULT.buyRange).forGetter(Shops::buyRange),
				Codec.intRange(0, 256).optionalFieldOf("village_radius", DEFAULT.villageRadius).forGetter(Shops::villageRadius),
				Codec.intRange(0, 32).optionalFieldOf("caixa_radius", DEFAULT.caixaRadius).forGetter(Shops::caixaRadius),
				Codec.intRange(1, 365).optionalFieldOf("ranking_days", DEFAULT.rankingDays).forGetter(Shops::rankingDays),
				Codec.LONG.listOf().optionalFieldOf("ranking_prizes", DEFAULT.rankingPrizes).forGetter(Shops::rankingPrizes)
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

		/** Preço do próximo chunk para quem já tem {@code owned}. */
		public long priceFor(int owned) {
			return Math.round(price * (1 + priceGrowth * owned));
		}
	}

	public record Licenses(long price, int days, double sellBonus, int maxActive) {
		static final Licenses DEFAULT = new Licenses(5000, 7, 0.10, 2);
		static final Codec<Licenses> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.LONG.optionalFieldOf("price", DEFAULT.price).forGetter(Licenses::price),
				Codec.intRange(1, 365).optionalFieldOf("days", DEFAULT.days).forGetter(Licenses::days),
				Codec.doubleRange(0, 1).optionalFieldOf("sell_bonus", DEFAULT.sellBonus).forGetter(Licenses::sellBonus),
				Codec.intRange(0, 9).optionalFieldOf("max_active", DEFAULT.maxActive).forGetter(Licenses::maxActive)
		).apply(i, Licenses::new));
	}

	/**
	 * Empresas de jogadores: abertas com custo e nível de carreira mínimo. A especialidade (uma
	 * categoria do mercado) faz as lojas da empresa venderem mais desses produtos.
	 */
	public record Firms(long price, int minCareerLevel, double specialtyBonus, int customerBonus, double withdrawFee,
			int maxMembers) {
		static final Firms DEFAULT = new Firms(50000, 8, 0.15, 1, 0.05, 10);
		static final Codec<Firms> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.LONG.optionalFieldOf("price", DEFAULT.price).forGetter(Firms::price),
				Codec.intRange(0, 1000).optionalFieldOf("min_career_level", DEFAULT.minCareerLevel).forGetter(Firms::minCareerLevel),
				Codec.doubleRange(0, 5).optionalFieldOf("specialty_bonus", DEFAULT.specialtyBonus).forGetter(Firms::specialtyBonus),
				Codec.intRange(0, 20).optionalFieldOf("customer_bonus", DEFAULT.customerBonus).forGetter(Firms::customerBonus),
				Codec.doubleRange(0, 1).optionalFieldOf("withdraw_fee", DEFAULT.withdrawFee).forGetter(Firms::withdrawFee),
				Codec.intRange(1, 100).optionalFieldOf("max_members", DEFAULT.maxMembers).forGetter(Firms::maxMembers)
		).apply(i, Firms::new));
	}

	public record Values(Bank bank, Market market, Contracts contracts, Shops shops, News news,
			FixedIncome fixedIncome, Insurance insurance, Licenses licenses, Land land, Firms firms) {
		static final Values DEFAULT = new Values(Bank.DEFAULT, Market.DEFAULT, Contracts.DEFAULT, Shops.DEFAULT, News.DEFAULT,
				FixedIncome.DEFAULT, Insurance.DEFAULT, Licenses.DEFAULT, Land.DEFAULT, Firms.DEFAULT);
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
				Firms.CODEC.optionalFieldOf("companies", Firms.DEFAULT).forGetter(Values::firms)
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
