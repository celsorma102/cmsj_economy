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

	public static final class Member {
		static final Codec<Member> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.fieldOf("name").forGetter(m -> m.name),
				Codec.INT.fieldOf("role").forGetter(m -> m.role)
		).apply(i, Member::new));

		public String name;
		/** {@link #OWNER}, {@link #MANAGER} ou {@link #EMPLOYEE}. */
		public int role;

		public Member(String name, int role) {
			this.name = name;
			this.role = role;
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
				Codec.INT.optionalFieldOf("land_overdue", 0).forGetter(f -> f.landOverdue)
		).apply(i, Firm::new));

		public final int id;
		public String name;
		public String ticker;
		/** Categoria do mercado ({@code MarketCategory.name()}) em que a empresa é especialista. */
		public String specialty;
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
				int hoursToTax, long landOwed, int landOverdue) {
			this.id = id;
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
