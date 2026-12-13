package com.cmsj.market;

import com.cmsj.Lang;
import com.cmsj.CMSJ_economy;
import com.cmsj.career.CareerEngine;
import com.cmsj.contract.ContractEngine;
import com.cmsj.economy.Economy;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.ItemEnchantments;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * O "cérebro" do mercado. A cada hora de jogo (1000 ticks) os preços se movem; a cada dia surgem
 * eventos e ofertas especiais. O preço de meio de mercado de cada item é:
 *
 * <pre>
 * base × e^(elasticidade × pressão) × e^(ruído do item + humor do setor) × eventos
 * </pre>
 *
 * <ul>
 *     <li><b>Pressão</b>: compras sobem, vendas descem. Tem uma parte rápida (some em horas) e
 *     uma lenta (some em dias), que funciona como memória do mercado contra farm infinito.</li>
 *     <li><b>Ruído</b>: passeio aleatório que sempre volta para a média (processo de
 *     Ornstein-Uhlenbeck); a volatilidade depende da categoria.</li>
 *     <li><b>Setor</b>: itens da mesma categoria compartilham um humor, então andam juntos.</li>
 *     <li><b>Eventos</b>: notícias que empurram uma categoria por alguns dias.</li>
 * </ul>
 */
public final class MarketEngine {
	/** A parte rápida recebe a pressão inteira, a lenta 40%: impacto imediato de 1,4. */
	public static final double IMPACT = 1.4;
	private static final double SLOW_SHARE = 0.4;

	public static final int TICKS_PER_HOUR = 1000;
	public static final int HOURS_PER_DAY = 24;

	private static final double FAST_KEEP = 0.92;   // meia-vida de ~8 horas
	private static final double SLOW_KEEP = 0.995;  // meia-vida de ~6 dias
	private static final double NOISE_KEEP = 0.97;
	private static final double NOISE_STEP = 0.012;
	private static final double SECTOR_KEEP = 0.985;
	private static final double SECTOR_STEP = 0.008;
	private static final double PRESSURE_LIMIT = 8.0;

	private static final int MAX_OFFERS = 6;
	private static final double OFFER_CHANCE = 0.55;
	private static final double LEGENDARY_CHANCE = 0.08;
	/**
	 * Valor fixo por "ponto" de encantamento ($30): encantar custa parecido em qualquer item, então
	 * a maior parte do ágio é fixa e não explode em itens de base cara como diamante e netherite.
	 */
	private static final long OFFER_PRICE_PER_ENCHANT = 3000;

	/** A vitrine troca de itens a cada tantas horas de jogo. */
	public static final int STOCK_ROTATION_HOURS = 6;
	/** Chance de um item à venda sair do mercado a cada troca (fica em média ~2,5 trocas, ~15 horas). */
	private static final double STOCK_LEAVE_CHANCE = 0.40;
	/** Mínimo de itens à venda por categoria, para nenhuma aba ficar vazia. */
	private static final int STOCK_MIN_PER_CATEGORY = 3;
	/** Itens a partir desse preço base são anunciados no chat quando chegam ($500). */
	private static final long STOCK_ANNOUNCE_PRICE = 50000;

	public static final int MAX_TRADE = 64 * 36;

	private static final RandomSource RANDOM = RandomSource.create();

	/** Quem quer ser avisado a cada hora de jogo (ex.: contratos). */
	public static final List<Consumer<MinecraftServer>> HOURLY_LISTENERS = new ArrayList<>();

	/** Itens que podem aparecer encantados nas ofertas: id, preço base (centavos) e peso no sorteio. */
	private record OfferTemplate(String id, long basePrice, int weight) {
	}

	private static final List<OfferTemplate> OFFER_TEMPLATES = List.of(
			new OfferTemplate("minecraft:book", 3000, 12),
			new OfferTemplate("minecraft:iron_sword", 750, 8),
			new OfferTemplate("minecraft:iron_pickaxe", 1150, 8),
			new OfferTemplate("minecraft:iron_axe", 1150, 6),
			new OfferTemplate("minecraft:iron_chestplate", 3000, 5),
			new OfferTemplate("minecraft:iron_boots", 1500, 5),
			new OfferTemplate("minecraft:bow", 300, 8),
			new OfferTemplate("minecraft:crossbow", 700, 6),
			new OfferTemplate("minecraft:fishing_rod", 150, 7),
			new OfferTemplate("minecraft:diamond_sword", 24800, 5),
			new OfferTemplate("minecraft:diamond_pickaxe", 36800, 5),
			new OfferTemplate("minecraft:diamond_axe", 36800, 3),
			new OfferTemplate("minecraft:diamond_shovel", 12800, 4),
			new OfferTemplate("minecraft:diamond_helmet", 61600, 3),
			new OfferTemplate("minecraft:diamond_chestplate", 97600, 3),
			new OfferTemplate("minecraft:diamond_leggings", 85600, 3),
			new OfferTemplate("minecraft:diamond_boots", 49600, 3),
			new OfferTemplate("minecraft:trident", 40000, 2),
			new OfferTemplate("minecraft:mace", 80000, 1),
			new OfferTemplate("minecraft:netherite_sword", 228000, 1),
			new OfferTemplate("minecraft:netherite_pickaxe", 240000, 1)
	);

