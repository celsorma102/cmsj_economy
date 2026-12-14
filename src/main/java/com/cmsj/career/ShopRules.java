package com.cmsj.career;

import com.cmsj.Lang;
import com.cmsj.data.EconomySettings;
import com.cmsj.economy.Economy;
import com.cmsj.firm.FirmData;
import com.cmsj.firm.FirmEngine;
import com.cmsj.firm.FirmLevels;
import com.cmsj.land.LandEngine;
import com.cmsj.market.MarketCatalog;
import com.cmsj.market.MarketCategory;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Tipo de mercadoria e limites das lojas. Cada loja aceita e vende uma categoria só. Lojas próprias: até
 * {@link CareerLevels#maxShops}; lojas vinculadas a uma empresa: até {@link FirmLevels#shopLimit}. As que
 * passam do limite (lojas antigas, ou de quem saiu da empresa) ficam paradas, sem perder nada.
 */
public final class ShopRules {
	private ShopRules() {
	}

	/** {@link CareerData.Shop#status} de uma loja acima do limite. */
	public static final int PAUSED = 3;

	// ------------------------------------------------------------------ tipo de mercadoria

	/** Categoria pelo nome salvo, ou null se ainda não foi definida. */
	public static MarketCategory category(CareerData.Shop shop) {
		for (MarketCategory c : MarketCategory.values()) {
			if (c.name().equals(shop.category)) {
				return c;
			}
		}
		return null;
	}

	public static MarketCategory categoryOf(ItemStack stack) {
		MarketCatalog.Entry entry = stack.isEmpty() ? null
				: MarketCatalog.get(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
		return entry == null ? null : entry.category();
	}

	/** O item é do tipo da loja? Loja ainda sem tipo aceita tudo. */
	public static boolean accepts(CareerData.Shop shop, ItemStack stack) {
		MarketCategory c = category(shop);
		return c == null || c == categoryOf(stack);
	}

	/**
	 * Loja sem tipo (de antes dessa regra): usa a categoria que mais aparece no baú. Como não foi o dono que
	 * escolheu, a primeira troca é grátis.
	 */
	public static void assignIfMissing(MinecraftServer server, CareerData.Shop shop, Container container) {
		if (category(shop) != null) {
			return;
		}
		Map<MarketCategory, Integer> count = new EnumMap<>(MarketCategory.class);
		for (int slot = 0; slot < container.getContainerSize(); slot++) {
			MarketCategory c = categoryOf(container.getItem(slot));
			if (c != null) {
				count.merge(c, container.getItem(slot).getCount(), Integer::sum);
			}
		}
		count.entrySet().stream().max(Map.Entry.comparingByValue()).ifPresent(e -> {
			shop.category = e.getKey().name();
			shop.categoryFree = true;
			CareerEngine.data(server).markDirty();
		});
	}

	public static long changePrice() {
		return com.cmsj.tax.TaxState.index(EconomySettings.upgrades().typeChange());
	}

	/** Troca o tipo da loja. Os itens do tipo antigo ficam no baú, mas param de vender. Devolve null ou o erro. */
	static String setCategory(ServerPlayer player, CareerData.Shop shop, int ordinal) {
		if (ordinal < 0 || ordinal >= MarketCategory.values().length) {
			return Lang.t("Tipo inválido.", "Invalid type.");
		}
		MarketCategory next = MarketCategory.values()[ordinal];
		MarketCategory now = category(shop);
		if (next == now) {
			return null;
		}
		long price = now == null || shop.categoryFree ? 0 : changePrice();
		if (price > 0 && LandEngine.charge(player.level().getServer(), player.getUUID(), price, false, "lojas") <= 0) {
			return Lang.t("Dinheiro insuficiente: trocar custa " + Economy.format(price) + ".",
					"Not enough money: changing costs " + Economy.format(price) + ".");
		}
		shop.category = next.name();
		shop.categoryFree = false;
		shop.perks.offers.removeIf(o -> {
			MarketCatalog.Entry entry = MarketCatalog.get(o.itemId);
			return entry != null && entry.category() != next;
		});
		return null;
	}

	// ------------------------------------------------------------------ limites

	/** Lojas do jogador que não são de empresa, da mais antiga para a mais nova. */
	public static List<CareerData.Shop> personal(MinecraftServer server, UUID owner) {
		List<CareerData.Shop> list = new ArrayList<>();
		for (CareerData.Shop shop : CareerEngine.profile(server, owner).shops) {
			if (FirmEngine.firmOfShop(server, owner, shop) == null) {
				list.add(shop);
			}
		}
		list.sort(Comparator.comparingInt(s -> s.id));
		return list;
	}

	/** Lojas vinculadas à empresa, da mais antiga para a mais nova. */
	public static List<CareerData.Shop> linked(MinecraftServer server, FirmData.Firm firm) {
		List<CareerData.Shop> list = new ArrayList<>();
		for (UUID member : firm.members.keySet()) {
			for (CareerData.Shop shop : CareerEngine.profile(server, member).shops) {
				if (shop.company == firm.id) {
					list.add(shop);
				}
			}
		}
		list.sort(Comparator.comparingInt(s -> s.id));
		return list;
	}

	public static int personalLimit(MinecraftServer server, UUID owner) {
		return CareerLevels.maxShops(CareerEngine.profile(server, owner).level());
	}

	/** {usadas, limite} do grupo dessa loja: as da empresa ou as próprias do dono. */
	public static int[] slots(MinecraftServer server, UUID owner, CareerData.Shop shop) {
		FirmData.Firm firm = FirmEngine.firmOfShop(server, owner, shop);
		return firm != null ? new int[] {linked(server, firm).size(), FirmLevels.shopLimit(firm)}
				: new int[] {personal(server, owner).size(), personalLimit(server, owner)};
	}

	/** Acima do limite: só as mais antigas continuam vendendo. */
	public static boolean paused(MinecraftServer server, UUID owner, CareerData.Shop shop) {
		FirmData.Firm firm = FirmEngine.firmOfShop(server, owner, shop);
		return firm != null ? linked(server, firm).indexOf(shop) >= FirmLevels.shopLimit(firm)
				: personal(server, owner).indexOf(shop) >= personalLimit(server, owner);
	}
}
