package com.cmsj.data;

import com.cmsj.CMSJ_economy;
import com.cmsj.Lang;
import com.cmsj.market.MarketCatalog;
import com.cmsj.market.MarketCategory;
import com.cmsj.market.MarketEngine;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.tags.TagKey;
import net.minecraft.util.profiling.ProfilerFiller;

import java.io.Reader;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Eventos sazonais com data marcada, lidos de {@code data/<namespace>/cmsj_economy/seasonal_events/*.json}.
 * O calendário se repete a cada {@code period_days} dias de jogo.
 * <pre>
 * {
 *   "title": { "pt": "Feira da Colheita", "en": "Harvest Fair" },   // ou só um texto
 *   "description": { "pt": "...", "en": "..." },
 *   "period_days": 7, "start_day": 3, "duration_days": 2,
 *   "buy_multiplier": 1.0, "sell_multiplier": 1.25,
 *   "categories": [ "farming", "food" ],        // opcional
 *   "items": [ "minecraft:pumpkin", "#minecraft:logs" ]   // opcional; sem categorias nem itens = tudo
 * }
 * </pre>
 * Um arquivo com o mesmo caminho de outro o substitui; {@code "enabled": false} desliga um evento.
 */
public final class SeasonalEvents extends SimplePreparableReloadListener<List<SeasonalEvents.Def>> {
	public static final Identifier ID = CMSJ_economy.id("seasonal_events");
	private static final String DIRECTORY = "cmsj_economy/seasonal_events";
	/** Ciclo padrão: o mesmo "mês" de 7 dias dos dividendos. */
	private static final int DEFAULT_PERIOD = 7;

	public record Def(String id, String titlePt, String titleEn, String descPt, String descEn, int periodDays,
			int startDay, int durationDays, double buyMultiplier, double sellMultiplier, Set<MarketCategory> categories,
			List<String> items) {
		public String title() {
			return Lang.t(titlePt, titleEn);
		}

		public String description() {
			return Lang.t(descPt, descEn);
		}

		/** Dia do ciclo (0 = primeiro dia do evento). Ativo se for menor que a duração. */
		private long dayInEvent(long totalHours) {
			long day = Math.floorDiv(totalHours, (long) MarketEngine.HOURS_PER_DAY);
			return Math.floorMod(day - startDay, (long) periodDays);
		}

		public boolean active(long totalHours) {
			return dayInEvent(totalHours) < durationDays;
		}

		/** Horas até acabar (se ativo) ou até começar. */
		public int hoursLeft(long totalHours) {
			long d = dayInEvent(totalHours);
			long hourOfDay = Math.floorMod(totalHours, (long) MarketEngine.HOURS_PER_DAY);
			long days = d < durationDays ? durationDays - d : periodDays - d;
			return (int) (days * MarketEngine.HOURS_PER_DAY - hourOfDay);
		}

		/** Começou exatamente nesta virada de dia? */
		public boolean startsAt(long totalHours) {
			return Math.floorMod(totalHours, (long) MarketEngine.HOURS_PER_DAY) == 0 && dayInEvent(totalHours) == 0;
		}

		public boolean endsAt(long totalHours) {
			return Math.floorMod(totalHours, (long) MarketEngine.HOURS_PER_DAY) == 0 && dayInEvent(totalHours) == durationDays;
		}

		public boolean affects(MarketCatalog.Entry entry) {
			if (categories.isEmpty() && items.isEmpty()) {
				return true;
			}
			if (categories.contains(entry.category())) {
				return true;
			}
			for (String key : items) {
				if (key.startsWith("#")) {
					Identifier tag = Identifier.tryParse(key.substring(1));
					if (tag != null && BuiltInRegistries.ITEM.wrapAsHolder(entry.item()).is(TagKey.create(Registries.ITEM, tag))) {
						return true;
					}
				} else if (key.equals(entry.id())) {
					return true;
				}
			}
			return false;
		}

		public boolean favorable() {
			return sellMultiplier > 1.0 || buyMultiplier < 1.0;
		}
	}

	private static List<Def> current = List.of();

	public static List<Def> all() {
		return current;
	}

	/** Eventos sazonais ativos agora. */
	public static List<Def> active(long totalHours) {
		List<Def> list = new ArrayList<>();
		for (Def def : current) {
			if (def.active(totalHours)) {
				list.add(def);
			}
		}
		return list;
	}

	/** Multiplicador de compra dos eventos ativos sobre o item. */
	public static double buyMultiplier(long totalHours, MarketCatalog.Entry entry) {
		double m = 1.0;
		for (Def def : current) {
			if (def.buyMultiplier != 1.0 && def.active(totalHours) && def.affects(entry)) {
				m *= def.buyMultiplier;
			}
		}
		return m;
	}

	public static double sellMultiplier(long totalHours, MarketCatalog.Entry entry) {
		double m = 1.0;
		for (Def def : current) {
			if (def.sellMultiplier != 1.0 && def.active(totalHours) && def.affects(entry)) {
				m *= def.sellMultiplier;
			}
		}
		return m;
	}

	@Override
	protected List<Def> prepare(ResourceManager manager, ProfilerFiller profiler) {
		List<Def> defs = new ArrayList<>();
		Map<Identifier, Resource> files = new TreeMap<>(manager.listResources(DIRECTORY, id -> id.getPath().endsWith(".json")));
		for (Map.Entry<Identifier, Resource> file : files.entrySet()) {
			String source = file.getKey().toString();
			try (Reader reader = file.getValue().openAsReader()) {
				JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
				if (root.has("enabled") && !root.get("enabled").getAsBoolean()) {
					continue;
				}
				defs.add(parse(source, root));
			} catch (Exception e) {
				CMSJ_economy.LOGGER.error("Evento sazonal {} inválido, ignorado: {}", source, e.getMessage());
			}
		}
		return defs;
	}

	private static Def parse(String source, JsonObject root) {
		String[] title = text(root.get("title"), source);
		String[] desc = root.has("description") ? text(root.get("description"), "") : new String[]{"", ""};
		int period = root.has("period_days") ? root.get("period_days").getAsInt() : DEFAULT_PERIOD;
		int start = root.has("start_day") ? root.get("start_day").getAsInt() : 0;
		int duration = root.has("duration_days") ? root.get("duration_days").getAsInt() : 1;
		if (period < 1 || duration < 1 || duration >= period) {
			throw new IllegalArgumentException("period_days precisa ser maior que duration_days (e ambos >= 1)");
		}
		double buy = root.has("buy_multiplier") ? root.get("buy_multiplier").getAsDouble() : 1.0;
		double sell = root.has("sell_multiplier") ? root.get("sell_multiplier").getAsDouble() : 1.0;
		if (buy < 0.1 || buy > 10 || sell < 0.1 || sell > 10) {
			throw new IllegalArgumentException("multiplicadores precisam ficar entre 0.1 e 10");
		}
		Set<MarketCategory> categories = EnumSet.noneOf(MarketCategory.class);
		if (root.has("categories")) {
			for (JsonElement e : root.getAsJsonArray("categories")) {
				categories.add(MarketCategory.valueOf(e.getAsString().toUpperCase(Locale.ROOT)));
			}
		}
		List<String> items = new ArrayList<>();
		if (root.has("items")) {
			root.getAsJsonArray("items").forEach(e -> items.add(e.getAsString()));
		}
		return new Def(source, title[0], title[1], desc[0], desc[1], period, Math.floorMod(start, period), duration,
				buy, sell, categories, List.copyOf(items));
	}

	/** Texto simples ou {@code {"pt": ..., "en": ...}}. */
	private static String[] text(JsonElement element, String fallback) {
		if (element == null) {
			return new String[]{fallback, fallback};
		}
		if (element.isJsonPrimitive()) {
			return new String[]{element.getAsString(), element.getAsString()};
		}
		JsonObject obj = element.getAsJsonObject();
		String pt = obj.has("pt") ? obj.get("pt").getAsString() : obj.has("en") ? obj.get("en").getAsString() : fallback;
		String en = obj.has("en") ? obj.get("en").getAsString() : pt;
		return new String[]{pt, en};
	}

	@Override
	protected void apply(List<Def> defs, ResourceManager manager, ProfilerFiller profiler) {
		current = List.copyOf(defs);
		CMSJ_economy.LOGGER.info("{} evento(s) sazonal(is) carregado(s)", current.size());
	}
}