	private MarketEngine() {
	}

	public static MarketData data(MinecraftServer server) {
		MarketData data = server.getDataStorage().computeIfAbsent(MarketData.TYPE);
		if (!data.initialized) {
			initialize(server, data);
		} else if (data.available.isEmpty()) {
			seedStock(data); // mundos criados antes da rotação de estoque
		} else if (data.upcoming.isEmpty()) {
			data.upcoming.addAll(rollArrivals(data)); // mundos criados antes da prévia da vitrine
			data.markDirty();
		}
		if (!data.basesChecked) {
			syncBasePrices(data);
		}
		return data;
	}

	/**
	 * Depois de um {@code /reload}: tira da vitrine os itens que saíram do catálogo e reajusta o histórico
	 * dos que mudaram de preço base.
	 */
	public static void onCatalogReload(MinecraftServer server) {
		MarketData data = server.getDataStorage().computeIfAbsent(MarketData.TYPE);
		data.available.keySet().removeIf(id -> MarketCatalog.get(id) == null);
		data.upcoming.removeIf(id -> MarketCatalog.get(id) == null);
		data.basesChecked = false;
		data.markDirty();
		data(server);
	}

	/**
	 * Se o preço base de um item mudou no catálogo (rebalanceamento), ajusta o histórico na mesma
	 * proporção para o gráfico não mostrar um salto falso.
	 */
	private static void syncBasePrices(MarketData data) {
		data.basesChecked = true;
		// Mundos antigos: tira da vitrine e das ofertas o que virou "só venda".
		boolean removed = data.available.keySet().removeIf(MarketEngine::isSellOnly);
		removed |= data.upcoming.removeIf(MarketEngine::isSellOnly);
		removed |= data.offers.removeIf(offer -> MarketCatalog.isSellOnly(offer.stack.getItem()));
		if (removed) {
			data.markDirty();
		}
		for (MarketCatalog.Entry entry : MarketCatalog.all()) {
			MarketData.ItemState state = data.state(entry.id());
			if (state.base == entry.basePrice()) {
				continue;
			}
			float ratio;
			if (state.base > 0) {
				ratio = (float) entry.basePrice() / state.base;
			} else if (!state.history.isEmpty() && state.history.getLast() > 0) {
				// Mundo de antes desse campo: o preço de agora com a base nova diz quanto escalar.
				ratio = (float) (midPrice(data, entry) / state.history.getLast());
			} else {
				ratio = 1f;
			}
			state.history.replaceAll(v -> v * ratio);
			state.base = entry.basePrice();
			data.markDirty();
		}
	}

	// ------------------------------------------------------------------ tempo

	/** Último valor visto do relógio do mundo (não é salvo: só serve para medir o quanto ele andou). */
	private static long lastClock = Long.MIN_VALUE;
	/** Maior salto de relógio aceito de uma vez (um /time add enorme não vira semanas de mercado). */
	private static final long MAX_CLOCK_JUMP = 7L * 24 * TICKS_PER_HOUR;
	private static final int TICKS_PER_DAY = HOURS_PER_DAY * TICKS_PER_HOUR;
	/** No Minecraft o tick 0 do dia é 06:00; a meia-noite é o tick 18000. */
	private static final int SUNRISE_TICKS = 6 * TICKS_PER_HOUR;
	/** Ticks sem o relógio andar até o ciclo do dia ser considerado parado. */
	private static final int CLOCK_STOPPED_TICKS = 200;
	private static int stillTicks;
	/** O mercado andou sozinho (relógio parado) ou acabou de carregar: precisa acertar a hora. */
	private static boolean needsAlign = true;

