package com.cmsj.career;

import com.cmsj.CMSJ_economy;
import com.cmsj.Lang;
import com.cmsj.bank.BankEngine;
import com.cmsj.economy.Economy;
import com.cmsj.market.MarketCatalog;
import com.cmsj.market.MarketData;
import com.cmsj.market.MarketEngine;
import com.cmsj.network.ShopPayloads;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Telas do baú-loja: o painel do dono (com os slots do baú) e a compra por outros jogadores. */
public final class ShopService {
	/** Distância máxima do baú para comprar. */

	/** Menus próprios (mesmos slots de um baú) para o cliente abrir a tela da loja, não a de baú comum. */
	public static final MenuType<ChestMenu> SHOP_3 = Registry.register(BuiltInRegistries.MENU, CMSJ_economy.id("shop_3"),
			new MenuType<>((id, inv) -> new ShopMenu(ShopService.SHOP_3, id, inv, new SimpleContainer(27), 3, ShopMenu::clientAccepts),
					FeatureFlags.VANILLA_SET));
	public static final MenuType<ChestMenu> SHOP_6 = Registry.register(BuiltInRegistries.MENU, CMSJ_economy.id("shop_6"),
			new MenuType<>((id, inv) -> new ShopMenu(ShopService.SHOP_6, id, inv, new SimpleContainer(54), 6, ShopMenu::clientAccepts),
					FeatureFlags.VANILLA_SET));

	private ShopService() {
	}

	public static void register() {
		ServerPlayNetworking.registerGlobalReceiver(ShopPayloads.Command.TYPE, (payload, context) ->
				Lang.run(context.player(), () -> command(context.player(), payload)));
		ServerPlayNetworking.registerGlobalReceiver(ShopPayloads.Create.TYPE, (payload, context) ->
				Lang.run(context.player(), () -> create(context.player(), payload)));
		ServerPlayNetworking.registerGlobalReceiver(ShopPayloads.Buy.TYPE, (payload, context) ->
				Lang.run(context.player(), () -> buy(context.player(), payload)));
		ServerPlayNetworking.registerGlobalReceiver(ShopPayloads.Sell.TYPE, (payload, context) ->
				Lang.run(context.player(), () -> sell(context.player(), payload)));
	}

	// ------------------------------------------------------------------ dono

	public static void openOwner(ServerPlayer player, ServerLevel level, ShopGuard.Found found) {
		Container container = CareerEngine.containerAt(level, found.shop().pos);
		if (container == null) {
			return;
		}
		ShopRules.assignIfMissing(level.getServer(), found.shop(), container);
		sendPanel(player, level, found, container);
		int rows = container.getContainerSize() >= 54 ? 6 : 3;
		MenuType<ChestMenu> type = rows == 6 ? SHOP_6 : SHOP_3;
		Component title = Lang.as(player, () -> Component.literal(Lang.t("Estoque da loja", "Shop stock")));
		player.openMenu(new SimpleMenuProvider((id, inv, p) -> new ShopMenu(type, id, inv, container, rows,
				stack -> ShopRules.accepts(found.shop(), stack)).track(found), title));
	}

	/** Depósito de uma loja de empresa: abre como um baú comum, mas registra quem mexeu. */
	static boolean openStorage(ServerPlayer player, ServerLevel level, ShopGuard.Found found) {
		Container container = found.shop().perks.storage == null ? null : CareerEngine.containerAt(level, found.shop().perks.storage);
		if (container == null) {
			return false;
		}
		int rows = container.getContainerSize() >= 54 ? 6 : 3;
		MenuType<ChestMenu> type = rows == 6 ? MenuType.GENERIC_9x6 : MenuType.GENERIC_9x3;
		Component title = Lang.as(player, () -> Component.literal(Lang.t("Depósito da loja", "Shop storage")));
		player.openMenu(new SimpleMenuProvider((id, inv, p) -> new ShopMenu(type, id, inv, container, rows, stack -> true).track(found), title));
		return true;
	}

