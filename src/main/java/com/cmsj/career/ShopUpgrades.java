package com.cmsj.career;

import com.cmsj.Lang;
import com.cmsj.bank.BankEngine;
import com.cmsj.data.EconomySettings;
import com.cmsj.data.ModTags;
import com.cmsj.economy.Economy;
import com.cmsj.firm.FirmData;
import com.cmsj.firm.FirmEngine;
import com.cmsj.land.LandData;
import com.cmsj.land.LandEngine;
import com.cmsj.market.MarketCatalog;
import com.cmsj.market.MarketEngine;
import com.cmsj.network.ShopPayloads;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Melhorias de loja, compradas uma vez por loja e com botão de ligar e desligar: depósito (baú extra que
 * repõe o estoque), fachada (estilos do letreiro) e balcão de compras (a loja compra itens de jogadores).
 */
public final class ShopUpgrades {
	private ShopUpgrades() {
	}

	public enum Type {
		STORAGE, FACADE, COUNTER;

		public String label() {
			return switch (this) {
				case STORAGE -> Lang.t("Depósito", "Storage");
				case FACADE -> Lang.t("Fachada", "Storefront");
				case COUNTER -> Lang.t("Balcão de compras", "Buying counter");
			};
		}

		/** Preço com a correção monetária. */
		public long cost() {
			var s = EconomySettings.upgrades();
			return com.cmsj.tax.TaxState.index(switch (this) {
				case STORAGE -> s.storage();
				case FACADE -> s.facade();
				case COUNTER -> s.counter();
			});
		}
	}

	/** Estilo do letreiro: cor do nome, fundo (ARGB) e enfeite dos dois lados. */
	public record Style(String pt, String en, int title, int background, String ornament) {
		public String label() {
			return Lang.t(pt, en);
		}
	}

	/** O primeiro é o letreiro de quem não tem a melhoria. */
	public static final List<Style> STYLES = List.of(
			new Style("Padrão", "Default", 0xFFAA00, 0x55000000, "$"),
			new Style("Esmeralda", "Emerald", 0x55FF9A, 0xB00B3D24, "◆"),
			new Style("Rubi", "Ruby", 0xFF7A7A, 0xB0450F14, "♥"),
			new Style("Oceano", "Ocean", 0x7FD8FF, 0xB00B2B4D, "≈"),
			new Style("Ametista", "Amethyst", 0xD9A6FF, 0xB02E1650, "✦"),
			new Style("Real", "Royal", 0xFFD95A, 0xB03D2A00, "♛"),
			new Style("Noite", "Night", 0xFFFFFF, 0xD0101018, "★"),
			new Style("Natureza", "Nature", 0xC8F08F, 0xB02A3A12, "❀"));