	/**
	 * Chamado a cada tick do servidor. A hora do mercado é a hora do jogo (00h = meia-noite). Se todos
	 * dormem e a noite é pulada, as horas puladas também passam no mercado (uma por tick, para não
	 * travar o servidor). Voltar o relógio (/time set) conta como avançar até aquela hora do dia
	 * seguinte. Com o ciclo do dia parado, o mercado anda no ritmo normal e se acerta quando ele volta.
	 */
	public static void tick(MinecraftServer server) {
		MarketData data = data(server);
		long clock = server.overworld().getOverworldClockTime();
		long elapsed = lastClock == Long.MIN_VALUE ? 0 : clock - lastClock;
		boolean moved = lastClock == Long.MIN_VALUE || elapsed != 0;
		lastClock = clock;
		if (moved) {
			stillTicks = 0;
			if (needsAlign) {
				needsAlign = false;
				align(data, clock);
				elapsed = 0;
			} else if (elapsed < 0) {
				elapsed = Math.floorMod(elapsed, (long) TICKS_PER_DAY);
			} else if (elapsed > MAX_CLOCK_JUMP) {
				elapsed = MAX_CLOCK_JUMP + elapsed % TICKS_PER_DAY; // corta dias inteiros, mantém a hora
			}
		} else if (++stillTicks > CLOCK_STOPPED_TICKS) {
			elapsed = 1;
			needsAlign = true;
		}
		data.hourTicks = (int) Math.min((long) data.hourTicks + elapsed, Integer.MAX_VALUE);
		if (data.hourTicks >= TICKS_PER_HOUR) {
			data.hourTicks -= TICKS_PER_HOUR;
			advanceHour(server, data, true);
			data.markDirty();
			HOURLY_LISTENERS.forEach(listener -> listener.accept(server));
		}
	}

	/**
	 * Acerta a hora do mercado com a do jogo sem simular horas: só muda o relógio, para a frente. Se o
	 * mercado estiver menos de uma hora adiantado, espera o jogo alcançar em vez de pular um dia.
	 */
	private static void align(MarketData data, long clock) {
		int backlog = Math.max(0, data.hourTicks / TICKS_PER_HOUR); // horas puladas ainda por simular
		long phase = data.totalHours * TICKS_PER_HOUR + data.hourTicks;
		long diff = Math.floorMod(clock + SUNRISE_TICKS - phase, (long) TICKS_PER_DAY);
		if (diff == 0) {
			return;
		}
		if (diff > TICKS_PER_DAY - TICKS_PER_HOUR) {
			data.hourTicks -= (int) (TICKS_PER_DAY - diff);
		} else {
			long shown = phase + diff - (long) backlog * TICKS_PER_HOUR;
			data.totalHours = Math.floorDiv(shown, (long) TICKS_PER_HOUR);
			data.hourTicks = (int) Math.floorMod(shown, (long) TICKS_PER_HOUR) + backlog * TICKS_PER_HOUR;
		}
		data.markDirty();
	}

	/** Esquece o relógio ao trocar de mundo (no single player o servidor é recriado). */
	public static void resetClock() {
		lastClock = Long.MIN_VALUE;
		stillTicks = 0;
		needsAlign = true;
	}

	/** Mundo novo: simula dois dias de mercado para os gráficos já começarem com histórico. */
	private static void initialize(MinecraftServer server, MarketData data) {
		data.initialized = true;
		for (int i = 0; i < MarketData.HISTORY_SIZE; i++) {
			advanceHour(server, data, false);
		}
		data.totalHours = 0;
		seedStock(data);
		for (int i = 0; i < 3; i++) {
			spawnOffer(server, data, false);
		}
		data.markDirty();
	}

	private static void advanceHour(MinecraftServer server, MarketData data, boolean notify) {
		data.totalHours++;

		for (MarketCategory category : MarketCategory.values()) {
			double sector = data.sectors.getOrDefault(category.name(), 0.0);
			sector = sector * SECTOR_KEEP + RANDOM.nextGaussian() * SECTOR_STEP * category.volatility;
			data.sectors.put(category.name(), sector);
		}

		for (MarketCatalog.Entry entry : MarketCatalog.all()) {
			MarketData.ItemState state = data.state(entry.id());
			state.fast *= FAST_KEEP;
			state.slow *= SLOW_KEEP;
			state.noise = state.noise * NOISE_KEEP
					+ RANDOM.nextGaussian() * NOISE_STEP * entry.category().volatility;
			state.record((float) midPrice(data, entry));
		}

		// Eventos.
		var events = data.events.iterator();
		while (events.hasNext()) {
			MarketData.ActiveEvent event = events.next();
			event.elapsed++;
			if (event.elapsed >= event.duration) {
				events.remove();
				if (notify) {
					broadcast(server, () -> Component.literal(Lang.tr("[Mercado] Fim do evento: ")).withStyle(ChatFormatting.GRAY)
							.append(Component.literal(event.event.title()).withStyle(ChatFormatting.WHITE))
							.append(Component.literal(Lang.tr(". Os preços voltam ao normal.")).withStyle(ChatFormatting.GRAY)));
				}
			}
		}

		if (data.totalHours % STOCK_ROTATION_HOURS == 0) {
			rotateStock(server, data, notify);
		}

		// Ofertas vencidas.
		data.offers.removeIf(offer -> --offer.hoursLeft <= 0);

		if (data.totalHours % HOURS_PER_DAY == 0) {
			if (notify) {
				com.cmsj.tax.TaxEngine.daily(server); // Banco Central decide antes do jornal fechar a edição
			}
			newDay(server, data, notify);
		}
	}

