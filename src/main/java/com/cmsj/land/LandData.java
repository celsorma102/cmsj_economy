package com.cmsj.land;

import com.cmsj.CMSJ_economy;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Terrenos comprados, salvos em {@code <mundo>/data/cmsj_economy/land.dat}. */
public class LandData extends SavedData {

	/** Um chunk comprado (toda a altura). */
	public static final class Plot {
		static final Codec<Plot> CODEC = RecordCodecBuilder.create(i -> i.group(
				UUIDUtil.STRING_CODEC.fieldOf("owner").forGetter(p -> p.owner),
				Codec.STRING.optionalFieldOf("owner_name", "?").forGetter(p -> p.ownerName),
				Codec.STRING.fieldOf("dimension").forGetter(p -> p.dimension),
				Codec.INT.fieldOf("x").forGetter(p -> p.x),
				Codec.INT.fieldOf("z").forGetter(p -> p.z),
				Codec.LONG.optionalFieldOf("paid", 0L).forGetter(p -> p.paid),
				Codec.LONG.optionalFieldOf("bought_at", 0L).forGetter(p -> p.boughtAt),
				Codec.INT.optionalFieldOf("company", -1).forGetter(p -> p.company)
		).apply(i, Plot::new));

		public final UUID owner;
		public String ownerName;
		public final String dimension;
		public final int x;
		public final int z;
		/** Quanto foi pago (a venda devolve uma parte disso). */
		public final long paid;
		/** Hora do mercado da compra (o mais novo é o primeiro a ser perdido por IPTU atrasado). */
		public final long boughtAt;
		/** Empresa (de jogador) a que o terreno está vinculado, ou -1. */
		public int company;

		private Plot(UUID owner, String ownerName, String dimension, int x, int z, long paid, long boughtAt, int company) {
			this(owner, ownerName, dimension, x, z, paid, boughtAt);
			this.company = company;
		}

		public Plot(UUID owner, String ownerName, String dimension, int x, int z, long paid, long boughtAt) {
			this.company = -1;
			this.owner = owner;
			this.ownerName = ownerName;
			this.dimension = dimension;
			this.x = x;
			this.z = z;
			this.paid = paid;
			this.boughtAt = boughtAt;
		}

		public String key() {
			return LandData.key(dimension, x, z);
		}
	}

	/** Melhoria comprada para uma propriedade (terrenos encostados), presa a um dos terrenos dela. Ver {@link LandUpgrades}. */
	public static final class Upgrade {
		static final Codec<Upgrade> CODEC = RecordCodecBuilder.create(i -> i.group(
				UUIDUtil.STRING_CODEC.fieldOf("owner").forGetter(u -> u.owner),
				Codec.STRING.fieldOf("dimension").forGetter(u -> u.dimension),
				Codec.INT.fieldOf("x").forGetter(u -> u.x),
				Codec.INT.fieldOf("z").forGetter(u -> u.z),
				Codec.STRING.fieldOf("type").forGetter(u -> u.type),
				Codec.LONG.optionalFieldOf("paid", 0L).forGetter(u -> u.paid),
				Codec.BOOL.optionalFieldOf("enabled", true).forGetter(u -> u.enabled),
				Codec.STRING.optionalFieldOf("text", "").forGetter(u -> u.text),
				Codec.DOUBLE.listOf().optionalFieldOf("point", List.of()).forGetter(u -> u.placed
						? List.of(u.px, u.py, u.pz, (double) u.yaw) : List.of())
		).apply(i, Upgrade::load));

		public final UUID owner;
		public final String dimension;
		/** Terreno âncora. */
		public int x;
		public int z;
		public final String type;
		public final long paid;
		public boolean enabled = true;
		/** Boas-vindas: a mensagem. */
		public String text = "";
		/** Ponto de viagem: onde se chega. */
		public boolean placed;
		public double px;
		public double py;
		public double pz;
		public float yaw;

		public Upgrade(UUID owner, String dimension, int x, int z, String type, long paid) {
			this.owner = owner;
			this.dimension = dimension;
			this.x = x;
			this.z = z;
			this.type = type;
			this.paid = paid;
		}

		private static Upgrade load(UUID owner, String dimension, int x, int z, String type, long paid, boolean enabled,
				String text, List<Double> point) {
			Upgrade up = new Upgrade(owner, dimension, x, z, type, paid);
			up.enabled = enabled;
			up.text = text;
			if (point.size() == 4) {
				up.placed = true;
				up.px = point.get(0);
				up.py = point.get(1);
				up.pz = point.get(2);
				up.yaw = point.get(3).floatValue();
			}
			return up;
		}