	public static void sendPanel(ServerPlayer player, ServerLevel level, ShopGuard.Found found, Container container) {
		CareerData.Shop shop = found.shop();
		MarketData market = MarketEngine.data(level.getServer());
		List<ShopPayloads.PriceRow> prices = new ArrayList<>();
		for (MarketCatalog.Entry entry : MarketCatalog.all()) {
			prices.add(new ShopPayloads.PriceRow(entry.id(), MarketEngine.midPrice(market, entry) * (1.0 + shop.marginFor(entry.id())),
					shop.itemMargins.containsKey(entry.id()) ? shop.marginIndexFor(entry.id()) : -1,
					CareerEngine.customerCap(net.minecraft.core.registries.BuiltInRegistries.ITEM
							.getValue(net.minecraft.resources.Identifier.parse(entry.id())).getDefaultMaxStackSize()),
					entry.sellOnly() ? 0 : MarketEngine.buyPrice(market, entry), MarketEngine.sellPrice(market, entry)));
		}
		long today = shop.history.stream().mapToLong(Long::longValue).sum();
		int status = ShopRules.paused(level.getServer(), found.owner(), shop) ? ShopRules.PAUSED : hasStock(shop, container) ? 0 : 1;
		int careerLevel = found.profile().level();
		List<ShopRanking.Row> ranking = ShopRanking.current(level.getServer());
		com.cmsj.firm.FirmData.Firm firm = com.cmsj.firm.FirmEngine.firmOfShop(level.getServer(), found.owner(), shop);
		ShopPayloads.Panel panel = new ShopPayloads.Panel(shop.id, found.profile().shops.indexOf(shop) + 1,
				found.profile().shops.size(), shop.dimension, shop.pos, status,
				shop.history.isEmpty() ? 0 : shop.history.getLast(), today, shop.revenueTotal, List.copyOf(shop.history),
				2, CareerLevels.extraCustomers(careerLevel), ShopGuard.villageBonus(level, shop.pos),
				ShopGuard.caixaBonus(level, shop.pos), ShopGuard.loyaltyBonus(shop), shop.loyalty,
				shop.margin, shop.sellToPlayers, prices,
				ShopRanking.rankOf(ranking, found.owner()), ranking.size(), found.profile().weekRevenue,
				ShopRanking.hoursLeft(level.getServer()),
				ranking.stream().limit(ShopRanking.TOP).map(ShopRanking.Row::name).toList(),
				ranking.stream().limit(ShopRanking.TOP).map(ShopRanking.Row::revenue).toList(),
				com.cmsj.news.NewsEngine.adBonus(level.getServer(), shop.id),
				firm == null ? "" : firm.name, firm == null ? "" : firm.specialty, com.cmsj.firm.FirmEngine.customerBonus(firm),
				firm == null ? "" : firm.subSpecialty, upgrades(level, found), ShopLand.bonus(level.getServer(), firm, shop));
		ServerPlayNetworking.send(player, panel);
	}

	private static ShopPayloads.Upgrades upgrades(ServerLevel level, ShopGuard.Found found) {
		CareerData.Shop shop = found.shop();
		var category = ShopRules.category(shop);
		int[] slots = ShopRules.slots(level.getServer(), found.owner(), shop);
		ShopUpgrades.Type[] types = ShopUpgrades.Type.values();
		byte[] states = new byte[types.length];
		for (int i = 0; i < types.length; i++) {
			states[i] = (byte) (!shop.perks.owns(types[i]) ? 0 : shop.perks.active(types[i]) ? 1 : 2);
		}
		BlockPos storage = shop.perks.storage;
		int link = storage == null ? 0 : CareerEngine.containerAt(level, storage) == null ? 2 : 1;
		return new ShopPayloads.Upgrades(states, link, storage == null ? BlockPos.ZERO : storage, shop.perks.style,
				shop.perks.offers.stream().map(o -> new ShopPayloads.OfferEdit(o.itemId, o.price, o.left, o.keep)).toList(),
				category == null ? -1 : category.ordinal(), shop.categoryFree, slots[0], slots[1]);
	}

