package com.cmsj.firm;

import com.cmsj.CMSJ_economy;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Empresas de jogadores, salvas em {@code <mundo>/data/cmsj_economy/companies.dat}. (No código se chamam
 * "Firm" para não confundir com as empresas da bolsa.)
 */
public class FirmData extends SavedData {

	public static final int OWNER = 0;
	public static final int MANAGER = 1;
	public static final int EMPLOYEE = 2;
	/** Segundo dono (COO): tudo que o CEO faz, menos fechar a empresa e trocar o COO. */
	public static final int COO = 3;

	/** CEO ou COO. */
	public static boolean isOwner(int role) {
		return role == OWNER || role == COO;
	}

	/** CEO, COO ou gerente. */
	public static boolean isBoss(int role) {
		return isOwner(role) || role == MANAGER;
	}

	/** Hierarquia: menor manda em maior (CEO 0, COO 1, gerente 2, funcionário 3). */
	public static int rank(int role) {
		return switch (role) {
			case OWNER -> 0;
			case COO -> 1;
			case MANAGER -> 2;
			case EMPLOYEE -> 3;
			default -> 99;
		};
	}

	public static final class Member {
		static final Codec<Member> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.fieldOf("name").forGetter(m -> m.name),
				Codec.INT.fieldOf("role").forGetter(m -> m.role)
		).apply(i, Member::new));

		public String name;
		/** {@link #OWNER} (CEO), {@link #COO}, {@link #MANAGER} ou {@link #EMPLOYEE}. */
		public int role;

		public Member(String name, int role) {
			this.name = name;
			this.role = role;
		}
	}

	/** Ações da empresa na mão de um jogador; {@code cost}: quanto pagou no total (preço médio). */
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

	/** Fase 2: salários, empréstimo e capital aberto. */
	public static final class Finance {
		static final Codec<Finance> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.LONG.optionalFieldOf("salary_manager", 0L).forGetter(f -> f.salaryManager),
				Codec.LONG.optionalFieldOf("salary_employee", 0L).forGetter(f -> f.salaryEmployee),
				Codec.unboundedMap(UUIDUtil.STRING_CODEC, Codec.LONG).optionalFieldOf("owed_salary", Map.of()).forGetter(f -> f.owedSalary),
				Codec.LONG.optionalFieldOf("loan_debt", 0L).forGetter(f -> f.loanDebt),
				Codec.INT.optionalFieldOf("loan_days_left", 0).forGetter(f -> f.loanDaysLeft),
				Codec.INT.optionalFieldOf("loan_overdue", 0).forGetter(f -> f.loanOverdue),
				Codec.BOOL.optionalFieldOf("listed", false).forGetter(f -> f.listed),
				Codec.LONG.optionalFieldOf("float_shares", 0L).forGetter(f -> f.floatShares),
				Codec.unboundedMap(UUIDUtil.STRING_CODEC, Holding.CODEC).optionalFieldOf("shareholders", Map.of()).forGetter(f -> f.shareholders),
				Codec.INT.optionalFieldOf("payout", 0).forGetter(f -> f.payout),
				Codec.FLOAT.listOf().optionalFieldOf("price_history", List.of()).forGetter(f -> f.priceHistory),
				Codec.LONG.optionalFieldOf("dividends_paid", 0L).forGetter(f -> f.dividendsPaid),
				Codec.LONG.optionalFieldOf("last_day_revenue", 0L).forGetter(f -> f.lastDayRevenue),
				Codec.INT.optionalFieldOf("level", 1).forGetter(f -> f.level),
				Codec.LONG.optionalFieldOf("npc_shares", 0L).forGetter(f -> f.npcShares),
				Codec.LONG.optionalFieldOf("last_npc_trade", 0L).forGetter(f -> f.lastNpcTrade)
		).apply(i, Finance::new));

		/** Salário diário de cada gerente e funcionário (o dono não recebe: ele saca). */
		public long salaryManager;
		public long salaryEmployee;
		/** Salário que o caixa não conseguiu pagar (é pago primeiro no dia seguinte). */
		public final Map<UUID, Long> owedSalary;
		public long loanDebt;
		public int loanDaysLeft;
		public int loanOverdue;
		/** Capital aberto: ações à venda na bolsa. */
		public boolean listed;
		/** Ações oferecidas ao público (o resto, de um total fixo, fica com a empresa). */
		public long floatShares;
		public final Map<UUID, Holding> shareholders;
		/** Parte do faturamento do dia paga como dividendo (%). */
		public int payout;
		/** Preço da ação nas últimas 48 horas (centavos). */
		public final List<Float> priceHistory;
		public long dividendsPaid;
		/** Faturamento do último dia fechado (base dos dividendos). */
		public long lastDayRevenue;
		/** Nível da empresa (marcos, ver FirmLevels). */
		public int level;
		/** Ações nas mãos de investidores NPC. */
		public long npcShares;
		/** O que os NPCs negociaram na última hora (positivo: compraram; negativo: venderam). */
		public long lastNpcTrade;

		public Finance() {
			this(0, 0, Map.of(), 0, 0, 0, false, 0, Map.of(), 0, List.of(), 0, 0, 1, 0, 0);
		}

		private Finance(long salaryManager, long salaryEmployee, Map<UUID, Long> owedSalary, long loanDebt, int loanDaysLeft,
				int loanOverdue, boolean listed, long floatShares, Map<UUID, Holding> shareholders, int payout,
				List<Float> priceHistory, long dividendsPaid, long lastDayRevenue, int level, long npcShares, long lastNpcTrade) {
			this.level = level;
			this.npcShares = npcShares;
			this.lastNpcTrade = lastNpcTrade;
			this.salaryManager = salaryManager;
			this.salaryEmployee = salaryEmployee;
			this.owedSalary = new java.util.HashMap<>(owedSalary);
			this.loanDebt = loanDebt;
			this.loanDaysLeft = loanDaysLeft;
			this.loanOverdue = loanOverdue;
			this.listed = listed;
			this.floatShares = floatShares;
			this.shareholders = new LinkedHashMap<>(shareholders);
			this.payout = payout;
			this.priceHistory = new ArrayList<>(priceHistory);
			this.dividendsPaid = dividendsPaid;
			this.lastDayRevenue = lastDayRevenue;
		}

		public long salaryFor(int role) {
			return role == MANAGER ? salaryManager : role == EMPLOYEE ? salaryEmployee : 0;
		}

		/** Ações já vendidas ao público (jogadores e investidores NPC). */
		public long soldShares() {
			long sum = npcShares;
			for (Holding h : shareholders.values()) {
				sum += h.shares;
			}
			return sum;
		}
	}

	public static final class Firm {
		static final Codec<Firm> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.fieldOf("id").forGetter(f -> f.id),
				Codec.STRING.fieldOf("name").forGetter(f -> f.name),
				Codec.STRING.fieldOf("ticker").forGetter(f -> f.ticker),
				Codec.STRING.fieldOf("specialty").forGetter(f -> f.specialty),
				Codec.LONG.optionalFieldOf("cash", 0L).forGetter(f -> f.cash),
				Codec.unboundedMap(UUIDUtil.STRING_CODEC, Member.CODEC).fieldOf("members").forGetter(f -> f.members),
				Codec.unboundedMap(UUIDUtil.STRING_CODEC, Codec.STRING).optionalFieldOf("invites", Map.of()).forGetter(f -> f.invites),
				Codec.LONG.optionalFieldOf("revenue_total", 0L).forGetter(f -> f.revenueTotal),
				Codec.LONG.listOf().optionalFieldOf("history", List.of()).forGetter(f -> f.history),
				Codec.LONG.optionalFieldOf("pending_revenue", 0L).forGetter(f -> f.pendingRevenue),
				Codec.LONG.optionalFieldOf("created_at", 0L).forGetter(f -> f.createdAt),
				Codec.INT.optionalFieldOf("hours_to_tax", 24).forGetter(f -> f.hoursToTax),
				Codec.LONG.optionalFieldOf("land_owed", 0L).forGetter(f -> f.landOwed),
				Codec.INT.optionalFieldOf("land_overdue", 0).forGetter(f -> f.landOverdue),
				Codec.STRING.optionalFieldOf("sub_specialty", "").forGetter(f -> f.subSpecialty),
				Finance.CODEC.optionalFieldOf("finance").forGetter(f -> java.util.Optional.of(f.finance))
		).apply(i, Firm::new));

		public final int id;
		public String name;
		public String ticker;
		/** Categoria do mercado ({@code MarketCategory.name()}) em que a empresa é especialista. */
		public String specialty;
		/** Sub-área: segunda categoria, com bônus menor ("" = nenhuma). */
		public String subSpecialty;
		public final Finance finance;
		/** Caixa da empresa, em centavos. */
		public long cash;
		/** Membros (o dono incluído), na ordem em que entraram. */
		public final Map<UUID, Member> members;
		/** Convites pendentes (UUID → nome). */
		public final Map<UUID, String> invites;
		public long revenueTotal;
		/** Faturamento de cada uma das últimas 24 horas (o mais novo no fim). */
		public final List<Long> history;
		/** Faturamento da hora que ainda não fechou. */
		public long pendingRevenue;
		public final long createdAt;
		/** IPTU dos terrenos da empresa: horas (com algum membro online) até a próxima cobrança. */
		public int hoursToTax;
		public long landOwed;
		public int landOverdue;

		public Firm(int id, String name, String ticker, String specialty, long cash, Map<UUID, Member> members,
				Map<UUID, String> invites, long revenueTotal, List<Long> history, long pendingRevenue, long createdAt,
				int hoursToTax, long landOwed, int landOverdue, String subSpecialty) {
			this(id, name, ticker, specialty, cash, members, invites, revenueTotal, history, pendingRevenue, createdAt,
					hoursToTax, landOwed, landOverdue, subSpecialty, java.util.Optional.empty());
		}

		private Firm(int id, String name, String ticker, String specialty, long cash, Map<UUID, Member> members,
				Map<UUID, String> invites, long revenueTotal, List<Long> history, long pendingRevenue, long createdAt,
				int hoursToTax, long landOwed, int landOverdue, String subSpecialty, java.util.Optional<Finance> finance) {
			this.finance = finance.orElseGet(Finance::new);
			this.id = id;
			this.subSpecialty = subSpecialty;
			this.name = name;
			this.ticker = ticker;
			this.specialty = specialty;
			this.cash = cash;
			this.members = new LinkedHashMap<>(members);
			this.invites = new LinkedHashMap<>(invites);
			this.revenueTotal = revenueTotal;
			this.history = new ArrayList<>(history);
			this.pendingRevenue = pendingRevenue;
			this.createdAt = createdAt;
			this.hoursToTax = hoursToTax;
			this.landOwed = landOwed;
			this.landOverdue = landOverdue;
		}

		public UUID owner() {
			for (var e : members.entrySet()) {
				if (e.getValue().role == OWNER) {
					return e.getKey();
				}
			}
			return null;
		}

		public int roleOf(UUID player) {
			Member m = members.get(player);
			return m == null ? -1 : m.role;
		}

		/** Faturamento das últimas 24 horas (incluindo a hora atual). */
		public long revenueToday() {
			return history.stream().mapToLong(Long::longValue).sum() + pendingRevenue;
		}
	}

	private static final Codec<FirmData> CODEC = RecordCodecBuilder.create(i -> i.group(
			Firm.CODEC.listOf().optionalFieldOf("companies", List.of()).forGetter(d -> new ArrayList<>(d.firms.values())),
			Codec.INT.optionalFieldOf("next_id", 1).forGetter(d -> d.nextId)
	).apply(i, FirmData::new));

	public static final SavedDataType<FirmData> TYPE = new SavedDataType<>(
			CMSJ_economy.id("companies"),
			FirmData::new,
			CODEC,
			null
	);

	/** id → empresa. */
	public final Map<Integer, Firm> firms = new LinkedHashMap<>();
	public int nextId;

	public FirmData() {
		this(List.of(), 1);
	}

	private FirmData(List<Firm> firms, int nextId) {
		for (Firm firm : firms) {
			this.firms.put(firm.id, firm);
		}
		this.nextId = nextId;
	}

	public Firm get(int id) {
		return id < 0 ? null : firms.get(id);
	}

	/** Empresa em que o jogador é membro (ou dono), ou null. */
	public Firm of(UUID player) {
		for (Firm firm : firms.values()) {
			if (firm.members.containsKey(player)) {
				return firm;
			}
		}
		return null;
	}

	public void markDirty() {
		setDirty();
	}
}
