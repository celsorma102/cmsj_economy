package com.cmsj.contract;

import com.cmsj.Lang;
import com.cmsj.career.CareerEngine;
import com.cmsj.career.CareerLevels;
import com.cmsj.economy.Economy;
import com.cmsj.market.MarketCatalog;
import com.cmsj.market.MarketCategory;
import com.cmsj.market.MarketData;
import com.cmsj.market.MarketEngine;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Contratos de entrega dos aldeões. A recompensa nasce do preço de venda atual do mercado com
 * um bônus, então eventos (ex.: escassez de madeira) geram contratos que pagam mais.
 */
public final class ContractEngine {
	private static final int WARN_HOURS = 6;

	/** Faixa de valor (em centavos, pelo preço de venda) dos itens pedidos em cada dificuldade. */
	private static final long[][] TIER_VALUE = {
			{800, 4000},       // 1: $8 – $40
			{4000, 12000},     // 2: $40 – $120
			{12000, 40000},    // 3: $120 – $400
			{40000, 120000},   // 4: $400 – $1.200
			{120000, 400000}   // 5: $1.200 – $4.000
	};

	/** Quantos "pacotes" (pilhas) cabem num pedido de cada dificuldade. */
	private static final int[] TIER_STACKS = {1, 1, 2, 2, 3};
	/** Itens que não empilham (ferramentas, armaduras) vêm em poucas unidades. */
	private static final int[] TIER_SINGLES = {1, 1, 2, 2, 3};

	/**
	 * Itens difíceis de conseguir (só de saque, chefes ou fim de jogo) e a menor dificuldade em que
	 * podem ser pedidos. 0 = nunca aparecem em contratos.
	 */
	private static final Map<String, Integer> MIN_TIER = Map.ofEntries(
			Map.entry("minecraft:phantom_membrane", 2),
			Map.entry("minecraft:name_tag", 3),
			Map.entry("minecraft:saddle", 3),
			Map.entry("minecraft:ghast_tear", 3),
			Map.entry("minecraft:experience_bottle", 3),
			Map.entry("minecraft:crying_obsidian", 3),
			Map.entry("minecraft:ancient_debris", 4),
			Map.entry("minecraft:netherite_scrap", 4),
			Map.entry("minecraft:shulker_shell", 4),
			Map.entry("minecraft:totem_of_undying", 4),
			Map.entry("minecraft:trident", 4),
			Map.entry("minecraft:mace", 5),
			Map.entry("minecraft:enchanted_golden_apple", 0),
			Map.entry("minecraft:nether_star", 0),
			Map.entry("minecraft:beacon", 0)
	);

	private static final String[] NAMES = {
			"Joaquim", "Benedita", "Tobias", "Conceição", "Severino", "Margarida", "Anselmo", "Iolanda",
			"Teodoro", "Zuleica", "Bartolomeu", "Florência", "Otávio", "Amélia", "Ezequiel", "Rosália"
	};

	private static final RandomSource RANDOM = RandomSource.create();
	/** Limpa o quadro uma vez por sessão do servidor. */
	private static boolean purgeChecked;

	private ContractEngine() {
	}

	public static ContractData data(MinecraftServer server) {
		ContractData data = server.getDataStorage().computeIfAbsent(ContractData.TYPE);
		if (!data.initialized) {
			data.initialized = true;
			for (int i = 0; i < 4; i++) {
				addToBoard(server, data, false);
			}
			data.markDirty();
		} else if (!purgeChecked) {
			purgeChecked = true;
			purgeUnrealistic(server, data);
		}
		return data;
	}

	/** Chamado quando um mundo abre, para revisar o quadro daquele mundo. */
	public static void onServerStarting() {
		purgeChecked = false;
	}

	public static ReputationLevel levelOf(MinecraftServer server, UUID player) {
		return ReputationLevel.of(data(server).reputationOf(player));
	}

