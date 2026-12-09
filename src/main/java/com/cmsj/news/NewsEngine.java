package com.cmsj.news;

import com.cmsj.Lang;
import com.cmsj.bank.BankData;
import com.cmsj.bank.BankEngine;
import com.cmsj.career.CareerData;
import com.cmsj.career.CareerEngine;
import com.cmsj.career.ShopRanking;
import com.cmsj.economy.Economy;
import com.cmsj.market.AuctionData;
import com.cmsj.market.AuctionEngine;
import com.cmsj.market.MarketCatalog;
import com.cmsj.market.MarketCategory;
import com.cmsj.market.MarketData;
import com.cmsj.market.MarketEngine;
import com.cmsj.market.MarketEvent;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Gazeta do Mercado: um jornal por dia de jogo. A manchete traz o boato do evento de amanhã (que às
 * vezes é falso); a edição completa, paga, traz os números de ontem, a Bolsa e a vitrine. Os
 * classificados mostram as lojas dos jogadores, e quem paga um anúncio ganha destaque e clientes.
 */
public final class NewsEngine {
	/** Boatos verdadeiros vêm de fonte confiável 70% das vezes; falsos, 34%. */
	private static final double TRUE_RELIABLE = 0.70;
	private static final double FAKE_RELIABLE = 0.34;
	private static final RandomSource RANDOM = RandomSource.create();

	private NewsEngine() {
	}

	public static NewsData data(MinecraftServer server) {
		return server.getDataStorage().computeIfAbsent(NewsData.TYPE);
	}

	public static void register() {
		NewsPayloads.register();
		ServerPlayNetworking.registerGlobalReceiver(NewsPayloads.Action.TYPE, (payload, context) ->
				Lang.run(context.player(), () -> action(context.player(), payload)));
	}

	// ------------------------------------------------------------------ virada do dia