	private static void newDay(MinecraftServer server, MarketData data, boolean notify) {
		// O jornal fecha a edição com os números de ontem, começa o evento anunciado e sorteia o próximo boato.
		com.cmsj.news.NewsEngine.newDay(server, data, notify);
		announceSeasonal(server, data, notify);
		for (MarketData.ItemState state : data.items.values()) {
			state.boughtToday = 0;
			state.soldToday = 0;
		}



		for (int i = 0; i < 2; i++) {
			if (data.offers.size() < MAX_OFFERS && RANDOM.nextDouble() < OFFER_CHANCE) {
				spawnOffer(server, data, notify);
			}
		}
	}

	/** Avisa no chat quando um evento sazonal começa ou termina. */
	private static void announceSeasonal(MinecraftServer server, MarketData data, boolean notify) {
		if (!notify) {
			return;
		}
		for (com.cmsj.data.SeasonalEvents.Def def : com.cmsj.data.SeasonalEvents.all()) {
			if (def.startsAt(data.totalHours)) {
				int days = def.durationDays();
				broadcast(server, () -> Component.literal(Lang.t("[Mercado] Começou: ", "[Market] Starting: ")).withStyle(ChatFormatting.GOLD)
						.append(Component.literal(def.title()).withStyle(ChatFormatting.YELLOW, ChatFormatting.BOLD))
						.append(Component.literal(" (" + days + Lang.t(" dia(s)) ", " day(s)) ") + def.description()).withStyle(ChatFormatting.GRAY)));
			} else if (def.endsAt(data.totalHours)) {
				broadcast(server, () -> Component.literal(Lang.t("[Mercado] Terminou: ", "[Market] Ended: ")).withStyle(ChatFormatting.GRAY)
						.append(Component.literal(def.title()).withStyle(ChatFormatting.WHITE)));
			}
		}
	}

	public static MarketEvent startRandomEvent(MinecraftServer server, MarketData data, boolean notify) {
		List<MarketEvent> candidates = new ArrayList<>(List.of(MarketEvent.values()));
		for (MarketData.ActiveEvent active : data.events) {
			candidates.remove(active.event);
		}
		if (candidates.isEmpty()) {
			return null;
		}
		MarketEvent event = candidates.get(RANDOM.nextInt(candidates.size()));
		startEvent(server, data, event, notify);
		return event;
	}

	/** Começa um evento já escolhido (ex.: o que o jornal anunciou na véspera). */
	public static void startEvent(MinecraftServer server, MarketData data, MarketEvent event, boolean notify) {
		int duration = HOURS_PER_DAY * (2 + RANDOM.nextInt(3)); // 2 a 4 dias
		data.events.add(new MarketData.ActiveEvent(event, 0, duration));
		data.markDirty();
		if (notify) {
			broadcast(server, () -> Component.literal(Lang.tr("[Mercado] ")).append(Component.literal(event.title())
							.withStyle(event.isPriceUp() ? ChatFormatting.GREEN : ChatFormatting.RED, ChatFormatting.BOLD))
					.append(Component.literal(": " + event.description()).withStyle(ChatFormatting.GRAY)));
		}
	}

	// ------------------------------------------------------------------ estoque rotativo

	/** Chance, a cada troca, de um item fora do mercado voltar a ser vendido: itens caros são raros. */
	private static double arriveChance(MarketCatalog.Entry entry) {
		if (entry.sellOnly()) {
			return 0; // só venda: nunca é vendido pelo mercado
		}
		double base = entry.buyBase(); // itens com buy_premium também aparecem menos
		if (base <= 100) {
			return 0.33;      // até $1: ~45% do tempo à venda
		} else if (base <= 1000) {
			return 0.22;      // até $10: ~35%
		} else if (base <= 10000) {
			return 0.13;      // até $100: ~25%
		} else if (base <= 100000) {
			return 0.065;     // até $1.000: ~14%
		}
		return 0.033;         // ~8%
	}

	/** Horas até a próxima troca da vitrine (1 a {@link #STOCK_ROTATION_HOURS}). */
	public static int hoursToRotation(long totalHours) {
		return STOCK_ROTATION_HOURS - (int) Math.floorMod(totalHours, (long) STOCK_ROTATION_HOURS);
	}

	private static boolean isSellOnly(String id) {
		MarketCatalog.Entry entry = MarketCatalog.get(id);
		return entry != null && entry.sellOnly();
	}

	public static boolean isAvailable(MarketData data, String id) {
		return data.available.containsKey(id);
	}

