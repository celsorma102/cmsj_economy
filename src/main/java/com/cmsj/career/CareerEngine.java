package com.cmsj.career;

import com.cmsj.Lang;
import com.cmsj.bank.BankEngine;
import com.cmsj.contract.ContractData;
import com.cmsj.economy.Economy;
import com.cmsj.market.MarketCatalog;
import com.cmsj.market.MarketCategory;
import com.cmsj.market.MarketData;
import com.cmsj.market.MarketEngine;
import com.cmsj.market.MarketMath;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.List;
import java.util.UUID;

/**
 * Carreira de Comerciante: XP de comércio, níveis com recompensas, metas diárias, temporadas
 * semanais, ordens de compra e lojas em baús.
 */
public final class CareerEngine {
	public enum GoalType {
		SELL_VALUE, SELL_CATEGORY, DISTINCT, CONTRACT, BUY, SHOP
	}

	public static final int SEASON_DAYS = 7;
	public static final long SEASON_GOAL = 600;

	private static final int MAX_ORDER_AMOUNT = 64 * 9;

	private static final RandomSource RANDOM = RandomSource.create();

	private CareerEngine() {
	}

	public static CareerData data(MinecraftServer server) {
		return server.getDataStorage().computeIfAbsent(CareerData.TYPE);
	}

	/** Perfil do jogador, com metas do dia e temporada já atualizadas. */
	public static CareerData.Profile profile(MinecraftServer server, UUID player) {
		CareerData data = data(server);
		CareerData.Profile profile = data.of(player);
		long hours = MarketEngine.data(server).totalHours;
		long day = Math.floorDiv(hours, MarketEngine.HOURS_PER_DAY);
		if (profile.goalDay != day) {
			profile.goalDay = day;
			profile.goals.clear();
			profile.goals.addAll(rollGoals(profile.level()));
			data.markDirty();
		}
		long season = seasonOf(hours);
		if (profile.season != season) {
			profile.season = season;
			profile.seasonPoints = 0;
			profile.seasonDone = false;
			data.markDirty();
		}
		return profile;
	}

	public static int level(MinecraftServer server, UUID player) {
		return data(server).of(player).level();
	}

	// ------------------------------------------------------------------ vantagens

	/** Bônus da carreira ao vender itens de progressão. */
	public static double progressionBonus(MinecraftServer server, UUID player) {
		return CareerLevels.progressionBonus(level(server, player));
	}

	public static double sellBonus(MinecraftServer server, UUID player) {
		return CareerLevels.sellBonus(level(server, player));
	}

	// ------------------------------------------------------------------ temporada

	public static long seasonOf(long totalHours) {
		return Math.floorDiv(totalHours, (long) MarketEngine.HOURS_PER_DAY * SEASON_DAYS);
	}

	public static MarketCategory seasonTheme(long season) {
		MarketCategory[] values = MarketCategory.values();
		return values[(int) Math.floorMod(season * 4 + 1, (long) values.length)];
	}

	public static int seasonHoursLeft(long totalHours) {
		long length = (long) MarketEngine.HOURS_PER_DAY * SEASON_DAYS;
		return (int) (length - Math.floorMod(totalHours, length));
	}

	// ------------------------------------------------------------------ XP

	/** Soma XP; dobra se for da categoria da temporada. Retorna o XP efetivo. */
	private static int addXp(MinecraftServer server, UUID uuid, int xp, MarketCategory category) {
		if (xp <= 0) {
			return 0;
		}
		CareerData data = data(server);
		CareerData.Profile profile = profile(server, uuid);
		MarketCategory theme = seasonTheme(profile.season);
		if (category == theme) {
			xp *= 2;
			profile.seasonPoints += xp;
			if (!profile.seasonDone && profile.seasonPoints >= SEASON_GOAL) {
				profile.seasonDone = true;
				long prize = 500L + 150L * profile.level(); // $5 + $1,50 por nível
				BankEngine.credit(server, uuid, prize);
				ServerPlayer player = server.getPlayerList().getPlayer(uuid);
				if (player != null) {
					Lang.say(player, () -> Component.literal(Lang.tr("[Carreira] Meta da temporada de ") + theme.label() + Lang.tr(" concluída! "))
							.withStyle(ChatFormatting.LIGHT_PURPLE)
						.append(Component.literal("+" + Economy.format(prize) + Lang.tr(" na conta corrente")).withStyle(ChatFormatting.GOLD)));
					ding(player, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE.value());
				}
			}
		}
		int before = profile.level();
		profile.xp += xp;
		data.markDirty();
		int after = profile.level();
		if (after > before) {
			levelUp(server, uuid, profile, after);
		}
		return xp;
	}