	/** O balcão compra {@code left} unidades do item. {@code keep}: guardar (a loja não revende esse item). */
	public static final class Offer {
		static final Codec<Offer> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.fieldOf("item").forGetter(o -> o.itemId),
				Codec.LONG.fieldOf("price").forGetter(o -> o.price),
				Codec.INT.fieldOf("left").forGetter(o -> o.left),
				Codec.BOOL.optionalFieldOf("keep", false).forGetter(o -> o.keep)
		).apply(i, Offer::new));

		public final String itemId;
		/** Centavos por unidade. */
		public long price;
		public int left;
		public boolean keep;

		public Offer(String itemId, long price, int left, boolean keep) {
			this.itemId = itemId;
			this.price = price;
			this.left = left;
			this.keep = keep;
		}
	}

	/** O que uma loja já comprou e como está configurado. Vazio na maioria das lojas. */
	public static final class Perks {
		static final Codec<Perks> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.unboundedMap(Codec.STRING, Codec.LONG).optionalFieldOf("paid", Map.of()).forGetter(p -> p.paid),
				Codec.STRING.listOf().optionalFieldOf("off", List.of()).forGetter(p -> List.copyOf(p.off)),
				BlockPos.CODEC.optionalFieldOf("storage").forGetter(p -> Optional.ofNullable(p.storage)),
				Codec.INT.optionalFieldOf("style", 1).forGetter(p -> p.style),
				Offer.CODEC.listOf().optionalFieldOf("offers", List.of()).forGetter(p -> p.offers)
		).apply(i, Perks::new));

		/** Melhoria → quanto foi pago. */
		final Map<String, Long> paid = new HashMap<>();
		final Set<String> off = new HashSet<>();
		/** Baú do depósito, na mesma dimensão da loja. */
		public BlockPos storage;
		public int style = 1;
		public final List<Offer> offers = new ArrayList<>();

		public Perks() {
		}

		private Perks(Map<String, Long> paid, List<String> off, Optional<BlockPos> storage, int style, List<Offer> offers) {
			this.paid.putAll(paid);
			this.off.addAll(off);
			this.storage = storage.orElse(null);
			this.style = style;
			this.offers.addAll(offers);
		}

		public boolean owns(Type type) {
			return paid.containsKey(type.name());
		}

		public boolean active(Type type) {
			return owns(type) && !off.contains(type.name());
		}

		public Offer offer(String itemId) {
			for (Offer o : offers) {
				if (o.itemId.equals(itemId)) {
					return o;
				}
			}
			return null;
		}

		/** Item que a loja só guarda: não vai para clientes nem para outros jogadores. */
		public boolean keeps(String itemId) {
			Offer o = offer(itemId);
			return o != null && o.keep;
		}

		public Style currentStyle() {
			return active(Type.FACADE) ? STYLES.get(Math.clamp(style, 0, STYLES.size() - 1)) : STYLES.getFirst();
		}
	}

	/** Distância máxima entre a loja e o depósito. */
	public static final int STORAGE_RANGE = 8;
	public static final int OFFER_MAX = 9999;
	private static final long PRICE_MAX = 100_000_000L;
	private static final long LINK_MILLIS = 60_000;

	/** Quem clicou em "Escolher depósito" e ainda não clicou no baú. */
	private record Link(int shopId, long until) {
	}

	private static final Map<UUID, Link> LINKING = new HashMap<>();

	// ------------------------------------------------------------------ painel do dono

	private static void tell(ServerPlayer player, String message, boolean good) {
		player.sendOverlayMessage(Component.literal(message).withStyle(good ? ChatFormatting.GREEN : ChatFormatting.RED));
	}

	/** Comandos de melhoria vindos do painel (quem chama já conferiu a permissão). Diz se algo mudou. */
	static boolean command(ServerPlayer player, ShopGuard.Found found, ShopPayloads.Command payload) {
		CareerData.Shop shop = found.shop();
		Perks perks = shop.perks;
		Type[] types = Type.values();
		switch (payload.op()) {
			case ShopPayloads.OP_UPGRADE_BUY -> {
				return payload.value() >= 0 && payload.value() < types.length && buy(player, found, types[payload.value()]);
			}
			case ShopPayloads.OP_UPGRADE_TOGGLE -> {
				if (payload.value() < 0 || payload.value() >= types.length || !perks.owns(types[payload.value()])) {
					return false;
				}
				String name = types[payload.value()].name();
				if (!perks.off.remove(name)) {
					perks.off.add(name);
				}
				return true;
			}
			case ShopPayloads.OP_STYLE -> {
				if (!perks.owns(Type.FACADE)) {
					return false;
				}
				perks.style = Math.floorMod(payload.value(), STYLES.size());
				return true;
			}
			case ShopPayloads.OP_STORAGE_PICK -> {
				if (!perks.owns(Type.STORAGE)) {
					return false;
				}
				LINKING.put(player.getUUID(), new Link(shop.id, System.currentTimeMillis() + LINK_MILLIS));
				player.closeContainer();
				tell(player, Lang.t("Clique no baú do depósito (até " + STORAGE_RANGE + " blocos da loja).",
						"Click the storage chest (within " + STORAGE_RANGE + " blocks of the shop)."), true);
				return false;
			}
			case ShopPayloads.OP_OFFER_SET -> {
				return setOffer(player, shop, payload.itemId());
			}
			case ShopPayloads.OP_OFFER_REMOVE -> {
				return perks.offers.removeIf(o -> o.itemId.equals(payload.itemId()));
			}
			default -> {
				return false;
			}
		}
	}

	private static boolean buy(ServerPlayer player, ShopGuard.Found found, Type type) {
		MinecraftServer server = player.level().getServer();
		if (found.shop().perks.owns(type)) {
			return false;
		}
		if (!found.owner().equals(player.getUUID())) {
			tell(player, Lang.t("Só quem abriu a loja compra melhorias.", "Only the shop's owner can buy upgrades."), false);
			return false;
		}
		long price = type.cost();
		if (price > 0 && LandEngine.charge(server, player.getUUID(), price, false, "melhorias") <= 0) {
			tell(player, Lang.t("Dinheiro insuficiente: custa " + Economy.format(price) + " (conta + bolso).",
					"Not enough money: it costs " + Economy.format(price) + " (account + pocket)."), false);
			return false;
		}
		found.shop().perks.paid.put(type.name(), price);
		player.sendSystemMessage(Component.literal(Lang.t("[Loja] ", "[Shop] ") + type.label()
				+ Lang.t(": comprado por ", ": bought for ") + Economy.format(price) + ".").withStyle(ChatFormatting.GREEN));
		return true;
	}

	/** {@code text} = "item|preço em centavos|quantidade|guardar (0 ou 1)". */
	private static boolean setOffer(ServerPlayer player, CareerData.Shop shop, String text) {
		String[] parts = text.split("\\|");
		if (parts.length != 4 || !shop.perks.owns(Type.COUNTER) || MarketCatalog.get(parts[0]) == null) {
			return false;
		}
		if (!ShopRules.accepts(shop, new ItemStack(MarketCatalog.get(parts[0]).item()))) {
			tell(player, Lang.t("O balcão só compra itens do tipo da loja.", "The counter only buys items of the shop's type."), false);
			return false;
		}
		long price;
		int left;
		try {
			price = Long.parseLong(parts[1]);
			left = Integer.parseInt(parts[2]);
		} catch (NumberFormatException e) {
			return false;
		}
		if (price <= 0 || price > PRICE_MAX || left < 0) {
			return false;
		}
		left = Math.min(left, OFFER_MAX);
		boolean keep = parts[3].equals("1");
		Offer offer = shop.perks.offer(parts[0]);
		if (offer != null) {
			offer.price = price;
			offer.left = left;
			offer.keep = keep;
			return true;
		}
		if (shop.perks.offers.size() >= EconomySettings.upgrades().counterOffers()) {
			tell(player, Lang.t("O balcão já está com todas as ofertas usadas.", "The counter has no free offer slots."), false);
			return false;
		}
		shop.perks.offers.add(new Offer(parts[0], price, left, keep));
		return true;
	}

	/** A loja fechou: devolve ao dono parte do que foi pago nas melhorias. */
	static void onClosed(MinecraftServer server, UUID owner, CareerData.Shop shop) {
		long paid = shop.perks.paid.values().stream().mapToLong(Long::longValue).sum();
		long back = Math.round(paid * EconomySettings.land().refund());
		shop.perks.paid.clear();
		if (back <= 0) {
			return;
		}
		BankEngine.credit(server, owner, back);
		com.cmsj.tax.TaxEngine.flow(server, "melhorias", back);
		ServerPlayer player = server.getPlayerList().getPlayer(owner);
		if (player != null) {
			Lang.say(player, () -> Component.literal(Lang.t("[Loja] Melhorias devolvidas: +" + Economy.format(back) + " na conta.",
					"[Shop] Upgrades refunded: +" + Economy.format(back) + " to your account.")).withStyle(ChatFormatting.GOLD));
		}
	}

	// ------------------------------------------------------------------ depósito

	/** Se o jogador está escolhendo o depósito, tenta usar esse baú. Devolve se o clique foi consumido. */
	static boolean tryLink(ServerPlayer player, ServerLevel level, BlockPos clicked) {
		Link link = LINKING.get(player.getUUID());
		if (link == null) {
			return false;
		}
		if (System.currentTimeMillis() > link.until()) {
			LINKING.remove(player.getUUID());
			return false;
		}
		if (!level.getBlockState(clicked).is(ModTags.SHOP_CONTAINERS) || CareerEngine.containerAt(level, clicked) == null) {
			return false;
		}
		LINKING.remove(player.getUUID()); // um clique por pedido, certo ou errado
		ShopGuard.Found found = ShopService.byId(player, link.shopId());
		if (found == null || !found.shop().perks.owns(Type.STORAGE) || !ShopGuard.canCommand(player, found)) {
			return true;
		}
		CareerData.Shop shop = found.shop();
		BlockPos pos = CareerEngine.canonicalPos(level, clicked);
		LandData.Plot plot = LandEngine.plotAt(level, pos);
		ShopGuard.Found other = ShopGuard.findStorage(level, pos);
		String error = null;
		if (!shop.dimension.equals(level.dimension().identifier().toString()) || !shop.pos.closerThan(pos, STORAGE_RANGE + 0.5)) {
			error = Lang.t("Longe demais: o depósito fica a até " + STORAGE_RANGE + " blocos da loja.",
					"Too far: the storage must be within " + STORAGE_RANGE + " blocks of the shop.");
		} else if (ShopGuard.find(level, pos) != null || (other != null && other.shop() != shop)) {
			error = Lang.t("Esse baú já é uma loja ou o depósito de outra.", "That chest is already a shop or another shop's storage.");
		} else if (plot != null && !LandEngine.canUse(player, plot)) {
			error = Lang.t("Esse baú está no terreno de outro jogador.", "That chest is on another player's land.");
		}
		if (error != null) {
			tell(player, error, false);
			return true;
		}
		shop.perks.storage = pos;
		CareerEngine.data(level.getServer()).markDirty();
		Container container = CareerEngine.containerAt(level, shop.pos);
		if (container != null) {
			restock(level, shop, container);
			ShopGuard.updateLabel(level, shop, container);
		}
		tell(player, Lang.t("Depósito ligado à loja. Agora ele fica trancado, como ela.",
				"Storage linked to the shop. It is now locked, like the shop."), true);
		return true;
	}

	/** Baú do depósito, se a melhoria está ligada e o baú ainda existe. */
	static Container storage(ServerLevel level, CareerData.Shop shop) {
		// Se o depósito virou a outra metade do baú da loja (baú duplo), os dois são o mesmo: não conta.
		return shop.perks.active(Type.STORAGE) && shop.perks.storage != null
				&& !CareerEngine.canonicalPos(level, shop.perks.storage).equals(CareerEngine.canonicalPos(level, shop.pos))
				? CareerEngine.containerAt(level, shop.perks.storage) : null;
	}

	/**
	 * Completa o estoque da loja com o que há no depósito. Cada item vai até 2 pilhas (ou 4 unidades, se não
	 * empilha), para um item só não ocupar o baú inteiro.
	 */
	static void restock(ServerLevel level, CareerData.Shop shop, Container container) {
		Container storage = storage(level, shop);
		if (storage == null) {
			return;
		}
		Map<Item, Integer> have = new HashMap<>();
		for (int slot = 0; slot < container.getContainerSize(); slot++) {
			ItemStack stack = container.getItem(slot);
			if (ShopService.sells(shop, stack)) {
				have.merge(stack.getItem(), stack.getCount(), Integer::sum);
			}
		}
		boolean moved = false;
		for (int slot = 0; slot < storage.getContainerSize(); slot++) {
			ItemStack stack = storage.getItem(slot);
			if (!ShopService.sells(shop, stack)) {
				continue;
			}
			Item item = stack.getItem();
			int target = stack.getMaxStackSize() == 1 ? 4 : stack.getMaxStackSize() * 2;
			int now = have.getOrDefault(item, 0);
			int amount = Math.min(stack.getCount(), target - now);
			if (amount <= 0) {
				continue;
			}
			int put = amount - insert(container, item, amount);
			if (put > 0) {
				storage.removeItem(slot, put);
				have.put(item, now + put);
				moved = true;
			}
		}
		if (moved) {
			storage.setChanged();
			container.setChanged();
		}
	}

	/** Põe itens comuns no baú. Devolve quantos não couberam. */
	private static int insert(Container container, Item item, int amount) {
		ItemStack template = new ItemStack(item);
		int max = Math.min(template.getMaxStackSize(), container.getMaxStackSize());
		for (int pass = 0; pass < 2; pass++) { // primeiro completa pilhas, depois usa espaços vazios
			for (int slot = 0; slot < container.getContainerSize() && amount > 0; slot++) {
				ItemStack stack = container.getItem(slot);
				if (pass == 0 && ItemStack.isSameItemSameComponents(stack, template) && stack.getCount() < max) {
					int put = Math.min(amount, max - stack.getCount());
					stack.grow(put);
					amount -= put;
				} else if (pass == 1 && stack.isEmpty()) {
					int put = Math.min(amount, max);
					container.setItem(slot, new ItemStack(item, put));
					amount -= put;
				}
			}
		}
		return amount;
	}

	private static int space(Container container, Item item) {
		ItemStack template = new ItemStack(item);
		int max = Math.min(template.getMaxStackSize(), container.getMaxStackSize());
		int space = 0;
		for (int slot = 0; slot < container.getContainerSize(); slot++) {
			ItemStack stack = container.getItem(slot);
			if (stack.isEmpty()) {
				space += max;
			} else if (ItemStack.isSameItemSameComponents(stack, template)) {
				space += Math.max(0, max - stack.getCount());
			}
		}
		return space;
	}

	// ------------------------------------------------------------------ balcão de compras

	/** Dinheiro que paga as compras do balcão: o caixa da empresa ou a conta corrente do dono. */
	private static long funds(MinecraftServer server, UUID owner, FirmData.Firm firm) {
		return firm != null ? (firm.finance.loanDebt > 0 ? 0 : Math.max(0, firm.cash)) : BankEngine.data(server).account(owner);
	}

	/**
	 * Preço pago agora. Com o caixa de uma empresa há um teto (3× o preço justo, ou o preço de compra no
	 * mercado): senão dava para tirar dinheiro dela, sem a taxa de saque, vendendo terra por uma fortuna.
	 */
	private static long unitPrice(MinecraftServer server, FirmData.Firm firm, Offer offer, MarketCatalog.Entry entry) {
		if (firm == null) {
			return offer.price;
		}
		var market = MarketEngine.data(server);
		double cap = Math.max(3 * MarketEngine.midPrice(market, entry), entry.sellOnly() ? 0 : MarketEngine.buyPrice(market, entry));
		return Math.min(offer.price, Math.max(1, (long) Math.ceil(cap)));
	}

	/** O que o balcão compra agora desse jogador. Vazio se está desligado ou se ele é da casa. */
	static List<ShopPayloads.OfferRow> offersFor(ServerPlayer player, ServerLevel level, ShopGuard.Found found) {
		CareerData.Shop shop = found.shop();
		List<ShopPayloads.OfferRow> rows = new ArrayList<>();
		if (!shop.perks.active(Type.COUNTER) || found.owner().equals(player.getUUID())
				|| ShopRules.paused(level.getServer(), found.owner(), shop)) {
			return rows;
		}
		MinecraftServer server = level.getServer();
		FirmData.Firm firm = FirmEngine.firmOfShop(server, found.owner(), shop);
		if (firm != null && firm.members.containsKey(player.getUUID())) {
			return rows;
		}
		Container container = CareerEngine.containerAt(level, shop.pos);
		Container storage = storage(level, shop);
		if (container == null) {
			return rows;
		}
		long funds = funds(server, found.owner(), firm);
		for (Offer offer : shop.perks.offers) {
			MarketCatalog.Entry entry = MarketCatalog.get(offer.itemId);
			if (entry == null || offer.left <= 0 || !ShopRules.accepts(shop, new ItemStack(entry.item()))) {
				continue;
			}
			long unit = unitPrice(server, firm, offer, entry);
			long fits = space(container, entry.item()) + (storage == null ? 0 : space(storage, entry.item()));
			int wanted = (int) Math.min(offer.left, Math.min(fits, funds / unit));
			rows.add(new ShopPayloads.OfferRow(new ItemStack(entry.item()), wanted,
					MarketEngine.countSellable(player.getInventory(), entry.item()), unit,
					MarketEngine.sellPrice(MarketEngine.data(server), entry)));
		}
		return rows;
	}

	/** Há algo no balcão para quem clica no baú? */
	static boolean counterOpen(CareerData.Shop shop) {
		return shop.perks.active(Type.COUNTER) && shop.perks.offers.stream().anyMatch(o -> o.left > 0);
	}

	/** Um jogador vende ao balcão. Quem chama já conferiu a loja e a distância. Devolve a mensagem e se deu certo. */
	static LandEngine.Result sellTo(ServerPlayer player, ServerLevel level, ShopGuard.Found found, String itemId, int requested) {
		MinecraftServer server = level.getServer();
		CareerData.Shop shop = found.shop();
		MarketCatalog.Entry entry = MarketCatalog.get(itemId);
		ShopPayloads.OfferRow row = entry == null ? null : offersFor(player, level, found).stream()
				.filter(r -> r.stack().getItem() == entry.item()).findFirst().orElse(null);
		Offer offer = shop.perks.offer(itemId);
		if (row == null || offer == null) {
			return new LandEngine.Result(false, Lang.t("O balcão não compra mais esse item.", "The counter no longer buys that item."));
		}
		int amount = Math.min(Math.max(1, requested), Math.min(row.wanted(), row.have()));
		if (amount <= 0) {
			return new LandEngine.Result(false, row.have() <= 0
					? Lang.t("Você não tem esse item (sem dano nem encantamento).", "You don't have that item (undamaged, unenchanted).")
					: Lang.t("A loja está sem dinheiro ou sem espaço para comprar agora.", "The shop has no money or no room to buy right now."));
		}
		long total = row.unit() * amount;
		if (!Economy.add(server, player.getUUID(), total)) {
			return new LandEngine.Result(false, Lang.t("Seu bolso não comporta mais dinheiro.", "Your pocket can't hold more money."));
		}
		FirmData.Firm firm = FirmEngine.firmOfShop(server, found.owner(), shop);
		if (firm != null) {
			firm.cash -= total;
			FirmEngine.data(server).markDirty();
		} else {
			var bank = BankEngine.data(server);
			bank.accounts.put(found.owner(), bank.account(found.owner()) - total);
			bank.markDirty();
		}
		MarketEngine.removeSellable(player.getInventory(), entry.item(), amount);
		Container container = CareerEngine.containerAt(level, shop.pos);
		Container storage = storage(level, shop);
		int rest = amount;
		if (storage != null) {
			rest = insert(storage, entry.item(), rest);
			storage.setChanged();
		}
		insert(container, entry.item(), rest);
		container.setChanged();
		offer.left -= amount;
		restock(level, shop, container);
		CareerEngine.data(server).markDirty();
		ShopGuard.updateLabel(level, shop, container);

		String name = new ItemStack(entry.item()).getHoverName().getString();
		ServerPlayer owner = server.getPlayerList().getPlayer(found.owner());
		if (owner != null) {
			int left = offer.left;
			Lang.say(owner, () -> Component.literal(Lang.t("[Balcão] ", "[Counter] ") + player.getName().getString()
					+ Lang.t(" vendeu ", " sold ") + amount + "× " + name + ": ").withStyle(ChatFormatting.AQUA)
					.append(Component.literal("-" + Economy.format(total)).withStyle(ChatFormatting.GOLD))
					.append(Component.literal(left > 0 ? Lang.t(" (faltam ", " (") + left + Lang.t(")", " to go)")
							: Lang.t(" (oferta completa)", " (offer filled)")).withStyle(ChatFormatting.GRAY)));
		}
		return new LandEngine.Result(true, Lang.t("Vendeu ", "Sold ") + amount + "× " + name + Lang.t(" por ", " for ") + Economy.format(total) + ".");
	}
}