	/** Monta o estoque inicial já no equilíbrio entre chegar e sair. */
	private static void seedStock(MarketData data) {
		data.available.clear();
		for (MarketCatalog.Entry entry : MarketCatalog.all()) {
			double p = arriveChance(entry);
			if (RANDOM.nextDouble() < p / (p + STOCK_LEAVE_CHANCE)) {
				// Chegou numa troca anterior, para não aparecer tudo como "novo".
				long lastRotation = data.totalHours - Math.floorMod(data.totalHours, (long) STOCK_ROTATION_HOURS);
				data.available.put(entry.id(), lastRotation - STOCK_ROTATION_HOURS * (1L + RANDOM.nextInt(3)));
			}
		}
		ensureCategoryMinimum(data);
		data.upcoming.clear();
		data.upcoming.addAll(rollArrivals(data));
		data.markDirty();
	}

	/**
	 * A cada troca, alguns itens saem da vitrine e outros chegam. Quem chega já foi sorteado na troca
	 * anterior ({@link MarketData#upcoming}), para a prévia da carreira poder mostrar.
	 */
	private static void rotateStock(MinecraftServer server, MarketData data, boolean notify) {
		List<String> incoming = data.upcoming.isEmpty() ? rollArrivals(data) : List.copyOf(data.upcoming);
		for (MarketCatalog.Entry entry : MarketCatalog.all()) {
			if (data.available.containsKey(entry.id()) && RANDOM.nextDouble() < STOCK_LEAVE_CHANCE) {
				data.available.remove(entry.id());
			}
		}
		List<MarketCatalog.Entry> arrived = new ArrayList<>();
		for (String id : incoming) {
			MarketCatalog.Entry entry = MarketCatalog.get(id);
			if (entry != null && !data.available.containsKey(id)) {
				data.available.put(id, data.totalHours);
				arrived.add(entry);
			}
		}
		ensureCategoryMinimum(data);
		data.upcoming.clear();
		data.upcoming.addAll(rollArrivals(data));

		if (notify) {
			for (MarketCatalog.Entry entry : arrived) {
				if (entry.basePrice() >= STOCK_ANNOUNCE_PRICE) {
					broadcast(server, () -> Component.literal(Lang.tr("[Mercado] Chegou para venda: ")).withStyle(ChatFormatting.GRAY)
							.append(new ItemStack(entry.item()).getHoverName().copy().withStyle(ChatFormatting.AQUA))
							.append(Component.literal(Lang.tr(" (/mercado)")).withStyle(ChatFormatting.GRAY)));
				}
			}
		}
	}

	/** Sorteia quem chega na próxima troca entre os itens fora da vitrine. */
	private static List<String> rollArrivals(MarketData data) {
		List<String> ids = new ArrayList<>();
		for (MarketCatalog.Entry entry : MarketCatalog.all()) {
			if (!data.available.containsKey(entry.id()) && RANDOM.nextDouble() < arriveChance(entry)) {
				ids.add(entry.id());
			}
		}
		return ids;
	}

	private static void ensureCategoryMinimum(MarketData data) {
		for (MarketCategory category : MarketCategory.values()) {
			List<MarketCatalog.Entry> missing = new ArrayList<>();
			int count = 0;
			for (MarketCatalog.Entry entry : MarketCatalog.all()) {
				if (entry.category() != category || entry.sellOnly()) {
					continue;
				}
				if (data.available.containsKey(entry.id())) {
					count++;
				} else {
					missing.add(entry);
				}
			}
			// Completa com os itens mais comuns (baratos) primeiro, sorteando entre eles.
			missing.sort((a, b) -> Long.compare(a.basePrice(), b.basePrice()));
			while (count < STOCK_MIN_PER_CATEGORY && !missing.isEmpty()) {
				int pick = RANDOM.nextInt(Math.min(missing.size(), 6));
				data.available.put(missing.remove(pick).id(), data.totalHours);
				count++;
			}
		}
	}

	// ------------------------------------------------------------------ preços

	/** Preço de meio de mercado, em centavos (pode ter fração). */
	public static double midPrice(MarketData data, MarketCatalog.Entry entry) {
		MarketData.ItemState state = data.state(entry.id());
		double sector = data.sectors.getOrDefault(entry.category().name(), 0.0);
		double multiplier = Math.exp(entry.category().elasticity * (state.fast + state.slow))
				* Math.exp(state.noise + sector);
		for (MarketData.ActiveEvent event : data.events) {
			if (event.event.affects(entry)) {
				multiplier *= event.effect();
			}
		}
		multiplier = Math.clamp(multiplier, com.cmsj.data.EconomySettings.market().priceMinMultiplier(), com.cmsj.data.EconomySettings.market().priceMaxMultiplier());
		return entry.basePrice() * multiplier;
	}

	/**
	 * Menor preço de compra em relação à base. Farms derrubam a venda até o piso das configurações, mas o
	 * mercado não vende tão barato: senão valeria a pena estocar na baixa e revender na alta.
	 */
	private static final double MIN_BUY_MULTIPLIER = 0.25;

	private static double buyMid(MarketData data, MarketCatalog.Entry entry) {
		return Math.max(midPrice(data, entry), entry.basePrice() * MIN_BUY_MULTIPLIER);
	}