	private static void levelUp(MinecraftServer server, UUID uuid, CareerData.Profile profile, int level) {
		ServerPlayer player = server.getPlayerList().getPlayer(uuid);
		boolean reachedMain = profile.rewardedLevel < CareerLevels.MAIN_MAX && level >= CareerLevels.MAIN_MAX;
		for (int l = profile.rewardedLevel + 1; l <= level; l++) {
			CareerLevels.Reward reward = CareerLevels.rewardAt(l);
			if (reward == null) {
				continue;
			}
			if (reward.money() > 0) {
				BankEngine.credit(server, uuid, reward.money()); // bônus vai para a conta corrente
			}
			if (player != null) {
				Lang.say(player, () -> Component.literal("  ✦ " + reward.title() + ": ").withStyle(ChatFormatting.YELLOW)
						.append(Component.literal(reward.description()).withStyle(ChatFormatting.GRAY)));
			}
		}
		profile.rewardedLevel = Math.max(profile.rewardedLevel, level);
		if (player != null) {
			Lang.say(player, () -> Component.literal(Lang.tr("[Carreira] Nível ") + level + " — " + CareerLevels.title(level) + "!")
					.withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
			ding(player, SoundEvents.PLAYER_LEVELUP);
		}
		if (reachedMain && player != null) {
			server.getPlayerList().broadcastSystemMessage(Component.literal(Lang.tr("[Mercado] ") + player.getName().getString()
					+ Lang.tr(" agora é um Magnata!")).withStyle(ChatFormatting.GOLD), false);
		}
	}

	/** XP pelo total vendido na vida: cresce com a raiz, então não vale picar vendas. */
	private static int revenueXp(CareerData.Profile profile, long revenue) {
		long before = profile.revenue;
		profile.revenue += revenue;
		return (int) (Math.floor(4 * Math.sqrt(profile.revenue / 100.0)) - Math.floor(4 * Math.sqrt(before / 100.0)));
	}

	private static int discoveryXp(CareerData.Profile profile, MarketCatalog.Entry entry) {
		if (!profile.discovered.add(entry.id())) {
			return 0;
		}
		long base = entry.basePrice();
		return base <= 100 ? 10 : base <= 1000 ? 20 : base <= 10000 ? 35 : 50;
	}

	/** Venda no mercado. Retorna o XP ganho. */
	public static int onSell(ServerPlayer player, MarketCatalog.Entry entry, int amount, long revenue) {
		MinecraftServer server = player.level().getServer();
		CareerData.Profile profile = profile(server, player.getUUID());
		int xp = revenueXp(profile, revenue) + discoveryXp(profile, entry);
		progressSale(server, player.getUUID(), profile, entry, amount, revenue, false);
		return addXp(server, player.getUUID(), xp, entry.category());
	}

	static int onShopSale(MinecraftServer server, UUID owner, MarketCatalog.Entry entry, int amount, long revenue) {
		CareerData.Profile profile = profile(server, owner);
		profile.weekRevenue += revenue;
		int xp = revenueXp(profile, revenue) + discoveryXp(profile, entry);
		progressSale(server, owner, profile, entry, amount, revenue, true);
		return addXp(server, owner, xp, entry.category());
	}

	public static void onBuy(ServerPlayer player, MarketCatalog.Entry entry, int amount) {
		MinecraftServer server = player.level().getServer();
		CareerData.Profile profile = profile(server, player.getUUID());
		for (CareerData.Goal goal : profile.goals) {
			if (goal.type.equals(GoalType.BUY.name())) {
				advance(server, player.getUUID(), profile, goal, amount);
			}
		}
	}

	/** Contrato concluído. Retorna o XP ganho. */
	public static int onContract(ServerPlayer player, ContractData.Contract contract) {
		MinecraftServer server = player.level().getServer();
		CareerData.Profile profile = profile(server, player.getUUID());
		for (CareerData.Goal goal : profile.goals) {
			if (goal.type.equals(GoalType.CONTRACT.name())) {
				advance(server, player.getUUID(), profile, goal, 1);
			}
		}
		int xp = 25 + 20 * contract.tier + (contract.urgent ? 15 : 0);
		if (contract.caravan) {
			xp *= 3;
		}
		MarketCatalog.Entry entry = MarketCatalog.get(contract.itemId);
		return addXp(server, player.getUUID(), xp, entry == null ? null : entry.category());
	}

	// ------------------------------------------------------------------ metas diárias

	private static List<CareerData.Goal> rollGoals(int level) {
		List<GoalType> types = new ArrayList<>(List.of(GoalType.SELL_VALUE, GoalType.SELL_CATEGORY, GoalType.DISTINCT,
				GoalType.CONTRACT, GoalType.BUY));
		if (CareerLevels.maxShops(level) > 0) {
			types.add(GoalType.SHOP);
		}
		List<CareerData.Goal> goals = new ArrayList<>();
		for (int i = 0; i < 3 && !types.isEmpty(); i++) {
			GoalType type = types.remove(RANDOM.nextInt(types.size()));
			goals.add(switch (type) {
				case SELL_VALUE -> goal(type, "", 2000L + 1500L * level, 50);
				case SELL_CATEGORY -> {
					MarketCategory c = MarketCategory.values()[RANDOM.nextInt(MarketCategory.values().length)];
					yield goal(type, c.name(), categoryUnits(c), 60);
				}
				case DISTINCT -> goal(type, "", 5 + level / 4, 50);
				case CONTRACT -> goal(type, "", 1, 70);
				case BUY -> goal(type, "", 8, 30);
				case SHOP -> goal(type, "", 1000L + 500L * level, 60);
			});
		}
		return goals;
	}

	private static CareerData.Goal goal(GoalType type, String param, long target, int xp) {
		return new CareerData.Goal(type.name(), param, target, 0, xp, false, List.of());
	}

	private static long categoryUnits(MarketCategory c) {
		return switch (c) {
			case BLOCKS -> 128;
			case ORES, REDSTONE, MISC -> 16;
			case TOOLS, COMBAT -> 3;
			case FARMING -> 64;
			case FOOD, MOB_DROPS -> 32;
		};
	}

	private static void progressSale(MinecraftServer server, UUID uuid, CareerData.Profile profile, MarketCatalog.Entry entry,
			int amount, long revenue, boolean fromShop) {
		for (CareerData.Goal goal : profile.goals) {
			GoalType type = GoalType.valueOf(goal.type);
			switch (type) {
				case SELL_VALUE -> advance(server, uuid, profile, goal, revenue);
				case SELL_CATEGORY -> {
					if (entry.category().name().equals(goal.param)) {
						advance(server, uuid, profile, goal, amount);
					}
				}
				case DISTINCT -> {
					if (goal.seen.add(entry.id())) {
						advance(server, uuid, profile, goal, 1);
					}
				}
				case SHOP -> {
					if (fromShop) {
						advance(server, uuid, profile, goal, revenue);
					}
				}
				default -> {
				}
			}
		}
	}

	private static void advance(MinecraftServer server, UUID uuid, CareerData.Profile profile, CareerData.Goal goal, long amount) {
		if (goal.done) {
			return;
		}
		goal.progress = Math.min(goal.target, goal.progress + amount);
		data(server).markDirty();
		if (goal.progress < goal.target) {
			return;
		}
		goal.done = true;
		ServerPlayer player = server.getPlayerList().getPlayer(uuid);
		if (player != null) {
			Lang.say(player, () -> Component.literal(Lang.tr("[Carreira] Meta concluída: ")).withStyle(ChatFormatting.GREEN)
					.append(Component.literal(describe(goal)).withStyle(ChatFormatting.WHITE))
					.append(Component.literal(" (+" + goal.xp + " XP)").withStyle(ChatFormatting.GRAY)));
			ding(player, SoundEvents.EXPERIENCE_ORB_PICKUP);
		}
		addXp(server, uuid, goal.xp, null);
		if (profile.goals.stream().allMatch(g -> g.done)) {
			if (player != null) {
				Lang.say(player, () -> Component.literal(Lang.tr("[Carreira] Todas as metas do dia! +50 XP")).withStyle(ChatFormatting.GREEN));
			}
			addXp(server, uuid, 50, null);
		}
	}

	public static String describe(CareerData.Goal goal) {
		return switch (GoalType.valueOf(goal.type)) {
			case SELL_VALUE -> Lang.tr("Vender ") + Economy.format(goal.target) + Lang.tr(" em itens");
			case SELL_CATEGORY -> Lang.tr("Vender ") + goal.target + Lang.tr(" itens de ") + categoryLabel(goal.param);
			case DISTINCT -> Lang.tr("Vender ") + goal.target + Lang.tr(" itens diferentes");
			case CONTRACT -> Lang.tr("Concluir um contrato");
			case BUY -> Lang.tr("Comprar ") + goal.target + Lang.tr(" itens na vitrine");
			case SHOP -> Lang.tr("Vender ") + Economy.format(goal.target) + Lang.tr(" pelas suas lojas");
		};
	}

	/** Se o progresso da meta é dinheiro (para a tela formatar). */
	public static boolean isMoneyGoal(CareerData.Goal goal) {
		return goal.type.equals(GoalType.SELL_VALUE.name()) || goal.type.equals(GoalType.SHOP.name());
	}

	private static String categoryLabel(String name) {
		try {
			return MarketCategory.valueOf(name).label();
		} catch (IllegalArgumentException e) {
			return name;
		}
	}

	// ------------------------------------------------------------------ ações

	public record Result(boolean success, String message) {
		static Result fail(String message) {
			return new Result(false, message);
		}
	}

	public static Result createOrder(ServerPlayer player, String itemId, int requested) {
		MinecraftServer server = player.level().getServer();
		CareerData.Profile profile = profile(server, player.getUUID());
		int max = CareerLevels.maxOrders(profile.level());
		if (max == 0) {
			return Result.fail(Lang.tr("Ordens de compra liberam no nível 3 da carreira."));
		}
		if (profile.orders.size() >= max) {
			return Result.fail(Lang.tr("Você já tem ") + max + Lang.tr(" ordens abertas (limite do seu nível)."));
		}
		MarketCatalog.Entry entry = MarketCatalog.get(itemId);
		if (entry == null) {
			return Result.fail(Lang.tr("Item não negociável."));
		}
		if (entry.sellOnly()) {
			return Result.fail(Lang.t("Item de progressão: o mercado só compra, não vende.",
					"Progression item: the market only buys it, never sells it."));
		}
		MarketData market = MarketEngine.data(server);
		double now = MarketEngine.buyPriceFor(player, market, entry);
		boolean forSale = MarketEngine.isAvailable(market, itemId);
		// À venda: espera cair 10%. Fora da vitrine: compra assim que voltar pelo preço de hoje.
		double target = forSale ? now * 0.9 : now;
		int amount = Math.clamp(requested, 1, MAX_ORDER_AMOUNT);
		CareerData data = data(server);
		int hours = CareerLevels.orderHours(profile.level());
		profile.orders.add(new CareerData.Order(data.nextId++, itemId, amount, target, hours, false));
		data.markDirty();
		String name = new ItemStack(entry.item()).getHoverName().getString();
		return new Result(true, Lang.tr("Ordem criada: ") + amount + "× " + name + Lang.tr(" até ") + Economy.formatPrice(target)
				+ Lang.tr("/un, por ") + hours + "h.");
	}

	public static Result cancelOrder(ServerPlayer player, int id) {
		MinecraftServer server = player.level().getServer();
		CareerData.Profile profile = profile(server, player.getUUID());
		if (profile.orders.removeIf(o -> o.id == id)) {
			data(server).markDirty();
			return new Result(true, Lang.tr("Ordem cancelada."));
		}
		return Result.fail(Lang.tr("Ordem não encontrada."));
	}

	public static Result registerShop(ServerPlayer player) {
		HitResult hit = player.pick(5.0, 1.0f, false);
		if (!(hit instanceof BlockHitResult blockHit) || hit.getType() != HitResult.Type.BLOCK) {
			return Result.fail(Lang.tr("Olhe para um baú ou barril (de perto) e clique de novo."));
		}
		return registerShop(player, blockHit.getBlockPos(), null);
	}

	/** {lojas usadas, limite, 1 se a próxima vai para a empresa}: usa a vaga da empresa quando as próprias acabam. */
	public static int[] shopSlots(MinecraftServer server, UUID player) {
		int used = ShopRules.personal(server, player).size();
		int max = ShopRules.personalLimit(server, player);
		var firm = com.cmsj.firm.FirmEngine.of(server, player);
		if (max > 0 && used >= max && firm != null
				&& ShopRules.linked(server, firm).size() < com.cmsj.firm.FirmLevels.shopLimit(firm)) {
			return new int[]{ShopRules.linked(server, firm).size(), com.cmsj.firm.FirmLevels.shopLimit(firm), 1};
		}
		return new int[]{used, max, 0};
	}

	/** Transforma o baú em {@code target} numa loja do jogador. {@code category}: o tipo, ou null para deduzir do estoque. */
	public static Result registerShop(ServerPlayer player, BlockPos target, com.cmsj.market.MarketCategory category) {
		MinecraftServer server = player.level().getServer();
		CareerData.Profile profile = profile(server, player.getUUID());
		int max = CareerLevels.maxShops(profile.level());
		if (max == 0) {
			return Result.fail(Lang.tr("Lojas liberam no nível 4 da carreira."));
		}
		int[] slots = shopSlots(server, player.getUUID());
		if (slots[0] >= slots[1]) {
			return Result.fail(Lang.t("Você já tem " + max + " lojas próprias. Mais lojas, só por uma empresa com vaga.",
					"You already have " + max + " shops of your own. For more, you need a company with a free slot."));
		}
		Level level = player.level();
		BlockPos pos = canonicalPos(level, target);
		if (!level.getBlockState(pos).is(com.cmsj.data.ModTags.SHOP_CONTAINERS)) {
			return Result.fail(Lang.t("Esse bloco não pode virar loja (tag cmsj_economy:shop_containers).",
					"This block can't become a shop (tag cmsj_economy:shop_containers)."));
		}
		if (containerAt(level, pos) == null) {
			return Result.fail(Lang.t("Esse bloco não guarda itens suficientes (precisa de 27 espaços).",
					"This block doesn't hold enough items (needs 27 slots)."));
		}
		String dimension = level.dimension().identifier().toString();
		for (CareerData.Profile other : data(server).profiles.values()) {
			for (CareerData.Shop shop : other.shops) {
				if (shop.dimension.equals(dimension) && canonicalPos(level, shop.pos).equals(pos)) {
					return Result.fail(Lang.tr("Esse baú já é uma loja."));
				}
			}
		}
		if (level instanceof ServerLevel serverLevel && ShopGuard.findStorage(serverLevel, pos) != null) {
			return Result.fail(Lang.t("Esse baú é o depósito de uma loja.", "This chest is a shop's storage."));
		}
		CareerData data = data(server);
		CareerData.Shop shop = new CareerData.Shop(data.nextId++, dimension, pos.immutable(), 1, 0, 0, 0, 0, 0);
		shop.ownerName = player.getName().getString();
		if (category != null) {
			shop.category = category.name();
		}
		if (slots[2] == 1) {
			shop.company = com.cmsj.firm.FirmEngine.of(server, player.getUUID()).id;
		}
		profile.shops.add(shop);
		if (level instanceof ServerLevel serverLevel) {
			ShopGuard.updateLabel(serverLevel, shop, containerAt(level, pos));
		}
		data.markDirty();
		com.cmsj.Advancements.grant(player, "first_shop");
		return new Result(true, Lang.tr("Loja aberta em ") + pos.toShortString() + Lang.tr("! Coloque itens nele; clientes passam a cada hora."));
	}

	public static Result cycleMargin(ServerPlayer player, int id) {
		MinecraftServer server = player.level().getServer();
		for (CareerData.Shop shop : profile(server, player.getUUID()).shops) {
			if (shop.id == id) {
				shop.margin = (shop.margin + 1) % CareerLevels.SHOP_MARGINS.length;
				data(server).markDirty();
				return new Result(true, Lang.tr("Margem da loja: +") + CareerLevels.SHOP_MARGINS[shop.margin]
						+ Lang.tr("% (mais margem = mais lucro por item, menos clientes compram)."));
			}
		}
		return Result.fail(Lang.tr("Loja não encontrada."));
	}

	public static Result removeShop(ServerPlayer player, int id) {
		MinecraftServer server = player.level().getServer();
		CareerData.Shop removed = null;
		for (CareerData.Shop shop : profile(server, player.getUUID()).shops) {
			if (shop.id == id) {
				removed = shop;
			}
		}
		if (removed != null) {
			profile(server, player.getUUID()).shops.remove(removed);
			Identifier dimId = Identifier.tryParse(removed.dimension);
			ServerLevel level = dimId == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, dimId));
			if (level != null) {
				ShopGuard.removeLabel(level, removed);
			}
			ShopUpgrades.onClosed(server, player.getUUID(), removed);
			data(server).markDirty();
			return new Result(true, Lang.tr("Loja fechada. Os itens continuam no baú."));
		}
		return Result.fail(Lang.tr("Loja não encontrada."));
	}

	// ------------------------------------------------------------------ hora a hora

	public static void hourly(MinecraftServer server) {
		CareerData data = data(server);
		Set<String> seenShops = new HashSet<>();
		for (var e : new ArrayList<>(data.profiles.entrySet())) {
			UUID uuid = e.getKey();
			CareerData.Profile profile = profile(server, uuid);
			ServerPlayer player = server.getPlayerList().getPlayer(uuid);
			Lang.run(player, () -> {
				runOrders(server, profile, player);
				runShops(server, uuid, profile, player, seenShops);
			});
		}
		ShopRanking.hourly(server);
		data.markDirty();
	}

	private static void runOrders(MinecraftServer server, CareerData.Profile profile, ServerPlayer player) {
		var it = profile.orders.iterator();
		while (it.hasNext()) {
			CareerData.Order order = it.next();
			MarketCatalog.Entry entry = MarketCatalog.get(order.itemId);
			if (entry == null || entry.sellOnly()) { // a ordem não reserva dinheiro: é só cancelar
				it.remove();
				continue;
			}
			String name = new ItemStack(entry.item()).getHoverName().getString();
			if (--order.hoursLeft <= 0) {
				it.remove();
				if (player != null) {
					Lang.say(player, () -> Component.literal(Lang.tr("[Ordem] Expirou: ") + order.quantity + "× " + name)
							.withStyle(ChatFormatting.GRAY));
				}
				continue;
			}
			if (player == null) {
				continue; // compras só com o jogador no mundo (os itens vão para o inventário)
			}
			MarketData market = MarketEngine.data(server);
			if (!MarketEngine.isAvailable(market, order.itemId)
					|| MarketEngine.buyPriceFor(player, market, entry) > order.maxPrice) {
				continue;
			}
			int space = MarketEngine.inventorySpace(player.getInventory(), entry.item());
			int amount = Math.min(order.quantity, space);
			if (amount <= 0) {
				warnOnce(player, order, Lang.tr("[Ordem] Sem espaço no inventário para ") + name + ".");
				continue;
			}
			MarketEngine.TradeResult result = MarketEngine.buy(player, order.itemId, amount);
			if (!result.success()) {
				warnOnce(player, order, Lang.tr("[Ordem] ") + name + Lang.tr(" chegou ao seu preço, mas: ") + result.message());
				continue;
			}
			order.quantity -= result.amount();
			order.warned = false;
			com.cmsj.Advancements.grant(player, "order_filled");
			Lang.say(player, () -> Component.literal(Lang.tr("[Ordem] ")).withStyle(ChatFormatting.AQUA)
					.append(Component.literal(result.message()).withStyle(ChatFormatting.WHITE)));
			ding(player, SoundEvents.EXPERIENCE_ORB_PICKUP);
			if (order.quantity <= 0) {
				it.remove();
			}
		}
	}

	private static void warnOnce(ServerPlayer player, CareerData.Order order, String message) {
		if (!order.warned) {
			order.warned = true;
			Lang.say(player, () -> Component.literal(message).withStyle(ChatFormatting.GOLD));
		}
	}

	private static void runShops(MinecraftServer server, UUID owner, CareerData.Profile profile, ServerPlayer player,
			Set<String> seenShops) {
		long hourRevenue = 0;
		long firmRevenue = 0;
		long hourTax = 0;
		int hourSold = 0;
		String firmName = null;
		var shopIt = profile.shops.iterator();
		while (shopIt.hasNext()) {
			CareerData.Shop shop = shopIt.next();
			shop.lastRevenue = shop.pendingRevenue;
			shop.lastSold = shop.pendingSold;
			shop.pendingRevenue = 0;
			shop.pendingSold = 0;
			Identifier dimId = Identifier.tryParse(shop.dimension);
			ServerLevel level = dimId == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, dimId));
			if (level == null) {
				shop.status = 2;
				continue;
			}
			level.getChunk(shop.pos.getX() >> 4, shop.pos.getZ() >> 4); // carrega o chunk se preciso
			Container container = containerAt(level, shop.pos);
			if (container == null) {
				shop.status = 2;
				ShopGuard.removeLabel(level, shop);
				continue;
			}
			if (shop.ownerName.isEmpty() && player != null) {
				shop.ownerName = player.getName().getString();
			}
			// As duas metades de um baú duplo são a mesma loja: a repetida é fechada.
			if (!seenShops.add(shop.dimension + "|" + canonicalPos(level, shop.pos).asLong())) {
				shopIt.remove();
				ShopUpgrades.onClosed(server, owner, shop);
				continue;
			}
			ShopRules.assignIfMissing(server, shop, container);
			if (ShopRules.paused(server, owner, shop)) {
				shop.status = ShopRules.PAUSED;
				ShopGuard.updateLabel(level, shop, container);
				continue;
			}
			shop.status = 0;
			ShopUpgrades.restock(level, shop, container);
			com.cmsj.firm.FirmData.Firm firm = com.cmsj.firm.FirmEngine.firmOfShop(server, owner, shop);
			int customers = customersBase(level, shop, profile.level()) + RANDOM.nextInt(2)
					+ com.cmsj.firm.FirmEngine.customerBonus(firm) + ShopLand.bonus(server, firm, shop).total();
			MarketData market = MarketEngine.data(server);
			var shopRules = com.cmsj.data.EconomySettings.shops();
			int soldThisHour = 0;
			for (int c = 0; c < customers && soldThisHour < shopRules.maxItemsPerHour(); c++) {
				// Nem todo cliente que entra compra.
				if (RANDOM.nextDouble() >= shopRules.customerBuyChance()) {
					continue;
				}
				List<Integer> slots = new ArrayList<>();
				for (int slot = 0; slot < container.getContainerSize(); slot++) {
					ItemStack stack = container.getItem(slot);
					MarketCatalog.Entry stackEntry = stack.isEmpty() ? null
							: MarketCatalog.get(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
					if (stackEntry != null && ShopService.sells(shop, stack)) {
						slots.add(slot);
						if (com.cmsj.firm.FirmEngine.isSpecialty(firm, stackEntry)) {
							slots.add(slot); // clientes procuram mais o produto de especialista
						}
					}
				}
				if (slots.isEmpty()) {
					shop.status = 1;
					break;
				}
				int slot = slots.get(RANDOM.nextInt(slots.size()));
				ItemStack stack = container.getItem(slot);
				MarketCatalog.Entry entry = MarketCatalog.get(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
				// Quanto maior a margem do item, mais clientes desistem.
				double margin = shop.marginFor(entry.id());
				if (RANDOM.nextDouble() > Math.exp(-2.5 * margin)) {
					continue;
				}
				// Clientes pagam o preço justo (meio de mercado) mais a margem: melhor que vender direto,
				// mas aos poucos.
				double unit = MarketEngine.midPrice(market, entry) * (1.0 + margin);
				// Orçamento do cliente: leva muito do que é barato e pouco do que é caro. Item acima do
				// orçamento só sai de vez em quando (chance orçamento ÷ preço).
				double budget = customerBudget();
				if (unit > budget && RANDOM.nextDouble() >= budget / unit) {
					continue;
				}
				int cap = customerCap(stack.getMaxStackSize());
				cap = Math.min(cap, Math.min(stack.getCount(), shopRules.maxItemsPerHour() - soldThisHour));
				int amount = (int) Math.clamp(Math.floor(budget / Math.max(unit, 0.01)), 1, cap);
				soldThisHour += amount;
				long revenue = com.cmsj.firm.FirmEngine.withSpecialty(firm, entry,
						MarketMath.sellTotal(unit, entry.unitFactor(), amount));
				if (firm != null) {
					// Loja de empresa: vai para o caixa, menos o imposto sobre o faturamento.
					long tax = com.cmsj.tax.TaxEngine.companyTax(server, revenue);
					com.cmsj.firm.FirmEngine.credit(server, firm, revenue - tax);
					ShopWork.sold(level, firm, shop, container, entry.id(), amount, revenue - tax, false);
					com.cmsj.tax.TaxEngine.flow(server, "lojas", revenue - tax);
					firmRevenue += revenue;
					hourTax += tax;
					firmName = firm.name;
				} else {
					// Renda da loja cai na conta corrente, menos o imposto de renda do dia.
					long tax = com.cmsj.tax.TaxEngine.incomeTax(server, owner, revenue);
					BankEngine.credit(server, owner, revenue - tax);
					com.cmsj.tax.TaxEngine.flow(server, "lojas", revenue - tax);
					hourTax += tax;
				}
				container.removeItem(slot, amount);
				container.setChanged();
				MarketEngine.recordSale(market, entry, amount);
				shop.soldTotal += amount;
				shop.revenueTotal += revenue;
				shop.lastRevenue += revenue;
				shop.lastSold += amount;
				hourRevenue += revenue;
				hourSold += amount;
				onShopSale(server, owner, entry, amount, revenue);
				if (player != null && unit > shopRules.customerBudget()) {
					bigSale(player, stack.getHoverName().getString(), amount, revenue);
				}
			}
			ShopGuard.afterHour(shop);
			ShopGuard.updateLabel(level, shop, container);
			ShopGuard.updateShowcase(shop, container, market);
		}
		if (player == null && hourSold > 0) {
			profile.offlineRevenue += hourRevenue;
			profile.offlineSold += hourSold;
		}
		if (player != null && hourSold > 0) {
			final int sold = hourSold;
			final long personal = hourRevenue - firmRevenue;
			final long toFirm = firmRevenue;
			final String firmLabel = firmName;
			final long taxed = hourTax;
			Lang.say(player, () -> {
				var message = Component.literal(Lang.tr("[Loja] Clientes compraram ") + sold + Lang.tr(" itens: "))
						.withStyle(ChatFormatting.GREEN);
				if (personal > 0) {
					message.append(Component.literal("+" + Economy.format(personal) + Lang.tr(" na conta corrente")).withStyle(ChatFormatting.GOLD));
				}
				if (toFirm > 0) {
					message.append(Component.literal((personal > 0 ? " • " : "") + "+" + Economy.format(toFirm)
							+ Lang.t(" no caixa de ", " to the cash of ") + firmLabel).withStyle(ChatFormatting.AQUA));
				}
				if (taxed > 0) {
					message.append(Component.literal(Lang.t(" (impostos -", " (taxes -") + Economy.format(taxed) + ")")
							.withStyle(ChatFormatting.GRAY));
				}
				return message;
			});
		}
	}

	/**
	 * Posição que representa o baú: num baú duplo, a menor das duas metades, para que registrar
	 * qualquer metade dê na mesma loja.
	 */
	public static BlockPos canonicalPos(Level level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (state.getBlock() instanceof ChestBlock && state.hasProperty(ChestBlock.TYPE)
				&& state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
			BlockPos other = pos.relative(ChestBlock.getConnectedDirection(state));
			if (level.getBlockState(other).getBlock() instanceof ChestBlock) {
				return other.asLong() < pos.asLong() ? other.immutable() : pos.immutable();
			}
		}
		return pos.immutable();
	}

	/** Item caro vendido: é raro, então merece festa (mensagem dourada e som). */
	private static void bigSale(ServerPlayer player, String item, int amount, long revenue) {
		Lang.say(player, () -> Component.literal(Lang.t("[Loja] Venda grande! ", "[Shop] Big sale! ")).withStyle(ChatFormatting.GOLD,
				ChatFormatting.BOLD).append(Component.literal(Lang.t("Um cliente levou " + amount + "× " + item + " por ",
				"A customer bought " + amount + "× " + item + " for ") + Economy.format(revenue) + "!").withStyle(ChatFormatting.YELLOW)));
		ding(player, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE.value());
	}

	/**
	 * Máximo que um cliente leva de um item: {@code max_per_customer}, e nunca mais que meia pilha
	 * (64 → 32, 16 → 8, itens que não empilham → 1).
	 */
	public static int customerCap(int maxStackSize) {
		return Math.max(1, Math.min(com.cmsj.data.EconomySettings.shops().maxPerCustomer(), maxStackSize / 2));
	}

	/** Orçamento de um cliente (centavos): em torno do configurado, às vezes bem maior (cliente rico). */
	private static double customerBudget() {
		return com.cmsj.data.EconomySettings.shops().customerBudget() * Math.exp(Math.clamp(RANDOM.nextGaussian(), -2, 3));
	}

	/** Clientes por hora sem a parte aleatória: base, nível, vila, Caixa e fregueses. */
	public static int customersBase(ServerLevel level, CareerData.Shop shop, int careerLevel) {
		return 2 + CareerLevels.extraCustomers(careerLevel) + ShopGuard.villageBonus(level, shop.pos)
				+ ShopGuard.caixaBonus(level, shop.pos) + ShopGuard.loyaltyBonus(shop)
				+ com.cmsj.news.NewsEngine.adBonus(level.getServer(), shop.id);
	}

	/** Mostra quanto as lojas venderam enquanto o jogador estava fora. */
	public static void onJoin(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		CareerData.Profile profile = profile(server, player.getUUID());
		for (CareerData.Shop shop : profile.shops) {
			shop.ownerName = player.getName().getString(); // lojas antigas (ou nome trocado)
		}
		profile.name = player.getName().getString();
		if (profile.pendingTopAward) {
			profile.pendingTopAward = false;
			com.cmsj.Advancements.grant(player, "top_shopkeeper");
		}
		if (profile.offlineSold > 0) {
			long revenue = profile.offlineRevenue;
			long sold = profile.offlineSold;
			profile.offlineRevenue = 0;
			profile.offlineSold = 0;
			data(server).markDirty();
			Lang.run(player, () -> player.sendSystemMessage(Component.literal(Lang.t(
					Lang.tr("[Loja] Enquanto você esteve fora, suas lojas venderam ") + sold + Lang.tr(" itens: "),
					Lang.tr("[Shop] While you were away, your shops sold ") + sold + Lang.tr(" items: ")))
					.withStyle(ChatFormatting.GREEN)
					.append(Component.literal("+" + Economy.format(revenue) + Lang.t(" na conta corrente", " in your checking account"))
							.withStyle(ChatFormatting.GOLD))));
		}
	}

	/** Baú (inteiro, se for duplo), barril ou outro recipiente de 27+ espaços naquela posição. */
	public static Container containerAt(Level level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (state.getBlock() instanceof ChestBlock chest) {
			return ChestBlock.getContainer(chest, state, level, pos, true);
		}
		// Barril ou qualquer outro bloco que guarde itens (blocos de outros mods na tag shop_containers).
		if (level.getBlockEntity(pos) instanceof Container container && container.getContainerSize() >= 27) {
			return container;
		}
		return null;
	}

	private static void ding(ServerPlayer player, SoundEvent sound) {
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), sound, SoundSource.PLAYERS, 0.8f, 1f);
	}
}
