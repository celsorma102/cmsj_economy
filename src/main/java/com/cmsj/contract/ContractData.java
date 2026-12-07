package com.cmsj.contract;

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
 * Contratos e reputação, salvos em {@code <mundo>/data/cmsj_economy/contracts.dat}.
 * O quadro de contratos é do mundo; contratos aceitos e reputação são de cada jogador.
 */
public class ContractData extends SavedData {
	/** Um pedido de entrega. No quadro, {@code hoursLeft} é quanto tempo ele fica disponível; aceito, é o prazo. */
	public static final class Contract {
		static final Codec<Contract> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.fieldOf("id").forGetter(c -> c.id),
				Codec.STRING.fieldOf("item").forGetter(c -> c.itemId),
				Codec.INT.fieldOf("quantity").forGetter(c -> c.quantity),
				Codec.INT.fieldOf("delivered").forGetter(c -> c.delivered),
				Codec.LONG.fieldOf("reward").forGetter(c -> c.reward),
				Codec.INT.fieldOf("hours_left").forGetter(c -> c.hoursLeft),
				Codec.INT.fieldOf("deadline").forGetter(c -> c.deadlineHours),
				Codec.INT.fieldOf("tier").forGetter(c -> c.tier),
				Codec.STRING.fieldOf("giver").forGetter(c -> c.giver),
				Codec.BOOL.fieldOf("urgent").forGetter(c -> c.urgent),
				Codec.BOOL.optionalFieldOf("warned", false).forGetter(c -> c.warned),
				Codec.BOOL.optionalFieldOf("caravan", false).forGetter(c -> c.caravan)
		).apply(i, Contract::new));

		public final int id;
		public final String itemId;
		public final int quantity;
		public int delivered;
		public final long reward;
		public int hoursLeft;
		/** Prazo, em horas, que o contrato dá depois de aceito. */
		public final int deadlineHours;
		/** Dificuldade de 1 a 5. */
		public final int tier;
		public final String giver;
		public final boolean urgent;
		/** Já avisou que o prazo está acabando. */
		public boolean warned;
		/** Pedido grande de caravana (carreira nível 10+). */
		public final boolean caravan;

		public Contract(int id, String itemId, int quantity, int delivered, long reward, int hoursLeft,
				int deadlineHours, int tier, String giver, boolean urgent, boolean warned, boolean caravan) {
			this.id = id;
			this.itemId = itemId;
			this.quantity = quantity;
			this.delivered = delivered;
			this.reward = reward;
			this.hoursLeft = hoursLeft;
			this.deadlineHours = deadlineHours;
			this.tier = tier;
			this.giver = giver;
			this.urgent = urgent;
			this.warned = warned;
			this.caravan = caravan;
		}

		public int remaining() {
			return Math.max(0, quantity - delivered);
		}
	}

	private static final Codec<UUID> UUID_KEY = UUIDUtil.STRING_CODEC;

	private static final Codec<ContractData> CODEC = RecordCodecBuilder.create(i -> i.group(
			Contract.CODEC.listOf().fieldOf("board").forGetter(d -> d.board),
			Codec.unboundedMap(UUID_KEY, Contract.CODEC.listOf()).fieldOf("active").forGetter(d -> d.active),
			Codec.unboundedMap(UUID_KEY, Codec.INT).fieldOf("reputation").forGetter(d -> d.reputation),
			Codec.unboundedMap(UUID_KEY, Codec.INT).fieldOf("completed").forGetter(d -> d.completed),
			Codec.INT.fieldOf("next_id").forGetter(d -> d.nextId),
			Codec.BOOL.fieldOf("initialized").forGetter(d -> d.initialized)
	).apply(i, ContractData::new));

	public static final SavedDataType<ContractData> TYPE = new SavedDataType<>(
			CMSJ_economy.id("contracts"),
			ContractData::new,
			CODEC,
			null
	);

	public final List<Contract> board;
	public final Map<UUID, List<Contract>> active;
	public final Map<UUID, Integer> reputation;
	public final Map<UUID, Integer> completed;
	public int nextId;
	public boolean initialized;

	public ContractData() {
		this(List.of(), Map.of(), Map.of(), Map.of(), 1, false);
	}

	private ContractData(List<Contract> board, Map<UUID, List<Contract>> active, Map<UUID, Integer> reputation,
			Map<UUID, Integer> completed, int nextId, boolean initialized) {
		this.board = new ArrayList<>(board);
		this.active = new HashMap<>();
		active.forEach((uuid, list) -> this.active.put(uuid, new ArrayList<>(list)));
		this.reputation = new HashMap<>(reputation);
		this.completed = new HashMap<>(completed);
		this.nextId = nextId;
		this.initialized = initialized;
	}

	public List<Contract> activeOf(UUID player) {
		return active.computeIfAbsent(player, k -> new ArrayList<>());
	}

	public int reputationOf(UUID player) {
		return reputation.getOrDefault(player, 0);
	}

	public void markDirty() {
		setDirty();
	}
}
