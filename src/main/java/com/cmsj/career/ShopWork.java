package com.cmsj.career;

import com.cmsj.firm.FirmData;
import com.cmsj.firm.FirmEngine;
import com.cmsj.firm.FirmFinanceEngine;
import com.cmsj.market.MarketEngine;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Trabalho nas lojas de empresa: registro de quem colocou e tirou itens (da loja e do depósito) e a comissão
 * de quem repôs. Cada unidade reposta vale comissão uma vez, quando é vendida. Tirar itens da empresa e
 * colocar de volta não conta: o que saiu vira saldo devedor, que é abatido do que a pessoa repuser depois.
 */
public final class ShopWork {
	private ShopWork() {
	}

	/** Quantidade de cada item no baú. */
	static Map<Item, Integer> count(Container container) {
		Map<Item, Integer> map = new HashMap<>();
		for (int slot = 0; slot < container.getContainerSize(); slot++) {
			var stack = container.getItem(slot);
			if (!stack.isEmpty()) {
				map.merge(stack.getItem(), stack.getCount(), Integer::sum);
			}
		}
		return map;
	}

	/** O jogador mexeu no baú: {@code before} é a contagem de antes do clique. */
	static void moved(ServerPlayer player, UUID owner, CareerData.Shop shop, Map<Item, Integer> before, Container container) {
		Map<Item, Integer> after = count(container);
		if (after.equals(before)) {
			return;
		}
		MinecraftServer server = player.level().getServer();
		FirmData.Firm firm = FirmEngine.firmOfShop(server, owner, shop);
		if (firm == null) {
			return;
		}
		FirmData.Member member = firm.members.get(player.getUUID());
		Map<Item, Integer> delta = new HashMap<>(after);
		before.forEach((item, n) -> delta.merge(item, -n, Integer::sum));
		delta.forEach((item, n) -> {
			if (n == 0) {
				return;
			}
			String id = BuiltInRegistries.ITEM.getKey(item).toString();
			FirmEngine.data(server).log(firm.id, new FirmData.LogEntry(MarketEngine.data(server).totalHours,
					player.getName().getString(), shop.pos.getX() + " " + shop.pos.getY() + " " + shop.pos.getZ(), id, n));
			if (member != null) {
				balance(member, shop, player.getUUID(), id, n);
			}
		});
		FirmEngine.data(server).markDirty();
		CareerEngine.data(server).markDirty();
	}

	private static void balance(FirmData.Member member, CareerData.Shop shop, UUID uuid, String id, int n) {
		Map<UUID, Integer> credits = shop.credits.computeIfAbsent(id, k -> new LinkedHashMap<>());
		int credit = credits.getOrDefault(uuid, 0);
		int debt = member.taken.getOrDefault(id, 0);
		if (n > 0) {
			int pay = Math.min(debt, n);
			debt -= pay;
			credit += n - pay;
		} else {
			int own = Math.min(credit, -n);
			credit -= own;
			debt += -n - own;
		}
		put(credits, uuid, credit);
		put(member.taken, id, debt);
		if (credits.isEmpty()) {
			shop.credits.remove(id);
		}
	}

	private static <K> void put(Map<K, Integer> map, K key, int value) {
		if (value > 0) {
			map.put(key, value);
		} else {
			map.remove(key);
		}
	}

	/**
	 * Venda de {@code amount} unidades, que renderam {@code net} ao caixa: paga a comissão de quem repôs.
	 * {@code removed}: as unidades vendidas já saíram do baú.
	 */
	static void sold(ServerLevel level, FirmData.Firm firm, CareerData.Shop shop, Container container, String id, int amount,
			long net, boolean removed) {
		Map<UUID, Integer> credits = shop.credits.get(id);
		if (firm == null || credits == null || amount <= 0) {
			return;
		}
		Item item = BuiltInRegistries.ITEM.getValue(Identifier.parse(id));
		Container storage = ShopUpgrades.storage(level, shop);
		int stock = count(container).getOrDefault(item, 0) + (removed ? amount : 0)
				+ (storage == null ? 0 : count(storage).getOrDefault(item, 0));
		int left = amount;
		int seen = 0;
		for (UUID uuid : List.copyOf(credits.keySet())) {
			// Nunca mais unidades com comissão do que as que existem (alguém pode ter tirado parte).
			int credit = Math.min(credits.get(uuid), Math.max(0, stock - seen));
			seen += credit;
			int units = Math.min(credit, left);
			left -= units;
			put(credits, uuid, credit - units);
			if (units > 0) {
				FirmFinanceEngine.commission(level.getServer(), firm, uuid, net * units / amount);
			}
		}
		if (credits.isEmpty()) {
			shop.credits.remove(id);
		}
	}
}