		boolean at(Plot plot) {
			return plot.x == x && plot.z == z && plot.dimension.equals(dimension) && plot.owner.equals(owner);
		}
	}

	/** Dados de quem tem terreno: IPTU e amigos. */
	public static final class Owner {
		static final Codec<Owner> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.LONG.optionalFieldOf("owed", 0L).forGetter(o -> o.owed),
				Codec.INT.optionalFieldOf("overdue_days", 0).forGetter(o -> o.overdueDays),
				Codec.INT.optionalFieldOf("hours_to_tax", 24).forGetter(o -> o.hoursToTax),
				Codec.unboundedMap(UUIDUtil.STRING_CODEC, Codec.STRING).optionalFieldOf("trusted", Map.of()).forGetter(o -> o.trusted)
		).apply(i, Owner::new));

		/** IPTU que não deu para cobrar. */
		public long owed;
		/** Cobranças seguidas que falharam. */
		public int overdueDays;
		/** Horas online até a próxima cobrança. */
		public int hoursToTax;
		/** Amigos que podem construir em todos os terrenos do dono (UUID → nome). */
		public final Map<UUID, String> trusted;

		public Owner(long owed, int overdueDays, int hoursToTax, Map<UUID, String> trusted) {
			this.owed = owed;
			this.overdueDays = overdueDays;
			this.hoursToTax = hoursToTax;
			this.trusted = new LinkedHashMap<>(trusted);
		}
	}

	private static final Codec<LandData> CODEC = RecordCodecBuilder.create(i -> i.group(
			Plot.CODEC.listOf().optionalFieldOf("plots", List.of()).forGetter(d -> new ArrayList<>(d.plots.values())),
			Codec.unboundedMap(UUIDUtil.STRING_CODEC, Owner.CODEC).optionalFieldOf("owners", Map.of()).forGetter(d -> d.owners),
			UUIDUtil.STRING_CODEC.listOf().optionalFieldOf("show_borders", List.of()).forGetter(d -> List.copyOf(d.showBorders)),
			Upgrade.CODEC.listOf().optionalFieldOf("upgrades", List.of()).forGetter(d -> d.upgrades)
	).apply(i, LandData::new));

	public static final SavedDataType<LandData> TYPE = new SavedDataType<>(
			CMSJ_economy.id("land"),
			LandData::new,
			CODEC,
			null
	);

	/** "dimensão|x|z" → terreno. */
	final Map<String, Plot> plots = new LinkedHashMap<>();
	final Map<UUID, Owner> owners;
	/** Jogadores que ligaram a borda de partículas (desligada por padrão). */
	public final java.util.Set<UUID> showBorders;

	/** Melhorias das propriedades. */
	final List<Upgrade> upgrades;
	/** "terreno|tipo" → melhoria ligada; refeito depois de qualquer mudança. */
	transient Map<String, Upgrade> activeCache;

	public LandData() {
		this(List.of(), Map.of(), List.of(), List.of());
	}

	private LandData(List<Plot> plots, Map<UUID, Owner> owners, List<UUID> showBorders, List<Upgrade> upgrades) {
		this.upgrades = new ArrayList<>(upgrades);
		this.showBorders = new java.util.HashSet<>(showBorders);
		for (Plot plot : plots) {
			this.plots.put(plot.key(), plot);
		}
		this.owners = new HashMap<>(owners);
	}

	static String key(String dimension, int x, int z) {
		return dimension + "|" + x + "|" + z;
	}

	public Plot at(String dimension, int x, int z) {
		return plots.get(key(dimension, x, z));
	}

	public List<Plot> plotsOf(UUID owner) {
		List<Plot> list = new ArrayList<>();
		for (Plot plot : plots.values()) {
			if (plot.owner.equals(owner)) {
				list.add(plot);
			}
		}
		return list;
	}

	/** Todos os terrenos (para vínculos com empresas). */
	public java.util.Collection<Plot> all() {
		return java.util.Collections.unmodifiableCollection(plots.values());
	}

	/** Terrenos vinculados a uma empresa. */
	public List<Plot> plotsOfFirm(int firm) {
		List<Plot> list = new ArrayList<>();
		for (Plot plot : plots.values()) {
			if (plot.company == firm) {
				list.add(plot);
			}
		}
		return list;
	}

	public Owner owner(UUID player) {
		return owners.computeIfAbsent(player, k -> new Owner(0, 0, 24, Map.of()));
	}

	public Owner ownerOrNull(UUID player) {
		return owners.get(player);
	}

	void add(Plot plot) {
		plots.put(plot.key(), plot);
		markDirty();
	}

	void remove(Plot plot) {
		plots.remove(plot.key());
		markDirty();
	}

	public void markDirty() {
		activeCache = null;
		setDirty();
	}
}