	public static double buyPrice(MarketData data, MarketCatalog.Entry entry) {
		return buyMid(data, entry) * (1.0 + entry.category().spread / 2.0) * entry.buyPremium();
	}

	/** Preço de compra para o jogador, com o desconto de reputação. */
	public static double buyPriceFor(ServerPlayer player, MarketData data, MarketCatalog.Entry entry) {
		MinecraftServer server = player.level().getServer();
		double price = buyMid(data, entry) * (1.0 + entry.category().spread / 2.0)
				* entry.buyPremium()
				* (1.0 - ContractEngine.discount(server, player.getUUID()))
				* com.cmsj.data.SeasonalEvents.buyMultiplier(data.totalHours, entry);
		// Descontos somados (evento, reputação) nunca deixam comprar abaixo do que o item rende na venda.
		return Math.max(price, sellPriceFor(player, data, entry) * MIN_BUY_OVER_SELL);
	}

	/** Compra mínima em relação à venda do mesmo jogador, para não dar lucro comprando e revendendo. */
	private static final double MIN_BUY_OVER_SELL = 1.05;

	/** Preço de venda para o jogador: bônus da carreira, da licença da categoria e dos eventos sazonais. */
	public static double sellPriceFor(ServerPlayer player, MarketData data, MarketCatalog.Entry entry) {
		MinecraftServer server = player.level().getServer();
		return sellPrice(data, entry) * (1.0 + CareerEngine.sellBonus(server, player.getUUID())
				+ (entry.progression() ? CareerEngine.progressionBonus(server, player.getUUID()) : 0)
				+ com.cmsj.bank.BankProducts.licenseBonus(server, player.getUUID(), entry.category()))
				* com.cmsj.data.SeasonalEvents.sellMultiplier(data.totalHours, entry);
	}

	/** Registra uma venda feita fora do mercado (lojas dos jogadores): pressiona o preço e conta no dia. */
	public static void recordSale(MarketData data, MarketCatalog.Entry entry, int amount) {
		applyPressure(data, entry, -amount);
		MarketData.ItemState state = data.state(entry.id());
		state.soldToday += amount;
		state.soldTotal += amount;
	}

	public static double sellPrice(MarketData data, MarketCatalog.Entry entry) {
		return midPrice(data, entry) * (1.0 - entry.category().spread / 2.0);
	}

	/** Multiplicador total dos eventos ativos sobre o item (1.0 = nenhum). */
	public static double eventEffect(MarketData data, MarketCatalog.Entry entry) {
		double effect = 1.0;
		for (MarketData.ActiveEvent event : data.events) {
			if (event.event.affects(entry)) {
				effect *= event.effect();
			}
		}
		return effect;
	}

	private static void applyPressure(MarketData data, MarketCatalog.Entry entry, double units) {
		MarketData.ItemState state = data.state(entry.id());
		double delta = units / entry.liquidity();
		state.fast = Math.clamp(state.fast + delta, -PRESSURE_LIMIT, PRESSURE_LIMIT);
		state.slow = Math.clamp(state.slow + delta * SLOW_SHARE, -PRESSURE_LIMIT, PRESSURE_LIMIT);
		data.markDirty();
	}

	// ------------------------------------------------------------------ negociação

	/** Resultado de uma negociação. {@code amount}: unidades; {@code value}: centavos pagos ou recebidos. */
	public record TradeResult(boolean success, String message, int amount, long value) {
		static TradeResult fail(String message) {
			return new TradeResult(false, message, 0, 0);
		}
	}

	public static TradeResult buy(ServerPlayer player, String id, int requested) {
		MinecraftServer server = player.level().getServer();
		MarketCatalog.Entry entry = MarketCatalog.get(id);
		if (entry == null) {
			return TradeResult.fail(Lang.tr("Item não negociável."));
		}
		if (entry.sellOnly()) {
			return TradeResult.fail(Lang.t("Item de progressão: o mercado só compra, não vende.",
					"Progression item: the market only buys it, never sells it."));
		}
		if (!isAvailable(data(server), id)) {
			return TradeResult.fail(Lang.tr("Esse item saiu do mercado. Volte em outra hora!"));
		}
		Item item = entry.item();
		int space = inventorySpace(player.getInventory(), item);
		int amount = Math.min(Math.clamp(requested, 1, MAX_TRADE), space);
		if (amount <= 0) {
			return TradeResult.fail(Lang.tr("Inventário cheio."));
		}

		MarketData data = data(server);
		long cost = MarketMath.buyTotal(buyPriceFor(player, data, entry), entry.unitFactor(), amount);
		if (!Economy.add(server, player.getUUID(), -cost)) {
			return TradeResult.fail(Lang.tr("Saldo insuficiente: custa ") + Economy.format(cost) + ".");
		}
		com.cmsj.tax.TaxEngine.flow(server, "mercado", -cost);

		give(player, new ItemStack(item), amount);
		applyPressure(data, entry, amount);
		MarketData.ItemState state = data.state(id);
		state.boughtToday += amount;
		state.boughtTotal += amount;

		CareerEngine.onBuy(player, entry, amount);

		String name = new ItemStack(item).getHoverName().getString();
		String extra = amount < requested ? Lang.tr(" (só cabia isso no inventário)") : "";
		com.cmsj.Advancements.grant(player, "first_purchase");
		return new TradeResult(true, Lang.tr("Comprou ") + amount + "× " + name + Lang.tr(" por ") + Economy.format(cost) + extra + ".",
				amount, cost);
	}