	private static void command(ServerPlayer player, ShopPayloads.Command payload) {
		ShopGuard.Found found = byId(player, payload.shopId());
		if (found == null ||!ShopGuard.canCommand(player, found)
				|| !(player.level() instanceof ServerLevel level)) {
			return;
		}
		CareerData.Shop shop = found.shop();
		switch (payload.op()) {
			case ShopPayloads.OP_MARGIN -> shop.margin = Math.clamp(payload.value(), 0, CareerLevels.SHOP_MARGINS.length - 1);
			case ShopPayloads.OP_TOGGLE_PLAYERS -> shop.sellToPlayers = !shop.sellToPlayers;
			case ShopPayloads.OP_ITEM_MARGIN -> {
				if (MarketCatalog.get(payload.itemId()) == null) {
					return;
				}
				if (payload.value() < 0) {
					shop.itemMargins.remove(payload.itemId());
				} else {
					shop.itemMargins.put(payload.itemId(), Math.clamp(payload.value(), 0, CareerLevels.SHOP_MARGINS.length - 1));
				}
			}
			case ShopPayloads.OP_CATEGORY -> {
				String error = ShopRules.setCategory(player, shop, payload.value());
				if (error != null) {
					player.sendOverlayMessage(Component.literal(error).withStyle(ChatFormatting.RED));
					return;
				}
			}
			case ShopPayloads.OP_CLOSE -> {
				if (!found.owner().equals(player.getUUID()) && !ShopGuard.isOperator(player)) {
					return; // funcionário ou gerente da empresa não fecha a loja de outro
				}
				found.profile().shops.remove(shop);
				ShopGuard.removeLabel(level, shop);
				ShopUpgrades.onClosed(level.getServer(), found.owner(), shop);
				CareerEngine.data(level.getServer()).markDirty();
				player.closeContainer();
				player.sendSystemMessage(Component.literal(Lang.tr("Loja fechada. Os itens continuam no baú."))
						.withStyle(ChatFormatting.GOLD));
				return;
			}
			default -> {
				if (!ShopUpgrades.command(player, found, payload)) {
					return;
				}
			}
		}
		CareerEngine.data(level.getServer()).markDirty();
		Container container = !shop.dimension.equals(level.dimension().identifier().toString()) ? null
				: CareerEngine.containerAt(level, shop.pos);
		if (container != null) {
			if (payload.op() == ShopPayloads.OP_UPGRADE_TOGGLE || payload.op() == ShopPayloads.OP_OFFER_SET) {
				ShopUpgrades.restock(level, shop, container);
			}
			ShopGuard.updateLabel(level, shop, container);
			sendPanel(player, level, found, container);
		}
	}

	/** Botão "Transformar em loja" da tela do baú: registra e já abre o painel do dono. */
	private static void create(ServerPlayer player, ShopPayloads.Create payload) {
		BlockPos pos = payload.pos();
		var types = com.cmsj.market.MarketCategory.values();
		if (payload.category() < 0 || payload.category() >= types.length) {
			return;
		}
		if (!(player.level() instanceof ServerLevel level)
				|| player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 8 * 8) {
			return;
		}
		CareerEngine.Result result = CareerEngine.registerShop(player, pos, types[payload.category()]);
		if (!result.success()) {
			player.sendOverlayMessage(Component.literal(result.message()).withStyle(ChatFormatting.RED));
			return;
		}
		player.closeContainer();
		player.sendSystemMessage(Component.literal(result.message()).withStyle(ChatFormatting.GREEN));
		ShopGuard.Found found = ShopGuard.find(level, pos);
		if (found != null) {
			openOwner(player, level, found);
		}
	}

	static ShopGuard.Found byId(ServerPlayer player, int id) {
		for (var entry : CareerEngine.data(player.level().getServer()).profiles.entrySet()) {
			for (CareerData.Shop shop : entry.getValue().shops) {
				if (shop.id == id) {
					return new ShopGuard.Found(entry.getKey(), entry.getValue(), shop);
				}
			}
		}
		return null;
	}

	static boolean hasStock(CareerData.Shop shop, Container container) {
		for (int slot = 0; slot < container.getContainerSize(); slot++) {
			ItemStack stack = container.getItem(slot);
			if (sells(shop, stack)) {
				return true;
			}
		}
		return false;
	}

