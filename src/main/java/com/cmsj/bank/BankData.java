package com.cmsj.bank;

import com.cmsj.CMSJ_economy;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Banco e bolsa, salvos em {@code <mundo>/data/cmsj_economy/bank.dat}: conta corrente, empréstimos,
 * empresas da bolsa e as ações de cada jogador. O dinheiro "no bolso" continua em {@code wallet.dat}.
 */
public class BankData extends SavedData {
	public static final int HISTORY_SIZE = 48;

	/** Empréstimo com juros compostos por hora. {@code debt} em centavos (com frações). */
	public static final class Loan {
		static final Codec<Loan> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.fieldOf("id").forGetter(l -> l.id),
				Codec.LONG.fieldOf("principal").forGetter(l -> l.principal),
				Codec.DOUBLE.fieldOf("debt").forGetter(l -> l.debt),
				Codec.INT.fieldOf("hours_left").forGetter(l -> l.hoursLeft),
				Codec.INT.optionalFieldOf("overdue_hours", 0).forGetter(l -> l.overdueHours)
		).apply(i, Loan::new));

		public final int id;
		public final long principal;
		public double debt;
		/** Horas até vencer (pode ficar negativo depois do vencimento). */
		public int hoursLeft;
		/** Horas em atraso (0 = em dia). */
		public int overdueHours;

		public Loan(int id, long principal, double debt, int hoursLeft, int overdueHours) {
			this.id = id;
			this.principal = principal;
			this.debt = debt;
			this.hoursLeft = hoursLeft;
			this.overdueHours = overdueHours;
		}

		public long debtCents() {
			return (long) Math.ceil(debt);
		}
	}

	/**
	 * Empresa fictícia da bolsa. O preço é {@code exp(logFund + dev)}: {@code logFund} é o valor
	 * "fundamental", que cresce (ou encolhe) devagar; {@code dev} é o humor do mercado, que volta ao
	 * normal com o tempo.
	 */
	public static final class Company {
		static final Codec<Company> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.fieldOf("id").forGetter(c -> c.id),
				Codec.STRING.fieldOf("name").forGetter(c -> c.name),
				Codec.STRING.fieldOf("ticker").forGetter(c -> c.ticker),
				Codec.STRING.fieldOf("category").forGetter(c -> c.category),
				Codec.DOUBLE.fieldOf("log_fund").forGetter(c -> c.logFund),
				Codec.DOUBLE.fieldOf("dev").forGetter(c -> c.dev),
				Codec.DOUBLE.fieldOf("drift").forGetter(c -> c.drift),
				Codec.DOUBLE.fieldOf("beta").forGetter(c -> c.beta),
				Codec.DOUBLE.fieldOf("sigma").forGetter(c -> c.sigma),
				Codec.FLOAT.listOf().fieldOf("history").forGetter(c -> c.history),
				Codec.DOUBLE.optionalFieldOf("dividend_yield", -1.0).forGetter(c -> c.dividendYield)
		).apply(i, Company::new));

		public final int id;
		public final String name;
		public final String ticker;
		/** Nome da {@link com.cmsj.market.MarketCategory}. */
		public final String category;
		public double logFund;
		public double dev;
		/** Crescimento do valor fundamental por hora. */
		public final double drift;
		/** Quanto a ação reage ao setor e aos eventos do mercado. */
		public final double beta;
		/** Oscilação própria por hora. */
		public final double sigma;
		/** Preço (centavos) nas últimas 48 horas. */
		public final List<Float> history;
		/** Dividendo pago por dia, como fração do preço da ação (0 = não paga). -1 = ainda não sorteado. */
		public double dividendYield;

		public Company(int id, String name, String ticker, String category, double logFund, double dev, double drift,
				double beta, double sigma, List<Float> history, double dividendYield) {
			this.id = id;
			this.name = name;
			this.ticker = ticker;
			this.category = category;
			this.logFund = logFund;
			this.dev = dev;
			this.drift = drift;
			this.beta = beta;
			this.sigma = sigma;
			this.history = new ArrayList<>(history);
			this.dividendYield = dividendYield;
		}

		/** Preço atual por ação, em centavos. */
		public double price() {
			return Math.max(10, Math.exp(logFund + dev));
		}

		public void record() {
			history.add((float) price());
			while (history.size() > HISTORY_SIZE) {
				history.removeFirst();
			}
		}
	}

	/** Ações de uma empresa na carteira. {@code cost}: quanto foi pago no total (centavos), para o preço médio. */
	public static final class Holding {
		static final Codec<Holding> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.LONG.fieldOf("shares").forGetter(h -> h.shares),
				Codec.LONG.fieldOf("cost").forGetter(h -> h.cost)
		).apply(i, Holding::new));

		public long shares;
		public long cost;

		public Holding(long shares, long cost) {
			this.shares = shares;
			this.cost = cost;
		}
	}

	/** Aplicação de renda fixa: rende {@code payout} ao fim do prazo (as horas só correm com o dono online). */
	public static final class Investment {
		static final Codec<Investment> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.fieldOf("id").forGetter(v -> v.id),
				Codec.LONG.fieldOf("principal").forGetter(v -> v.principal),
				Codec.LONG.fieldOf("payout").forGetter(v -> v.payout),
				Codec.INT.fieldOf("hours_left").forGetter(v -> v.hoursLeft),
				Codec.INT.fieldOf("total_hours").forGetter(v -> v.totalHours)
		).apply(i, Investment::new));

		public final int id;
		public final long principal;
		public final long payout;
		public int hoursLeft;
		public final int totalHours;

		public Investment(int id, long principal, long payout, int hoursLeft, int totalHours) {
			this.id = id;
			this.principal = principal;
			this.payout = payout;
			this.hoursLeft = hoursLeft;
			this.totalHours = totalHours;
		}
	}

	/** Seguro de vida: índice do plano no {@code settings.json} e horas (online) até a próxima cobrança. */
	public static final class Policy {
		static final Codec<Policy> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.fieldOf("plan").forGetter(p -> p.plan),
				Codec.INT.fieldOf("hours_to_bill").forGetter(p -> p.hoursToBill)
		).apply(i, Policy::new));

		public int plan;
		public int hoursToBill;

		public Policy(int plan, int hoursToBill) {
			this.plan = plan;
			this.hoursToBill = hoursToBill;
		}
	}

	private static final Codec<Map<String, Holding>> HOLDINGS = Codec.unboundedMap(Codec.STRING, Holding.CODEC);

	private static final Codec<BankData> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.unboundedMap(UUIDUtil.STRING_CODEC, Codec.LONG).fieldOf("accounts").forGetter(d -> d.accounts),
			Codec.unboundedMap(UUIDUtil.STRING_CODEC, Loan.CODEC.listOf()).fieldOf("loans").forGetter(d -> d.loans),
			Company.CODEC.listOf().fieldOf("companies").forGetter(d -> d.companies),
			Codec.unboundedMap(UUIDUtil.STRING_CODEC, HOLDINGS).fieldOf("holdings").forGetter(d -> d.holdings),
			Codec.unboundedMap(Codec.STRING, Codec.DOUBLE).optionalFieldOf("last_sector", Map.of()).forGetter(d -> d.lastSector),
			Codec.unboundedMap(Codec.STRING, Codec.DOUBLE).optionalFieldOf("last_event", Map.of()).forGetter(d -> d.lastEvent),
			Codec.INT.fieldOf("next_id").forGetter(d -> d.nextId),
			Codec.BOOL.fieldOf("initialized").forGetter(d -> d.initialized),
			Codec.unboundedMap(UUIDUtil.STRING_CODEC, Codec.LONG).optionalFieldOf("dividends", Map.of()).forGetter(d -> d.dividends),
			Codec.unboundedMap(UUIDUtil.STRING_CODEC, Codec.LONG).optionalFieldOf("last_dividend", Map.of()).forGetter(d -> d.lastDividend),
			Codec.unboundedMap(UUIDUtil.STRING_CODEC, Investment.CODEC.listOf()).optionalFieldOf("investments", Map.of()).forGetter(d -> d.investments),
			Codec.unboundedMap(UUIDUtil.STRING_CODEC, Policy.CODEC).optionalFieldOf("insurance", Map.of()).forGetter(d -> d.insurance),
			Codec.unboundedMap(UUIDUtil.STRING_CODEC, Codec.unboundedMap(Codec.STRING, Codec.INT)).optionalFieldOf("licenses", Map.of()).forGetter(d -> d.licenses)
		).apply(i, BankData::new));

	public static final SavedDataType<BankData> TYPE = new SavedDataType<>(
			CMSJ_economy.id("bank"),
			BankData::new,
			CODEC,
			null
	);

	/** Conta corrente (centavos). */
	public final Map<UUID, Long> accounts;
	public final Map<UUID, List<Loan>> loans;
	public final List<Company> companies;
	/** Jogador → (id da empresa como texto → ações). */
	public final Map<UUID, Map<String, Holding>> holdings;
	/** Humor de cada setor na hora anterior, para medir a variação. */
	public final Map<String, Double> lastSector;
	/** Efeito de eventos (log) por categoria na hora anterior. */
	public final Map<String, Double> lastEvent;
	public int nextId;
	public boolean initialized;
	/** Total de dividendos já recebidos por jogador (centavos). */
	public final Map<UUID, Long> dividends;
	/** Dividendos recebidos no último pagamento. */
	public final Map<UUID, Long> lastDividend;
	/** Aplicações de renda fixa de cada jogador. */
	public final Map<UUID, List<Investment>> investments;
	/** Seguro de vida ativo de cada jogador. */
	public final Map<UUID, Policy> insurance;
	/** Licenças de cada jogador: nome da categoria → horas (online) restantes. */
	public final Map<UUID, Map<String, Integer>> licenses;

	public BankData() {
		this(Map.of(), Map.of(), List.of(), Map.of(), Map.of(), Map.of(), 1, false, Map.of(), Map.of(), Map.of(), Map.of(), Map.of());
	}

	private BankData(Map<UUID, Long> accounts, Map<UUID, List<Loan>> loans, List<Company> companies,
			Map<UUID, Map<String, Holding>> holdings, Map<String, Double> lastSector, Map<String, Double> lastEvent,
			int nextId, boolean initialized, Map<UUID, Long> dividends, Map<UUID, Long> lastDividend,
			Map<UUID, List<Investment>> investments, Map<UUID, Policy> insurance, Map<UUID, Map<String, Integer>> licenses) {
		this.accounts = new HashMap<>(accounts);
		this.loans = new HashMap<>();
		loans.forEach((k, v) -> this.loans.put(k, new ArrayList<>(v)));
		this.companies = new ArrayList<>(companies);
		this.holdings = new HashMap<>();
		holdings.forEach((k, v) -> this.holdings.put(k, new HashMap<>(v)));
		this.lastSector = new HashMap<>(lastSector);
		this.lastEvent = new HashMap<>(lastEvent);
		this.nextId = nextId;
		this.initialized = initialized;
		this.dividends = new HashMap<>(dividends);
		this.lastDividend = new HashMap<>(lastDividend);
		this.investments = new HashMap<>();
		investments.forEach((k, v) -> this.investments.put(k, new ArrayList<>(v)));
		this.insurance = new HashMap<>(insurance);
		this.licenses = new HashMap<>();
		licenses.forEach((k, v) -> this.licenses.put(k, new HashMap<>(v)));
	}

	public List<Investment> investmentsOf(UUID player) {
		return investments.computeIfAbsent(player, k -> new ArrayList<>());
	}

	public Map<String, Integer> licensesOf(UUID player) {
		return licenses.computeIfAbsent(player, k -> new HashMap<>());
	}

	public long account(UUID player) {
		return accounts.getOrDefault(player, 0L);
	}

	public List<Loan> loansOf(UUID player) {
		return loans.computeIfAbsent(player, k -> new ArrayList<>());
	}

	public Map<String, Holding> holdingsOf(UUID player) {
		return holdings.computeIfAbsent(player, k -> new HashMap<>());
	}

	public Company company(int id) {
		for (Company c : companies) {
			if (c.id == id) {
				return c;
			}
		}
		return null;
	}

	public void markDirty() {
		setDirty();
	}
}