	public static TradeResult sell(ServerPlayer player, String id, int requested) {
		MinecraftServer server = player.level().getServer();
		MarketCatalog.Entry entry = MarketCatalog.get(id);
		if (entry == null) {
			return TradeResult.fail(Lang.tr("Item não negociável."));
		}
		Item item = entry.item();
		Inventory inventory = player.getInventory();
		int owned = countSellable(inventory, item);
		int amount = Math.min(Math.clamp(requested, 1, MAX_TRADE), owned);
		if (amount <= 0) {
			return TradeResult.fail(Lang.tr("Você não tem esse item (itens gastos ou encantados não entram)."));
		}

		MarketData data = data(server);
		long revenue = MarketMath.sellTotal(sellPriceFor(player, data, entry), entry.unitFactor(), amount);
		long tax = Math.round(revenue * (com.cmsj.tax.TaxState.enabled ? com.cmsj.tax.TaxState.salesTax : 0));
		if (!Economy.add(server, player.getUUID(), revenue - tax)) {
			return TradeResult.fail(Lang.tr("Seu saldo não comporta esse valor."));
		}
		com.cmsj.tax.TaxEngine.flow(server, "mercado", revenue - tax);
		com.cmsj.tax.TaxEngine.salesTax(server, player.getUUID(), revenue);

		removeSellable(inventory, item, amount);
		applyPressure(data, entry, -amount);
		MarketData.ItemState state = data.state(id);
		state.soldToday += amount;
		state.soldTotal += amount;

		int xp = CareerEngine.onSell(player, entry, amount, revenue);

		String name = new ItemStack(item).getHoverName().getString();
		com.cmsj.Advancements.grant(player, "first_sale");
		return new TradeResult(true, Lang.tr("Vendeu ") + amount + "× " + name + Lang.tr(" por ") + Economy.format(revenue - tax)
				+ (tax > 0 ? Lang.t(" (imposto " + Economy.format(tax) + ")", " (tax " + Economy.format(tax) + ")") : "")
				+ (xp > 0 ? " (+" + xp + " XP)" : "") + ".", amount, revenue - tax);
	}

	public static TradeResult buyOffer(ServerPlayer player, int offerId) {
		MinecraftServer server = player.level().getServer();
		MarketData data = data(server);
		MarketData.Offer offer = null;
		for (MarketData.Offer candidate : data.offers) {
			if (candidate.id == offerId) {
				offer = candidate;
			}
		}
		if (offer == null) {
			return TradeResult.fail(Lang.tr("Essa oferta já acabou."));
		}
		if (player.getInventory().getFreeSlot() < 0) {
			return TradeResult.fail(Lang.tr("Inventário cheio."));
		}
		if (!Economy.add(server, player.getUUID(), -offer.price)) {
			return TradeResult.fail(Lang.tr("Saldo insuficiente: custa ") + Economy.format(offer.price) + ".");
		}
		com.cmsj.tax.TaxEngine.flow(server, "mercado", -offer.price);
		data.offers.remove(offer);
		data.markDirty();
		give(player, offer.stack.copy(), 1);
		com.cmsj.Advancements.grant(player, "first_purchase");
		return new TradeResult(true, Lang.tr("Comprou ") + offer.stack.getHoverName().getString()
				+ Lang.tr(" por ") + Economy.format(offer.price) + "!", 1, offer.price);
	}

	// ------------------------------------------------------------------ ofertas encantadas