	/**
	 * Chamado pelo mercado na virada do dia, antes de zerar as vendas do dia: começa o evento que o
	 * boato verdadeiro anunciou, fecha a edição de ontem e sorteia o boato de amanhã.
	 */
	public static void newDay(MinecraftServer server, MarketData market, boolean notify) {
		NewsData news = data(server);
		MarketEvent announced = parse(news.rumorEvent);
		if (announced != null) {
			boolean active = market.events.stream().anyMatch(a -> a.event == announced);
			if (news.rumorTrue && !active && market.events.size() < com.cmsj.data.EconomySettings.market().maxEvents()) {
				MarketEngine.startEvent(server, market, announced, notify);
			} else if (!news.rumorTrue && notify) {
				MarketEngine.broadcast(server, () -> Component.literal(Lang.t("[Gazeta] O boato não se confirmou: ",
						"[Gazette] The rumor didn't pan out: ")).withStyle(ChatFormatting.GRAY)
						.append(Component.literal(announced.title()).withStyle(ChatFormatting.WHITE))
						.append(Component.literal(Lang.t(" não aconteceu.", " didn't happen.")).withStyle(ChatFormatting.GRAY)));
			}
		}
		// No aquecimento do mundo novo (notify falso) os outros sistemas ainda não existem: só o boato.
		if (notify) {
			news.edition = buildEdition(server, market);
			news.paid.clear();
		}
		rollRumor(market, news);
		news.ads.values().removeIf(end -> end <= market.totalHours);
		news.markDirty();
		if (notify) {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				Lang.say(player, () -> announcement(news, market.totalHours / MarketEngine.HOURS_PER_DAY));
			}
		}
	}

	private static void rollRumor(MarketData market, NewsData news) {
		List<MarketEvent> candidates = new ArrayList<>(List.of(MarketEvent.values()));
		market.events.forEach(a -> candidates.remove(a.event));
		news.rumorEvent = "";
		news.rumorTrue = false;
		if (candidates.isEmpty()) {
			return;
		}
		MarketEvent event = candidates.get(RANDOM.nextInt(candidates.size()));
		if (market.events.size() < com.cmsj.data.EconomySettings.market().maxEvents() && RANDOM.nextDouble() < com.cmsj.data.EconomySettings.market().eventChance()) {
			news.rumorEvent = event.name();
			news.rumorTrue = true;
			news.rumorSource = RANDOM.nextDouble() < TRUE_RELIABLE ? NewsData.SOURCE_RELIABLE : NewsData.SOURCE_TAVERN;
		} else if (RANDOM.nextDouble() < com.cmsj.data.EconomySettings.news().fakeRumorChance()) {
			news.rumorEvent = event.name();
			news.rumorSource = RANDOM.nextDouble() < FAKE_RELIABLE ? NewsData.SOURCE_RELIABLE : NewsData.SOURCE_TAVERN;
		}
	}

	static MarketEvent parse(String name) {
		if (name == null || name.isEmpty()) {
			return null;
		}
		try {
			return MarketEvent.valueOf(name);
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	/** Números de ontem: maiores altas e quedas, mais negociado, setor, Bolsa. */
	private static NewsData.Edition buildEdition(MinecraftServer server, MarketData market) {
		List<NewsData.Mover> movers = new ArrayList<>();
		Map<MarketCategory, double[]> sectors = new EnumMap<>(MarketCategory.class);
		String mostSold = "";
		int mostSoldAmount = 0;
		for (MarketCatalog.Entry entry : MarketCatalog.all()) {
			MarketData.ItemState state = market.items.get(entry.id());
			if (state == null) {
				continue;
			}
			double change = change24(state.history);
			if (!Double.isNaN(change)) {
				movers.add(new NewsData.Mover(entry.id(), change));
				double[] acc = sectors.computeIfAbsent(entry.category(), c -> new double[2]);
				acc[0] += change;
				acc[1]++;
			}
			int traded = state.soldToday + state.boughtToday;
			if (traded > mostSoldAmount) {
				mostSoldAmount = traded;
				mostSold = entry.id();
			}
		}
		movers.sort(Comparator.comparingDouble(NewsData.Mover::change));
		List<NewsData.Mover> losers = movers.stream().filter(m -> m.change() < -0.005).limit(3).toList();
		List<NewsData.Mover> gainers = movers.reversed().stream().filter(m -> m.change() > 0.005).limit(3).toList();
		String sector = "";
		double sectorChange = 0;
		for (var e : sectors.entrySet()) {
			double avg = e.getValue()[0] / e.getValue()[1];
			if (Math.abs(avg) > Math.abs(sectorChange)) {
				sectorChange = avg;
				sector = e.getKey().name();
			}
		}

		BankData bank = BankEngine.data(server);
		String stock = "";
		double stockChange = 0;
		String dividend = "";
		double dividendYield = 0;
		BankData.Company watch = null;
		for (BankData.Company c : bank.companies) {
			double change = change24(c.history);
			if (!Double.isNaN(change) && (stock.isEmpty() || change > stockChange)) {
				stock = c.name;
				stockChange = change;
			}
			double yield = BankEngine.effectiveYield(c);
			if (yield > dividendYield) {
				dividendYield = yield;
				dividend = c.name;
			}
			// Dica: a mais barata em relação ao valor "justo" (tende a subir). Nem sempre acerta.
			if (watch == null || c.dev < watch.dev) {
				watch = c;
			}
		}
		if (!bank.companies.isEmpty() && RANDOM.nextDouble() < 0.3) {
			watch = bank.companies.get(RANDOM.nextInt(bank.companies.size()));
		}
		return new NewsData.Edition(Math.max(1, market.totalHours / MarketEngine.HOURS_PER_DAY), gainers, losers, mostSold,
				mostSoldAmount, sector, sectorChange, stock, stockChange, dividend, dividendYield,
				watch == null ? "" : watch.name);
	}

	/** Variação nas últimas 24 horas de uma série horária, ou NaN se não houver dados. */
	private static double change24(List<Float> history) {
		if (history.size() < MarketEngine.HOURS_PER_DAY + 1) {
			return Double.NaN;
		}
		double now = history.getLast();
		double before = history.get(history.size() - 1 - MarketEngine.HOURS_PER_DAY);
		return before <= 0 ? Double.NaN : now / before - 1.0;
	}

	// ------------------------------------------------------------------ chat

	private static Component announcement(NewsData news, long day) {
		MutableComponent msg = Component.literal(Lang.t("[Gazeta] Saiu a edição do dia " + day + "! ",
				"[Gazette] Day " + day + " edition is out! ")).withStyle(ChatFormatting.GOLD);
		MarketEvent rumor = parse(news.rumorEvent);
		if (rumor != null) {
			msg.append(Component.literal(Lang.t("Boato: ", "Rumor: ") + rumor.title() + ". ").withStyle(ChatFormatting.WHITE));
		} else {
			msg.append(Component.literal(Lang.t("Dia calmo no mercado. ", "A quiet day at the market. ")).withStyle(ChatFormatting.GRAY));
		}
		return msg.append(readLink());
	}

	private static Component readLink() {
		return Component.literal(Lang.t("[Ler]", "[Read]")).withStyle(style -> style
				.withColor(ChatFormatting.AQUA).withUnderlined(true)
				.withClickEvent(new ClickEvent.RunCommand("/jornal"))
				.withHoverEvent(new HoverEvent.ShowText(Component.literal(Lang.t("Abrir o jornal", "Open the newspaper")))));
	}

	/** Ao entrar: lembra que há jornal novo, se ainda não comprou a edição. */
	public static void onJoin(ServerPlayer player) {
		NewsData news = data(player.level().getServer());
		if (news.edition.day() > 0 && !news.paid.contains(player.getUUID())) {
			Lang.say(player, () -> Component.literal(Lang.t("[Gazeta] A edição do dia " + news.edition.day() + " está nas bancas. ",
					"[Gazette] The day " + news.edition.day() + " edition is on the stands. ")).withStyle(ChatFormatting.GOLD)
					.append(readLink()));
		}
	}

	// ------------------------------------------------------------------ tela

	public static void open(ServerPlayer player) {
		Lang.run(player, () -> send(player, true, "", 0));
	}

	private static void action(ServerPlayer player, NewsPayloads.Action payload) {
		MinecraftServer server = player.level().getServer();
		NewsData news = data(server);
		switch (payload.op()) {
			case NewsPayloads.OP_BUY_EDITION -> {
				if (news.paid.contains(player.getUUID())) {
					send(player, false, "", 0);
				} else if (Economy.add(server, player.getUUID(), -com.cmsj.data.EconomySettings.news().editionPrice())) {
					news.paid.add(player.getUUID());
					news.markDirty();
					send(player, false, Lang.t("Boa leitura! Edição completa liberada até amanhã.",
							"Enjoy! Full edition unlocked until tomorrow."), 1);
				} else {
					send(player, false, Lang.t("Falta dinheiro no bolso: a edição custa ", "Not enough cash: the edition costs ")
							+ Economy.format(com.cmsj.data.EconomySettings.news().editionPrice()) + ".", 2);
				}
			}
			case NewsPayloads.OP_BUY_AD -> {
				CareerData.Shop shop = null;
				for (CareerData.Shop s : CareerEngine.profile(server, player.getUUID()).shops) {
					if (s.id == payload.value()) {
						shop = s;
					}
				}
				if (shop == null) {
					send(player, false, Lang.tr("Loja não encontrada."), 2);
				} else if (Economy.add(server, player.getUUID(), -com.cmsj.data.EconomySettings.news().adPrice())) {
					long now = MarketEngine.data(server).totalHours;
					long end = Math.max(news.ads.getOrDefault(String.valueOf(shop.id), now), now) + com.cmsj.data.EconomySettings.news().adHours();
					news.ads.put(String.valueOf(shop.id), end);
					news.markDirty();
					send(player, false, Lang.t("Anúncio publicado por 24h: destaque nos classificados e +1 cliente por hora.",
							"Ad placed for 24h: featured in the classifieds and +1 customer per hour."), 1);
				} else {
					send(player, false, Lang.t("Falta dinheiro no bolso: o anúncio custa ", "Not enough cash: the ad costs ")
							+ Economy.format(com.cmsj.data.EconomySettings.news().adPrice()) + ".", 2);
				}
			}
			default -> send(player, payload.op() == NewsPayloads.OP_OPEN, "", 0);
		}
	}

	/** Clientes extras que o anúncio dá à loja (0 ou 1). */
	public static int adBonus(MinecraftServer server, int shopId) {
		Long end = data(server).ads.get(String.valueOf(shopId));
		return end != null && end > MarketEngine.data(server).totalHours ? 1 : 0;
	}

	private static void send(ServerPlayer player, boolean open, String message, int kind) {
		MinecraftServer server = player.level().getServer();
		NewsData news = data(server);
		MarketData market = MarketEngine.data(server);
		if (news.edition.day() == 0) {
			news.edition = buildEdition(server, market); // mundo sem nenhuma virada de dia ainda
			news.markDirty();
		}
		boolean paid = news.paid.contains(player.getUUID());
		NewsData.Edition ed = paid ? news.edition : NewsData.Edition.EMPTY;
		long now = market.totalHours;

		// Vitrine: itens caros à venda agora; leilões e ofertas.
		List<NewsPayloads.Listing> rare = new ArrayList<>();
		List<NewsPayloads.Listing> auctions = new ArrayList<>();
		List<NewsPayloads.Listing> offers = new ArrayList<>();
		if (paid) {
			List<MarketCatalog.Entry> available = new ArrayList<>();
			for (MarketCatalog.Entry entry : MarketCatalog.all()) {
				if (MarketEngine.isAvailable(market, entry.id()) && MarketEngine.buyPrice(market, entry) >= 10_000) {
					available.add(entry);
				}
			}
			available.sort(Comparator.comparingDouble((MarketCatalog.Entry e) -> MarketEngine.buyPrice(market, e)).reversed());
			for (MarketCatalog.Entry entry : available.stream().limit(4).toList()) {
				rare.add(new NewsPayloads.Listing(new ItemStack(entry.item()),
						(long) Math.ceil(MarketEngine.buyPriceFor(player, market, entry)), -1));
			}
			for (AuctionData.Auction a : AuctionEngine.data(server).auctions) {
				auctions.add(new NewsPayloads.Listing(a.stack.copy(), a.bid, a.hoursLeft));
			}
			market.offers.stream().sorted(Comparator.comparingLong((MarketData.Offer o) -> o.price).reversed()).limit(3)
					.forEach(o -> offers.add(new NewsPayloads.Listing(o.stack.copy(), o.price, o.hoursLeft)));
		}

		// Classificados (grátis): lojas que vendem a jogadores, anunciantes primeiro.
		List<NewsPayloads.Ad> ads = new ArrayList<>();
		List<NewsPayloads.MyShop> myShops = new ArrayList<>();
		CareerData career = CareerEngine.data(server);
		for (Map.Entry<UUID, CareerData.Profile> e : career.profiles.entrySet()) {
			for (CareerData.Shop shop : e.getValue().shops) {
				Long end = news.ads.get(String.valueOf(shop.id));
				boolean featured = end != null && end > now;
				if (shop.sellToPlayers && !shop.featured.isEmpty()) {
					ads.add(new NewsPayloads.Ad(shop.ownerName, shop.featured.copy(), shop.featuredPrice, shop.pos, featured));
				}
				if (e.getKey().equals(player.getUUID())) {
					myShops.add(new NewsPayloads.MyShop(shop.id, e.getValue().shops.indexOf(shop) + 1,
							featured ? (int) (end - now) : 0));
				}
			}
		}
		ads.sort(Comparator.comparing(NewsPayloads.Ad::featured).reversed()
				.thenComparing(Comparator.comparingLong(NewsPayloads.Ad::price).reversed()));
		if (ads.size() > 6) {
			ads = new ArrayList<>(ads.subList(0, 6));
		}

		// Coluna social (grátis).
		List<NewsPayloads.Named> ranking = ShopRanking.current(server).stream().limit(3)
				.map(r -> new NewsPayloads.Named(r.name(), r.revenue())).toList();
		NewsPayloads.Named lastWeek = career.lastWeek.isEmpty() ? new NewsPayloads.Named("", 0)
				: new NewsPayloads.Named(career.lastWeek.getFirst().name(), career.lastWeek.getFirst().revenue());
		NewsPayloads.Named champ = new NewsPayloads.Named("", 0);
		for (var w : AuctionEngine.data(server).wins.entrySet()) {
			if (w.getValue() > champ.value()) {
				CareerData.Profile p = career.profiles.get(w.getKey());
				String name = p == null || p.name.isEmpty() ? "???" : p.name;
				champ = new NewsPayloads.Named(name, w.getValue());
			}
		}

		ServerPlayNetworking.send(player, new NewsPayloads.View(open, Math.max(ed.day(), news.edition.day()), paid,
				com.cmsj.data.EconomySettings.news().editionPrice(), Economy.getBalance(server, player.getUUID()),
				news.rumorEvent, news.rumorSource,
				ed.gainers(), ed.losers(), ed.mostSold(), ed.mostSoldAmount(), ed.sector(), ed.sectorChange(),
				ed.stock(), ed.stockChange(), ed.dividend(), ed.dividendYield(), ed.watch(),
				rare, auctions, offers, ads, myShops, com.cmsj.data.EconomySettings.news().adPrice(), ranking, lastWeek, champ, message, kind,
				central(server)));
	}

	private static NewsPayloads.Central central(MinecraftServer server) {
		var tax = com.cmsj.tax.TaxEngine.data(server);
		var settings = com.cmsj.data.EconomySettings.taxes();
		return new NewsPayloads.Central(settings.enabled(), !tax.history.isEmpty(), tax.lastGrowth(), settings.targetGrowth(),
				tax.lastMove, com.cmsj.tax.TaxState.salesTax, com.cmsj.tax.TaxState.incomeRate);
	}
}