	/** Item que a loja vende: do catálogo e "limpo" (sem dano, encantamento ou nome). */
	public static boolean sellable(ItemStack stack) {
		return !stack.isEmpty() && MarketEngine.isSellable(stack, stack.getItem())
				&& MarketCatalog.get(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString()) != null;
	}

	/** {@link #sellable} e não marcado como "guardar" no balcão dessa loja. */
	public static boolean sells(CareerData.Shop shop, ItemStack stack) {
		return sellable(stack) && ShopRules.accepts(shop, stack) && !shop.perks.keeps(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
	}

	// ------------------------------------------------------------------ outros jogadores

	public static void openBuyer(ServerPlayer player, ServerLevel level, ShopGuard.Found found) {
		sendBuyView(player, level, found, true, "", 0);
	}

	private static void sendBuyView(ServerPlayer player, ServerLevel level, ShopGuard.Found found, boolean open,
			String message, int kind) {
		CareerData.Shop shop = found.shop();
		Container container = CareerEngine.containerAt(level, shop.pos);
		List<ShopPayloads.BuyRow> rows = new ArrayList<>();
		int marginPercent = CareerLevels.SHOP_MARGINS[Math.clamp(shop.margin, 0, CareerLevels.SHOP_MARGINS.length - 1)];
		if (container != null) {
			ShopRules.assignIfMissing(level.getServer(), shop, container);
		}
		if (container != null && shop.sellToPlayers) {
			ShopUpgrades.restock(level, shop, container);
			MarketData market = MarketEngine.data(level.getServer());
			Map<Item, Integer> stock = new LinkedHashMap<>();
			for (int slot = 0; slot < container.getContainerSize(); slot++) {
				ItemStack stack = container.getItem(slot);
				if (sells(shop, stack)) {
					stock.merge(stack.getItem(), stack.getCount(), Integer::sum);
				}
			}
			stock.forEach((item, count) -> {
				MarketCatalog.Entry entry = MarketCatalog.get(BuiltInRegistries.ITEM.getKey(item).toString());
				rows.add(new ShopPayloads.BuyRow(new ItemStack(item), count,
						MarketEngine.midPrice(market, entry) * (1.0 + shop.marginFor(entry.id())),
						entry.sellOnly() ? 0 : MarketEngine.buyPriceFor(player, market, entry)));
			});
		}
		ServerPlayNetworking.send(player, new ShopPayloads.BuyView(open, shop.ownerName, shop.pos, marginPercent,
				Economy.getBalance(level.getServer(), player.getUUID()), rows, message, kind,
				shop.sellToPlayers, ShopUpgrades.offersFor(player, level, found)));
	}

	/** Vender ao balcão de compras de uma loja. */
	private static void sell(ServerPlayer player, ShopPayloads.Sell payload) {
		double range = com.cmsj.data.EconomySettings.shops().buyRange();
		if (!(player.level() instanceof ServerLevel level)
				|| player.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(payload.pos())) > range * range) {
			return;
		}
		ShopGuard.Found found = ShopGuard.find(level, payload.pos());
		if (found == null) {
			return;
		}
		var result = ShopUpgrades.sellTo(player, level, found, payload.itemId(), payload.amount());
		sendBuyView(player, level, found, false, result.message(), result.success() ? 1 : 2);
	}

