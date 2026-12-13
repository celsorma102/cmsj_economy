package com.cmsj.market;

import com.cmsj.CMSJ_economy;
import com.cmsj.data.CatalogLoader;
import com.cmsj.data.ModTags;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Itens negociáveis e seus preços base, em centavos. Vêm dos datapacks, em
 * {@code data/<namespace>/cmsj_economy/market_items/*.json} (ver {@link CatalogLoader}).
 */
public final class MarketCatalog {
	/**
	 * @param buyPremium multiplicador só no preço de <b>compra</b>: diamante, netherite e itens de outras
	 *                   dimensões custam bem mais para comprar do que rendem ao vender.
	 * @param sellOnly   item que leva direto ao fim de jogo (obsidiana, vara de blaze, pérola do End...):
	 *                   o mercado compra do jogador, mas nunca vende.
	 */
	public record Entry(String id, MarketCategory category, long basePrice, double buyPremium, boolean sellOnly) {
		/** Item de progressão: bloqueado ou com compra encarecida. Recebe o bônus de venda da carreira. */
		public boolean progression() {
			return sellOnly || buyPremium > 1.0;
		}

		/** Preço base de compra antes do spread, contando o ágio de progressão. */
		public double buyBase() {
			return basePrice * buyPremium;
		}

		/**
		 * Quantas unidades movem o preço "uma unidade de pressão". Itens baratos são muito líquidos
		 * (é preciso vender milhares para derrubar o preço), itens caros reagem rápido.
		 */
		public double liquidity() {
			double dollars = Math.max(basePrice / 100.0, 0.01);
			return Math.max(8.0, 640.0 / Math.sqrt(dollars));
		}

		/** Fator multiplicativo por unidade negociada (ver {@link MarketMath}). */
		public double unitFactor() {
			return Math.exp(category.elasticity * MarketEngine.IMPACT / liquidity());
		}

		public Item item() {
			return BuiltInRegistries.ITEM.getValue(Identifier.parse(id));
		}
	}

	private static final Map<String, Entry> ENTRIES = new LinkedHashMap<>();
	private static List<Entry> list = List.of();

	private MarketCatalog() {
	}

	/** Item que leva ao fim de jogo: vitrine, ordens, ofertas e leilões nunca vendem. */
	public static boolean isSellOnly(Item item) {
		Entry entry = ENTRIES.get(BuiltInRegistries.ITEM.getKey(item).toString());
		return entry != null && entry.sellOnly();
	}

	public static Entry get(String id) {
		return ENTRIES.get(id);
	}

	public static List<Entry> all() {
		return list;
	}

	/**
	 * Monta o catálogo a partir dos datapacks ({@link CatalogLoader}). Ordem: primeiro as entradas por
	 * tag, depois as por id (que sempre vencem), depois as remoções e a tag {@code not_sellable}.
	 * Itens que não existem no jogo são ignorados com um aviso no log. Precisa das tags já carregadas:
	 * é chamado quando o servidor inicia e depois de cada {@code /reload}.
	 */
	public static void load() {
		ENTRIES.clear();
		CatalogLoader.Raw raw = CatalogLoader.current();
		for (CatalogLoader.RawItem item : raw.items()) {
			if (item.key().startsWith("#")) {
				TagKey<Item> tag = TagKey.create(Registries.ITEM, Identifier.parse(item.key().substring(1)));
				for (Holder<Item> holder : BuiltInRegistries.ITEM.getTagOrEmpty(tag)) {
					String id = BuiltInRegistries.ITEM.getKey(holder.value()).toString();
					ENTRIES.put(id, new Entry(id, item.category(), item.price(), item.buyPremium(), item.sellOnly()));
				}
			}
		}
		for (CatalogLoader.RawItem item : raw.items()) {
			if (item.key().startsWith("#")) {
				continue;
			}
			Identifier id = Identifier.tryParse(item.key());
			if (id == null || !BuiltInRegistries.ITEM.containsKey(id) || BuiltInRegistries.ITEM.getValue(id) == Items.AIR) {
				CMSJ_economy.LOGGER.warn("Catálogo ({}): item {} não existe, ignorado.", item.source(), item.key());
				continue;
			}
			ENTRIES.put(id.toString(), new Entry(id.toString(), item.category(), item.price(), item.buyPremium(), item.sellOnly()));
		}
		for (String key : raw.removals()) {
			if (key.startsWith("#")) {
				TagKey<Item> tag = TagKey.create(Registries.ITEM, Identifier.parse(key.substring(1)));
				for (Holder<Item> holder : BuiltInRegistries.ITEM.getTagOrEmpty(tag)) {
					ENTRIES.remove(BuiltInRegistries.ITEM.getKey(holder.value()).toString());
				}
			} else {
				Identifier id = Identifier.tryParse(key);
				ENTRIES.remove(id == null ? key : id.toString());
			}
		}
		ENTRIES.values().removeIf(e -> e.item() == Items.AIR || e.item().getDefaultInstance().is(ModTags.NOT_SELLABLE));
		List<Entry> sorted = new ArrayList<>(ENTRIES.values());
		sorted.sort(Comparator.comparingInt(e -> e.category().ordinal())); // estável: mantém a ordem dos arquivos
		ENTRIES.clear();
		sorted.forEach(e -> ENTRIES.put(e.id(), e));
		list = Collections.unmodifiableList(sorted);
	}
}