	public static MarketData.Offer spawnOffer(MinecraftServer server, MarketData data, boolean notify) {
		// Itens "só venda" (ex.: maça) não entram.
		List<OfferTemplate> templates = OFFER_TEMPLATES.stream().filter(t -> !isSellOnly(t.id())).toList();
		if (templates.isEmpty()) {
			return null;
		}
		int totalWeight = templates.stream().mapToInt(OfferTemplate::weight).sum();
		int roll = RANDOM.nextInt(totalWeight);
		OfferTemplate template = templates.getFirst();
		for (OfferTemplate candidate : templates) {
			roll -= candidate.weight();
			if (roll < 0) {
				template = candidate;
				break;
			}
		}

		Identifier id = Identifier.tryParse(template.id());
		if (id == null || !BuiltInRegistries.ITEM.containsKey(id)) {
			return null;
		}
		boolean legendary = RANDOM.nextDouble() < LEGENDARY_CHANCE;
		int level = legendary ? 40 + RANDOM.nextInt(21) : 8 + RANDOM.nextInt(23);
		ItemStack stack = EnchantmentHelper.enchantItem(RANDOM, new ItemStack(BuiltInRegistries.ITEM.getValue(id)),
				level, server.registryAccess(), Optional.empty());

		ItemEnchantments enchantments = stack.getOrDefault(EnchantmentHelper.getComponentType(stack), ItemEnchantments.EMPTY);
		if (enchantments.isEmpty()) {
			return null;
		}
		// Cada encantamento vale mais quanto maior o nível, com bônus quando está no nível máximo.
		double enchantValue = 0;
		for (var e : enchantments.entrySet()) {
			int lvl = e.getIntValue();
			int max = e.getKey().value().getMaxLevel();
			enchantValue += 1.0 + 0.8 * lvl + (lvl >= max ? 1.0 : 0.0);
		}
		// Itens com buy_premium seguem o mesmo ágio da vitrine.
		MarketCatalog.Entry catalog = MarketCatalog.get(template.id());
		double premium = catalog == null ? 1.0 : catalog.buyPremium();
		double price = (template.basePrice() * premium * (1.3 + 0.12 * enchantValue) + OFFER_PRICE_PER_ENCHANT * enchantValue)
				* (legendary ? 2.2 : 1.0)
				* (0.9 + RANDOM.nextDouble() * 0.25);
		int hours = HOURS_PER_DAY + RANDOM.nextInt(HOURS_PER_DAY * 2 + 1);

		MarketData.Offer offer = new MarketData.Offer(data.nextOfferId++, stack, Math.round(price), hours, legendary);
		data.offers.add(offer);
		data.markDirty();

		if (notify) {
			broadcast(server, () -> Component.literal(legendary ? Lang.tr("✦ Oferta LENDÁRIA no mercado: ") : Lang.tr("✦ Nova oferta especial: "))
					.withStyle(legendary ? ChatFormatting.GOLD : ChatFormatting.LIGHT_PURPLE)
					.append(stack.getHoverName())
					.append(Component.literal(Lang.tr(" por ") + Economy.format(offer.price) + Lang.tr(" (/mercado)"))
							.withStyle(ChatFormatting.GRAY)));
		}
		CMSJ_economy.LOGGER.debug("Oferta criada: {} por {}", stack, offer.price);
		return offer;
	}

	// ------------------------------------------------------------------ inventário

	/** Só itens "limpos" (sem dano, encantamento ou nome) entram na venda. */
	public static boolean isSellable(ItemStack stack, Item item) {
		return !stack.isEmpty() && stack.getItem() == item
				&& ItemStack.isSameItemSameComponents(stack, new ItemStack(item));
	}

	public static int countSellable(Inventory inventory, Item item) {
		int count = 0;
		for (ItemStack stack : inventory.getNonEquipmentItems()) {
			if (isSellable(stack, item)) {
				count += stack.getCount();
			}
		}
		return count;
	}

	public static void removeSellable(Inventory inventory, Item item, int amount) {
		var items = inventory.getNonEquipmentItems();
		for (int slot = 0; slot < items.size() && amount > 0; slot++) {
			ItemStack stack = items.get(slot);
			if (isSellable(stack, item)) {
				int take = Math.min(amount, stack.getCount());
				stack.shrink(take);
				amount -= take;
			}
		}
		inventory.setChanged();
	}

	/** Quantas unidades de {@code item} ainda cabem no inventário principal. */
	public static int inventorySpace(Inventory inventory, Item item) {
		ItemStack template = new ItemStack(item);
		int max = template.getMaxStackSize();
		int space = 0;
		for (ItemStack stack : inventory.getNonEquipmentItems()) {
			if (stack.isEmpty()) {
				space += max;
			} else if (ItemStack.isSameItemSameComponents(stack, template)) {
				space += Math.max(0, max - stack.getCount());
			}
		}
		return space;
	}

	private static void give(ServerPlayer player, ItemStack template, int amount) {
		int max = template.getMaxStackSize();
		while (amount > 0) {
			int count = Math.min(max, amount);
			ItemStack stack = template.copyWithCount(count);
			amount -= count;
			if (!player.getInventory().add(stack) && !stack.isEmpty()) {
				player.spawnAtLocation(player.level(), stack);
			}
		}
		player.getInventory().setChanged();
	}

	/** Manda a mensagem a todos, montada no idioma de cada jogador. */
	public static void broadcast(MinecraftServer server, java.util.function.Supplier<Component> message) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			com.cmsj.Lang.run(player, () -> player.sendSystemMessage(message.get()));
		}
	}
}
