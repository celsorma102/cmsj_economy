package com.cmsj.data;

import com.cmsj.CMSJ_economy;
import com.cmsj.market.MarketCategory;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

import java.io.Reader;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Lê o catálogo do mercado dos datapacks: {@code data/<namespace>/cmsj_economy/market_items/*.json}.
 * <pre>
 * {
 *   "category": "ores",                       // padrão das entradas deste arquivo
 *   "items": {
 *     "minecraft:coal": 60,                   // atalho: só o preço base, em centavos
 *     "minecraft:diamond": { "price": 12000, "buy_premium": 5.0 },
 *     "minecraft:ender_pearl": { "price": 400, "sell_only": true },  // não dá para comprar
 *     "#c:ingots": { "price": 400, "category": "ores" }   // tag: todos os itens dela
 *   },
 *   "remove": [ "minecraft:dirt", "#minecraft:logs" ]
 * }
 * </pre>
 * Um arquivo com o mesmo caminho de outro (ex.: {@code cmsj_economy:ores}) o substitui por inteiro.
 * Aqui só se lê o JSON; as tags são resolvidas depois, em {@link com.cmsj.market.MarketCatalog#load()}.
 */
public final class CatalogLoader extends SimplePreparableReloadListener<CatalogLoader.Raw> {
	public static final Identifier ID = CMSJ_economy.id("market_items");
	private static final String DIRECTORY = "cmsj_economy/market_items";

	/** {@code key}: id do item ou {@code #tag}. {@code source}: arquivo de onde veio, para o log. */
	public record RawItem(String key, MarketCategory category, long price, double buyPremium, boolean sellOnly, String source) {
	}

	public record Raw(List<RawItem> items, List<String> removals) {
		static final Raw EMPTY = new Raw(List.of(), List.of());
	}

	private static Raw current = Raw.EMPTY;

	public static Raw current() {
		return current;
	}

	@Override
	protected Raw prepare(ResourceManager manager, ProfilerFiller profiler) {
		List<RawItem> items = new ArrayList<>();
		List<String> removals = new ArrayList<>();
		Map<Identifier, Resource> files = new TreeMap<>(manager.listResources(DIRECTORY, id -> id.getPath().endsWith(".json")));
		for (Map.Entry<Identifier, Resource> file : files.entrySet()) {
			String source = file.getKey().toString();
			try (Reader reader = file.getValue().openAsReader()) {
				JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
				MarketCategory fileCategory = root.has("category") ? category(root.get("category").getAsString()) : null;
				if (root.has("items")) {
					for (Map.Entry<String, JsonElement> entry : root.getAsJsonObject("items").entrySet()) {
						try {
							items.add(item(entry.getKey(), entry.getValue(), fileCategory, source));
						} catch (Exception e) {
							CMSJ_economy.LOGGER.error("Catálogo ({}): entrada {} inválida, ignorada: {}", source, entry.getKey(), e.getMessage());
						}
					}
				}
				if (root.has("remove")) {
					root.getAsJsonArray("remove").forEach(e -> removals.add(e.getAsString()));
				}
			} catch (Exception e) {
				CMSJ_economy.LOGGER.error("Catálogo: arquivo {} inválido, ignorado: {}", source, e.getMessage());
			}
		}
		return new Raw(List.copyOf(items), List.copyOf(removals));
	}

	@Override
	protected void apply(Raw raw, ResourceManager manager, ProfilerFiller profiler) {
		current = raw;
	}

	private static RawItem item(String key, JsonElement value, MarketCategory fileCategory, String source) {
		long price;
		double premium = 1.0;
		boolean sellOnly = false;
		MarketCategory category = fileCategory;
		if (value.isJsonPrimitive()) {
			price = value.getAsLong();
		} else {
			JsonObject obj = value.getAsJsonObject();
			price = obj.get("price").getAsLong();
			if (obj.has("buy_premium")) {
				premium = obj.get("buy_premium").getAsDouble();
			}
			if (obj.has("sell_only")) {
				sellOnly = obj.get("sell_only").getAsBoolean();
			}
			if (obj.has("category")) {
				category = category(obj.get("category").getAsString());
			}
		}
		if (category == null) {
			throw new IllegalArgumentException(key + " sem categoria");
		}
		if (price <= 0 || premium <= 0) {
			throw new IllegalArgumentException(key + ": preço e buy_premium precisam ser positivos");
		}
		return new RawItem(key, category, price, premium, sellOnly, source);
	}

	private static MarketCategory category(String name) {
		String path = name.contains(":") ? name.substring(name.indexOf(':') + 1) : name;
		try {
			return MarketCategory.valueOf(path.toUpperCase(Locale.ROOT));
		} catch (IllegalArgumentException e) {
			throw new IllegalArgumentException("categoria desconhecida: " + name);
		}
	}
}