	private static void buy(ServerPlayer player, ShopPayloads.Buy payload) {
		if (!(player.level() instanceof ServerLevel level)) {
			return;
		}
		ShopGuard.Found found = ShopGuard.find(level, payload.pos());
		if (found == null) {
			return;
		}
		CareerData.Shop shop = found.shop();
		if (!shop.sellToPlayers || found.owner().equals(player.getUUID())) {
			sendBuyView(player, level, found, false, Lang.t("Essa loja não vende a jogadores agora.",
					"This shop isn't selling to players right now."), 2);
			return;
		}
		if (player.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(payload.pos())) > com.cmsj.data.EconomySettings.shops().buyRange() * com.cmsj.data.EconomySettings.shops().buyRange()) {
			sendBuyView(player, level, found, false, Lang.t("Chegue mais perto do baú.", "Get closer to the chest."), 2);
			return;
		}
		MarketCatalog.Entry entry = MarketCatalog.get(payload.itemId());
		Container container = CareerEngine.containerAt(level, shop.pos);
		if (entry == null || container == null || !sells(shop, new ItemStack(entry.item()))
				|| ShopRules.paused(level.getServer(), found.owner(), shop)) {
			return;
		}
		Item item = entry.item();
		int available = 0;
		for (int slot = 0; slot < container.getContainerSize(); slot++) {
			ItemStack stack = container.getItem(slot);
			if (MarketEngine.isSellable(stack, item)) {
				available += stack.getCount();
			}
		}
		int amount = Math.min(Math.min(Math.max(1, payload.amount()), available),
				MarketEngine.inventorySpace(player.getInventory(), item));
		String name = new ItemStack(item).getHoverName().getString();
		if (available <= 0) {
			sendBuyView(player, level, found, false, Lang.t("Acabou o estoque desse item.", "That item is sold out."), 2);
			return;
		}
		if (amount <= 0) {
			sendBuyView(player, level, found, false, Lang.tr("Inventário cheio."), 2);
			return;
		}
		double unit = MarketEngine.midPrice(MarketEngine.data(level.getServer()), entry) * (1.0 + shop.marginFor(entry.id()));
		long cost = (long) Math.ceil(unit * amount);
		if (!Economy.add(level.getServer(), player.getUUID(), -cost)) {
			sendBuyView(player, level, found, false, Lang.t("Falta dinheiro no bolso: custa ", "Not enough cash: it costs ")
					+ Economy.format(cost) + ".", 2);
			return;
		}
		// Tira do baú e entrega ao comprador.
		int left = amount;
		for (int slot = 0; slot < container.getContainerSize() && left > 0; slot++) {
			ItemStack stack = container.getItem(slot);
			if (MarketEngine.isSellable(stack, item)) {
				int take = Math.min(left, stack.getCount());
				container.removeItem(slot, take);
				left -= take;
			}
		}
		container.setChanged();
		int toGive = amount;
		while (toGive > 0) {
			int count = Math.min(new ItemStack(item).getMaxStackSize(), toGive);
			ItemStack stack = new ItemStack(item, count);
			toGive -= count;
			if (!player.getInventory().add(stack) && !stack.isEmpty()) {
				player.spawnAtLocation(level, stack);
			}
		}

		com.cmsj.firm.FirmData.Firm firm = com.cmsj.firm.FirmEngine.firmOfShop(level.getServer(), found.owner(), shop);
		if (firm != null) {
			com.cmsj.firm.FirmEngine.credit(level.getServer(), firm, cost);
			ShopWork.sold(level, firm, shop, container, entry.id(), amount, cost, true);
		} else {
			BankEngine.credit(level.getServer(), found.owner(), cost);
		}
		shop.soldTotal += amount;
		shop.revenueTotal += cost;
		shop.pendingRevenue += cost;
		shop.pendingSold += amount;
		CareerEngine.onShopSale(level.getServer(), found.owner(), entry, amount, cost);
		CareerEngine.data(level.getServer()).markDirty();
		ShopUpgrades.restock(level, shop, container);
		ShopGuard.updateLabel(level, shop, container);

		ServerPlayer owner = level.getServer().getPlayerList().getPlayer(found.owner());
		final int sold = amount;
		if (owner != null) {
			Lang.say(owner, () -> Component.literal(Lang.t("[Loja] ", "[Shop] ") + player.getName().getString()
					+ Lang.t(" comprou ", " bought ") + sold + "× " + name + ": ").withStyle(ChatFormatting.GREEN)
					.append(Component.literal("+" + Economy.format(cost)).withStyle(ChatFormatting.GOLD)));
		}
		sendBuyView(player, level, found, false, Lang.t("Comprou ", "Bought ") + amount + "× " + name
				+ Lang.t(" por ", " for ") + Economy.format(cost) + ".", 1);
	}
}