	/** Contratos ativos permitidos: os da reputação mais os da carreira. */
	public static int slotsFor(MinecraftServer server, UUID player) {
		return levelOf(server, player).slots + CareerLevels.extraContractSlots(CareerEngine.level(server, player));
	}

	/** Se o jogador pode ver e aceitar este contrato (caravanas pedem carreira nível 10). */
	public static boolean visibleTo(MinecraftServer server, UUID player, ContractData.Contract contract) {
		return !contract.caravan || CareerLevels.caravans(CareerEngine.level(server, player));
	}

	/** Desconto de reputação aplicado nas compras do mercado (0.04 = 4%). */
	public static double discount(MinecraftServer server, UUID player) {
		return levelOf(server, player).discountPercent / 100.0;
	}

	// ------------------------------------------------------------------ tempo

	/** Quantos pedidos cabem no quadro: 6 com até 1 jogador online, +2 por jogador extra (máx. 16). */
	public static int boardSize(MinecraftServer server) {
		int online = server.getPlayerList().getPlayers().size();
		var cfg = com.cmsj.data.EconomySettings.contracts();
		int max = Math.max(cfg.boardMin(), cfg.boardMax());
		return Math.clamp(cfg.boardMin() + (long) cfg.boardPerExtraPlayer() * Math.max(0, online - 1), cfg.boardMin(), max);
	}

	/** Chamado uma vez por hora de jogo pelo mercado. */
	public static void hourly(MinecraftServer server, Consumer<ServerPlayer> onChanged) {
		ContractData data = data(server);

		data.board.removeIf(c -> --c.hoursLeft <= 0);
		// Uma chance de pedido novo a cada 2 jogadores online, para o quadro acompanhar o servidor.
		int online = server.getPlayerList().getPlayers().size();
		int attempts = Math.max(1, (online + 1) / 2);
		for (int a = 0; a < attempts; a++) {
			if (data.board.size() < boardSize(server) && RANDOM.nextDouble() < com.cmsj.data.EconomySettings.contracts().newContractChance()) {
				addToBoard(server, data, true);
			}
		}
		if (data.board.isEmpty()) {
			addToBoard(server, data, false);
		}
		maybeAddCaravan(server, data);

		for (var entry : data.active.entrySet()) {
			UUID uuid = entry.getKey();
			ServerPlayer player = server.getPlayerList().getPlayer(uuid);
			if (player == null) {
				continue; // o prazo dos contratos aceitos só corre com o dono online
			}
			boolean changed = false;
			var it = entry.getValue().iterator();
			while (it.hasNext()) {
				ContractData.Contract contract = it.next();
				contract.hoursLeft--;
				changed = true;
				if (contract.hoursLeft <= 0) {
					it.remove();
					int penalty = failPenalty(contract);
					changeReputation(server, data, uuid, -penalty);
					if (player != null) {
						Lang.say(player, () -> Component.literal(Lang.tr("[Contrato] Prazo esgotado: ")).withStyle(ChatFormatting.RED)
								.append(Component.literal(describe(contract)).withStyle(ChatFormatting.WHITE))
								.append(Component.literal(" (-" + penalty + Lang.tr(" reputação)")).withStyle(ChatFormatting.RED)));
						ding(player, SoundEvents.VILLAGER_NO);
					}
				} else if (contract.hoursLeft <= WARN_HOURS && !contract.warned) {
					contract.warned = true;
					if (player != null) {
						Lang.say(player, () -> Component.literal(Lang.tr("[Contrato] Faltam ") + contract.hoursLeft + Lang.tr("h para entregar "))
								.withStyle(ChatFormatting.GOLD)
								.append(Component.literal(describe(contract)).withStyle(ChatFormatting.WHITE)));
					}
				}
			}
			if (changed && player != null) {
				onChanged.accept(player);
			}
		}
		data.markDirty();
	}

	// ------------------------------------------------------------------ geração

