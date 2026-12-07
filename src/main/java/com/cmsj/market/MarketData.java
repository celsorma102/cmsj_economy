package com.cmsj.market;

import com.cmsj.CMSJ_economy;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Estado do mercado salvo com o mundo em {@code <mundo>/data/cmsj_economy/market.dat}.
 */
public class MarketData extends SavedData {
	/** Quantas horas de histórico de preço cada item guarda (dois dias de jogo). */
	public static final int HISTORY_SIZE = 48;

	/** Já conferiu, nesta carga do mundo, se os preços base do catálogo mudaram (não é salvo). */
	transient boolean basesChecked;

	/** Estado de preço de um item. */
	public static final class ItemState {
		static final Codec<ItemState> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.DOUBLE.fieldOf("fast").forGetter(s -> s.fast),
				Codec.DOUBLE.fieldOf("slow").forGetter(s -> s.slow),
				Codec.DOUBLE.fieldOf("noise").forGetter(s -> s.noise),
				Codec.FLOAT.listOf().fieldOf("history").forGetter(s -> s.history),
				Codec.INT.optionalFieldOf("bought_today", 0).forGetter(s -> s.boughtToday),
				Codec.INT.optionalFieldOf("sold_today", 0).forGetter(s -> s.soldToday),
				Codec.LONG.optionalFieldOf("bought_total", 0L).forGetter(s -> s.boughtTotal),
				Codec.LONG.optionalFieldOf("sold_total", 0L).forGetter(s -> s.soldTotal),
				Codec.LONG.optionalFieldOf("base", 0L).forGetter(s -> s.base)
		).apply(i, ItemState::new));

		/** Pressão de curto prazo das negociações do jogador (some em algumas horas). */
		public double fast;
		/** Memória de longo prazo do mercado (some em vários dias). Impede farm infinito. */
		public double slow;
		/** Oscilação aleatória própria do item. */
		public double noise;
		public final List<Float> history;
		public int boughtToday;
		public int soldToday;
		public long boughtTotal;
		public long soldTotal;
		/** Preço base do catálogo quando o histórico foi gravado (0 = desconhecido). */
		public long base;

		public ItemState() {
			this(0, 0, 0, List.of(), 0, 0, 0, 0, 0);
		}

		private ItemState(double fast, double slow, double noise, List<Float> history,
				int boughtToday, int soldToday, long boughtTotal, long soldTotal, long base) {
			this.fast = fast;
			this.slow = slow;
			this.noise = noise;
			this.history = new ArrayList<>(history);
			this.boughtToday = boughtToday;
			this.soldToday = soldToday;
			this.boughtTotal = boughtTotal;
			this.soldTotal = soldTotal;
			this.base = base;
		}

		public void record(float price) {
			history.add(price);
			while (history.size() > HISTORY_SIZE) {
				history.removeFirst();
			}
		}
	}

	/** Um evento de mercado em andamento. */
	public static final class ActiveEvent {
		static final Codec<ActiveEvent> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.fieldOf("event").forGetter(e -> e.event.name()),
				Codec.INT.fieldOf("elapsed").forGetter(e -> e.elapsed),
				Codec.INT.fieldOf("duration").forGetter(e -> e.duration)
		).apply(i, (name, elapsed, duration) -> {
			MarketEvent event = MarketEvent.byName(name);
			return new ActiveEvent(event == null ? MarketEvent.CONSTRUCTION_BOOM : event, elapsed, duration);
		}));

		public final MarketEvent event;
		public int elapsed;
		public final int duration;

		public ActiveEvent(MarketEvent event, int elapsed, int duration) {
			this.event = event;
			this.elapsed = elapsed;
			this.duration = duration;
		}

		public double effect() {
			return event.effectAt(elapsed, duration);
		}
	}

	/** Item encantado à venda por tempo limitado. */
	public static final class Offer {
		static final Codec<Offer> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.fieldOf("id").forGetter(o -> o.id),
				ItemStack.CODEC.fieldOf("stack").forGetter(o -> o.stack),
				Codec.LONG.fieldOf("price").forGetter(o -> o.price),
				Codec.INT.fieldOf("hours_left").forGetter(o -> o.hoursLeft),
				Codec.BOOL.optionalFieldOf("legendary", false).forGetter(o -> o.legendary)
		).apply(i, Offer::new));

		public final int id;
		public final ItemStack stack;
		public final long price;
		public int hoursLeft;
		public final boolean legendary;

		public Offer(int id, ItemStack stack, long price, int hoursLeft, boolean legendary) {
			this.id = id;
			this.stack = stack;
			this.price = price;
			this.hoursLeft = hoursLeft;
			this.legendary = legendary;
		}
	}

	private static final Codec<MarketData> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("hour_ticks").forGetter(d -> d.hourTicks),
			Codec.LONG.fieldOf("total_hours").forGetter(d -> d.totalHours),
			Codec.BOOL.fieldOf("initialized").forGetter(d -> d.initialized),
			Codec.unboundedMap(Codec.STRING, ItemState.CODEC).fieldOf("items").forGetter(d -> d.items),
			Codec.unboundedMap(Codec.STRING, Codec.DOUBLE).fieldOf("sectors").forGetter(d -> d.sectors),
			ActiveEvent.CODEC.listOf().fieldOf("events").forGetter(d -> d.events),
			Offer.CODEC.listOf().fieldOf("offers").forGetter(d -> d.offers),
			Codec.INT.fieldOf("next_offer_id").forGetter(d -> d.nextOfferId),
			Codec.unboundedMap(Codec.STRING, Codec.LONG).optionalFieldOf("available", Map.of()).forGetter(d -> d.available),
			Codec.STRING.listOf().optionalFieldOf("upcoming", List.of()).forGetter(d -> d.upcoming)
	).apply(i, MarketData::new));

	public static final SavedDataType<MarketData> TYPE = new SavedDataType<>(
			CMSJ_economy.id("market"),
			MarketData::new,
			CODEC,
			null
	);

	public int hourTicks;
	public long totalHours;
	public boolean initialized;
	public final Map<String, ItemState> items;
	/** Humor de cada setor (categoria): faz itens da mesma categoria andarem juntos. */
	public final Map<String, Double> sectors;
	public final List<ActiveEvent> events;
	public final List<Offer> offers;
	public int nextOfferId;
	/** Itens que estão à venda agora, com a hora em que chegaram ao mercado. */
	public final Map<String, Long> available;
	/** Itens já sorteados para chegar na próxima troca da vitrine (a prévia da carreira mostra). */
	public final List<String> upcoming;

	public MarketData() {
		this(0, 0, false, Map.of(), Map.of(), List.of(), List.of(), 1, Map.of(), List.of());
	}

	private MarketData(int hourTicks, long totalHours, boolean initialized, Map<String, ItemState> items,
			Map<String, Double> sectors, List<ActiveEvent> events, List<Offer> offers, int nextOfferId,
			Map<String, Long> available, List<String> upcoming) {
		this.hourTicks = hourTicks;
		this.totalHours = totalHours;
		this.initialized = initialized;
		this.items = new HashMap<>(items);
		this.sectors = new HashMap<>(sectors);
		this.events = new ArrayList<>(events);
		this.offers = new ArrayList<>(offers);
		this.nextOfferId = nextOfferId;
		this.available = new HashMap<>(available);
		this.upcoming = new ArrayList<>(upcoming);
	}

	public ItemState state(String id) {
		return items.computeIfAbsent(id, k -> new ItemState());
	}

	public void markDirty() {
		setDirty();
	}
}