	/** Maior reputação entre os jogadores online: define até que dificuldade o quadro oferece. */
	private static int boardMaxTier(MinecraftServer server, ContractData data) {
		int best = 1;
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			best = Math.max(best, ReputationLevel.of(data.reputationOf(player.getUUID())).maxTier);
		}
		// Um nível acima do liberado aparece bloqueado, para mostrar o que vem pela frente.
		return Math.min(5, best + 1);
	}

	private static void addToBoard(MinecraftServer server, ContractData data, boolean notify) {
		MarketData market = MarketEngine.data(server);
		int tier = 1 + RANDOM.nextInt(boardMaxTier(server, data));

		// Com evento de alta ativo, parte dos contratos vira "urgente" para os itens afetados.
		List<MarketCatalog.Entry> pool = new ArrayList<>();
		boolean urgent = false;
		if (!market.events.isEmpty() && RANDOM.nextDouble() < 0.4) {
			for (MarketCatalog.Entry entry : MarketCatalog.all()) {
				if (MarketEngine.eventEffect(market, entry) > 1.05) {
					pool.add(entry);
				}
			}
			urgent = !pool.isEmpty();
		}
		if (pool.isEmpty()) {
			// Os aldeões pedem o que está em falta na vitrine: assim não compensa só comprar e entregar.
			for (MarketCatalog.Entry entry : MarketCatalog.all()) {
				if (!MarketEngine.isAvailable(market, entry.id())) {
					pool.add(entry);
				}
			}
		}
		if (pool.isEmpty()) {
			pool = MarketCatalog.all();
		}

		long[] range = TIER_VALUE[tier - 1];
		for (int attempt = 0; attempt < 200; attempt++) {
			MarketCatalog.Entry entry = pool.get(RANDOM.nextInt(pool.size()));
			if (!allowedAt(entry, tier)) {
				continue;
			}
			double unit = MarketEngine.sellPrice(market, entry);
			int cap = maxQuantity(entry, tier);
			int min = (int) Math.ceil(range[0] / unit);
			int max = Math.min(cap, (int) Math.floor(range[1] / unit));
			if (min < 1) {
				min = 1;
			}
			if (min > max) {
				continue; // item caro ou barato demais para essa dificuldade
			}
			int quantity = Math.clamp(niceQuantity(min + RANDOM.nextInt(max - min + 1)), min, max);

			double value = unit * quantity;
			double reward = value * (1.8 + 0.25 * tier) + 1000.0 * tier; // + $10 por estrela
			if (urgent) {
				reward *= 1.3;
			}
			long rewardCents = Math.max(100, Math.round(reward / 100.0) * 100); // dólares redondos
			int boardHours = 18 + RANDOM.nextInt(19);
			int deadline = (int) Math.round((24 + tier * 12) * (urgent ? 0.6 : 1.0));

			ContractData.Contract contract = new ContractData.Contract(data.nextId++, entry.id(), quantity, 0, rewardCents,
					boardHours, deadline, tier, giverFor(entry.category()), urgent, false, false);
			data.board.add(contract);
			data.markDirty();

			if (notify && urgent) {
				server.getPlayerList().broadcastSystemMessage(Component.literal(Lang.tr("[Contrato] Pedido URGENTE de "))
						.withStyle(ChatFormatting.GOLD)
						.append(Component.literal(contract.giver + ": " + describe(contract)).withStyle(ChatFormatting.WHITE))
						.append(Component.literal(Lang.tr(" por ") + Economy.format(rewardCents) + Lang.tr(" (/mercado)")).withStyle(ChatFormatting.GRAY)), false);
			}
			return;
		}
	}

	/**
	 * Caravanas: pedidos grandes (três vezes o normal), prazo longo e recompensa alta. Aparecem às vezes
	 * quando algum jogador online tem carreira nível 10+.
	 */
	private static void maybeAddCaravan(MinecraftServer server, ContractData data) {
		if (data.board.stream().anyMatch(c -> c.caravan)) {
			return;
		}
		ServerPlayer target = null;
		int careerLevel = 0;
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			int l = CareerEngine.level(server, player.getUUID());
			if (CareerLevels.caravans(l) && l > careerLevel) {
				target = player;
				careerLevel = l;
			}
		}
		if (target == null || RANDOM.nextDouble() >= CareerLevels.caravanChance(careerLevel)) {
			return;
		}
		int tier = ReputationLevel.of(data.reputationOf(target.getUUID())).maxTier;
		MarketData market = MarketEngine.data(server);
		List<MarketCatalog.Entry> pool = new ArrayList<>();
		for (MarketCatalog.Entry entry : MarketCatalog.all()) {
			if (!MarketEngine.isAvailable(market, entry.id()) && allowedAt(entry, tier)) {
				pool.add(entry);
			}
		}
		if (pool.isEmpty()) {
			return;
		}
		MarketCatalog.Entry entry = pool.get(RANDOM.nextInt(pool.size()));
		int quantity = maxQuantity(entry, tier) * 3;
		double value = MarketEngine.sellPrice(market, entry) * quantity;
		double reward = (value * (2.4 + 0.25 * tier) + 3000.0 * tier) * CareerLevels.caravanReward(careerLevel);
		long rewardCents = Math.max(100, Math.round(reward / 100.0) * 100);
		ContractData.Contract contract = new ContractData.Contract(data.nextId++, entry.id(), quantity, 0, rewardCents,
				24, 48 + 24 * tier, tier, Lang.tr("Caravana de ") + NAMES[RANDOM.nextInt(NAMES.length)], false, false, true);
		data.board.add(contract);
		data.markDirty();
		Lang.say(target, () -> Component.literal(Lang.tr("[Caravana] ")).withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD)
				.append(Component.literal(contract.giver + Lang.tr(" chegou pedindo ") + describe(contract) + Lang.tr(" por ")
						+ Economy.format(rewardCents) + Lang.tr(". Fica no quadro por 24h.")).withStyle(ChatFormatting.WHITE)));
	}

	/** Se o item pode ser pedido nessa dificuldade: itens caros ou raros só aparecem nas mais altas. */
	private static boolean allowedAt(MarketCatalog.Entry entry, int tier) {
		Integer special = MIN_TIER.get(entry.id());
		if (special != null) {
			return special != 0 && tier >= special;
		}
		if (entry.id().contains("netherite")) {
			return tier >= 5;
		}
		long base = entry.basePrice();
		int minTier = base >= 30000 ? 4 : base >= 10000 ? 3 : base >= 4000 ? 2 : 1;
		return tier >= minTier;
	}

	/** Maior quantidade razoável de um item num pedido dessa dificuldade. */
	private static int maxQuantity(MarketCatalog.Entry entry, int tier) {
		int stack = new ItemStack(entry.item()).getMaxStackSize();
		if (stack <= 1) {
			return TIER_SINGLES[tier - 1];
		}
		return stack * TIER_STACKS[tier - 1];
	}

	/** Remove do quadro pedidos fora das regras atuais (gerados por versões antigas). */
	private static void purgeUnrealistic(MinecraftServer server, ContractData data) {
		int before = data.board.size();
		data.board.removeIf(c -> {
			MarketCatalog.Entry entry = MarketCatalog.get(c.itemId);
			return entry == null || c.tier < 1 || c.tier > 5
					|| c.quantity > maxQuantity(entry, c.tier) * (c.caravan ? 3 : 1) || !allowedAt(entry, c.tier);
		});
		if (data.board.size() != before) {
			while (data.board.size() < 4) {
				int size = data.board.size();
				addToBoard(server, data, false);
				if (data.board.size() == size) {
					break;
				}
			}
			data.markDirty();
		}
	}

	private static int niceQuantity(double raw) {
		int q = (int) Math.round(raw);
		if (q > 64) {
			return Math.round(q / 16f) * 16;
		}
		if (q > 16) {
			return Math.round(q / 4f) * 4;
		}
		return q;
	}

	private static String giverFor(MarketCategory category) {
		String job = switch (category) {
			case BLOCKS -> RANDOM.nextBoolean() ? Lang.tr("Pedreiro") : Lang.tr("Construtora");
			case ORES -> Lang.tr("Ferreiro");
			case TOOLS -> Lang.tr("Ferramenteira");
			case COMBAT -> Lang.tr("Armeiro");
			case REDSTONE -> Lang.tr("Engenheira");
			case FARMING -> Lang.tr("Fazendeiro");
			case FOOD -> Lang.tr("Cozinheira");
			case MOB_DROPS -> Lang.tr("Clérigo");
			case MISC -> Lang.tr("Bibliotecária");
		};
		return job + " " + NAMES[RANDOM.nextInt(NAMES.length)];
	}

	// ------------------------------------------------------------------ ações do jogador

	public record Result(boolean success, String message) {
		static Result fail(String message) {
			return new Result(false, message);
		}
	}

	public static Result accept(ServerPlayer player, int id) {
		MinecraftServer server = player.level().getServer();
		ContractData data = data(server);
		ContractData.Contract contract = find(data.board, id);
		if (contract == null) {
			return Result.fail(Lang.tr("Esse contrato não está mais no quadro."));
		}
		ReputationLevel level = levelOf(server, player.getUUID());
		if (!visibleTo(server, player.getUUID(), contract)) {
			return Result.fail(Lang.tr("Caravanas pedem carreira nível 10."));
		}
		if (contract.tier > level.maxTier) {
			return Result.fail(Lang.tr("Precisa de reputação ") + ReputationLevel.requiredFor(contract.tier).label() + ".");
		}
		List<ContractData.Contract> active = data.activeOf(player.getUUID());
		int slots = slotsFor(server, player.getUUID());
		if (active.size() >= slots) {
			return Result.fail(Lang.tr("Você já tem ") + slots + Lang.tr(" contratos ativos (limite atual)."));
		}
		data.board.remove(contract);
		contract.hoursLeft = contract.deadlineHours;
		active.add(contract);
		data.markDirty();
		return new Result(true, Lang.tr("Contrato aceito: ") + describe(contract) + Lang.tr(" em até ") + contract.deadlineHours + "h.");
	}

	public static Result deliver(ServerPlayer player, int id) {
		MinecraftServer server = player.level().getServer();
		ContractData data = data(server);
		List<ContractData.Contract> active = data.activeOf(player.getUUID());
		ContractData.Contract contract = find(active, id);
		if (contract == null) {
			return Result.fail(Lang.tr("Contrato não encontrado."));
		}
		MarketCatalog.Entry entry = MarketCatalog.get(contract.itemId);
		if (entry == null) {
			return Result.fail(Lang.tr("Item do contrato não existe mais."));
		}
		Item item = entry.item();
		int owned = MarketEngine.countSellable(player.getInventory(), item);
		int take = Math.min(owned, contract.remaining());
		if (take <= 0) {
			return Result.fail(Lang.tr("Você não tem ") + itemName(contract) + Lang.tr(" no inventário (sem dano ou encantamento)."));
		}
		MarketEngine.removeSellable(player.getInventory(), item, take);
		contract.delivered += take;
		data.markDirty();

		if (contract.remaining() > 0) {
			return new Result(true, Lang.tr("Entregou ") + take + "× " + itemName(contract) + Lang.tr(". Faltam ") + contract.remaining() + ".");
		}

		active.remove(contract);
		long tax = com.cmsj.tax.TaxEngine.incomeTax(server, player.getUUID(), contract.reward);
		Economy.add(server, player.getUUID(), contract.reward - tax);
		com.cmsj.tax.TaxEngine.flow(server, "contratos", contract.reward - tax);
		int gain = repGain(contract);
		ReputationLevel before = levelOf(server, player.getUUID());
		changeReputation(server, data, player.getUUID(), gain);
		data.completed.merge(player.getUUID(), 1, Integer::sum);
		if (contract.caravan) {
			com.cmsj.Advancements.grant(player, "caravan");
		}
		ReputationLevel after = levelOf(server, player.getUUID());
		ding(player, SoundEvents.VILLAGER_YES);
		int xp = CareerEngine.onContract(player, contract);

		if (after != before) {
			ding(player, SoundEvents.PLAYER_LEVELUP);
			Lang.say(player, () -> Component.literal(Lang.tr("[Reputação] Agora você é ")).withStyle(ChatFormatting.GOLD)
					.append(Component.literal(after.label()).withStyle(ChatFormatting.YELLOW, ChatFormatting.BOLD))
					.append(Component.literal(": " + after.slots + Lang.tr(" contratos ao mesmo tempo, dificuldade até ")
							+ after.maxTier + " e " + after.discountPercent + Lang.tr("% de desconto no mercado.")).withStyle(ChatFormatting.GRAY)));
		}
		return new Result(true, Lang.tr("Contrato concluído! +") + Economy.format(contract.reward - tax)
				+ (tax > 0 ? Lang.t(" (IR " + Economy.format(tax) + ")", " (income tax " + Economy.format(tax) + ")") : "")
				+ ", +" + gain + Lang.tr(" reputação e +") + xp + Lang.tr(" XP."));
	}

	public static Result abandon(ServerPlayer player, int id) {
		MinecraftServer server = player.level().getServer();
		ContractData data = data(server);
		List<ContractData.Contract> active = data.activeOf(player.getUUID());
		ContractData.Contract contract = find(active, id);
		if (contract == null) {
			return Result.fail(Lang.tr("Contrato não encontrado."));
		}
		active.remove(contract);
		int penalty = abandonPenalty(contract);
		changeReputation(server, data, player.getUUID(), -penalty);
		data.markDirty();
		return new Result(false, Lang.tr("Contrato abandonado (-") + penalty + Lang.tr(" reputação). Os itens entregues não voltam."));
	}

	// ------------------------------------------------------------------ utilidades

	/** Toca um som na posição do jogador (fonte nula: o próprio jogador também ouve). */
	private static void ding(ServerPlayer player, SoundEvent sound) {
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), sound, SoundSource.PLAYERS, 1f, 1f);
	}

	public static int repGain(ContractData.Contract c) {
		return (4 + 4 * c.tier + (c.urgent ? 5 : 0)) * (c.caravan ? 2 : 1);
	}

	public static int failPenalty(ContractData.Contract c) {
		return 6 + 5 * c.tier;
	}

	public static int abandonPenalty(ContractData.Contract c) {
		return (failPenalty(c) + 1) / 2;
	}

	/** Tira reputação por fora dos contratos (ex.: empréstimo atrasado). */
	public static void penalize(MinecraftServer server, UUID player, int points) {
		changeReputation(server, data(server), player, -points);
	}

	private static void changeReputation(MinecraftServer server, ContractData data, UUID player, int delta) {
		data.reputation.put(player, Math.max(0, data.reputationOf(player) + delta));
		data.markDirty();
	}

	private static ContractData.Contract find(List<ContractData.Contract> list, int id) {
		for (ContractData.Contract contract : list) {
			if (contract.id == id) {
				return contract;
			}
		}
		return null;
	}

	private static String itemName(ContractData.Contract contract) {
		MarketCatalog.Entry entry = MarketCatalog.get(contract.itemId);
		return entry == null ? contract.itemId : new ItemStack(entry.item()).getHoverName().getString();
	}

	public static String describe(ContractData.Contract contract) {
		return contract.quantity + "× " + itemName(contract);
	}
}
