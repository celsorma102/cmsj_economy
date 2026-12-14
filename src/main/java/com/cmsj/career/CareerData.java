package com.cmsj.career;

import com.cmsj.CMSJ_economy;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Carreira de cada jogador, salva em {@code <mundo>/data/cmsj_economy/career.dat}. */
public class CareerData extends SavedData {

	/** Meta diária. {@code type}: ver {@link CareerEngine.GoalType}; {@code param}: categoria, quando houver. */
	public static final class Goal {
		static final Codec<Goal> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.fieldOf("type").forGetter(g -> g.type),
				Codec.STRING.optionalFieldOf("param", "").forGetter(g -> g.param),
				Codec.LONG.fieldOf("target").forGetter(g -> g.target),
				Codec.LONG.fieldOf("progress").forGetter(g -> g.progress),
				Codec.INT.fieldOf("xp").forGetter(g -> g.xp),
				Codec.BOOL.fieldOf("done").forGetter(g -> g.done),
				Codec.STRING.listOf().optionalFieldOf("seen", List.of()).forGetter(g -> List.copyOf(g.seen))
		).apply(i, Goal::new));

		public final String type;
		public final String param;
		public final long target;
		public long progress;
		public final int xp;
		public boolean done;
		/** Itens diferentes já contados (meta de variedade). */
		public final Set<String> seen;

		public Goal(String type, String param, long target, long progress, int xp, boolean done, List<String> seen) {
			this.type = type;
			this.param = param;
			this.target = target;
			this.progress = progress;
			this.xp = xp;
			this.done = done;
			this.seen = new HashSet<>(seen);
		}
	}

	/** Ordem de compra: compra sozinha quando o item está à venda por até {@code maxPrice} (centavos/un). */
	public static final class Order {
		static final Codec<Order> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.fieldOf("id").forGetter(o -> o.id),
				Codec.STRING.fieldOf("item").forGetter(o -> o.itemId),
				Codec.INT.fieldOf("quantity").forGetter(o -> o.quantity),
				Codec.DOUBLE.fieldOf("max_price").forGetter(o -> o.maxPrice),
				Codec.INT.fieldOf("hours_left").forGetter(o -> o.hoursLeft),
				Codec.BOOL.optionalFieldOf("warned", false).forGetter(o -> o.warned)
		).apply(i, Order::new));

		public final int id;
		public final String itemId;
		public int quantity;
		public final double maxPrice;
		public int hoursLeft;
		/** Já avisou que faltou saldo ou espaço. */
		public boolean warned;

		public Order(int id, String itemId, int quantity, double maxPrice, int hoursLeft, boolean warned) {
			this.id = id;
			this.itemId = itemId;
			this.quantity = quantity;
			this.maxPrice = maxPrice;
			this.hoursLeft = hoursLeft;
			this.warned = warned;
		}
	}

	/** Baú de loja do jogador. {@code status}: 0 = ok, 1 = vazio, 2 = baú sumiu. */
	/** Campos da loja que não cabem nos 16 de um codec; ficam no mesmo nível no arquivo. */
	private record Extra(Map<String, Integer> itemMargins, int company, ShopUpgrades.Perks perks, String category, boolean categoryFree,
			Map<String, Map<UUID, Integer>> credits) {
		static final com.mojang.serialization.MapCodec<Extra> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
				Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("item_margins", Map.of()).forGetter(Extra::itemMargins),
				Codec.INT.optionalFieldOf("company", -1).forGetter(Extra::company),
				ShopUpgrades.Perks.CODEC.optionalFieldOf("upgrades").forGetter(e -> e.perks.paid.isEmpty()
						? java.util.Optional.empty() : java.util.Optional.of(e.perks)),
				Codec.STRING.optionalFieldOf("category", "").forGetter(Extra::category),
				Codec.BOOL.optionalFieldOf("category_free", false).forGetter(Extra::categoryFree),
				Codec.unboundedMap(Codec.STRING, Codec.unboundedMap(UUIDUtil.STRING_CODEC, Codec.INT))
						.optionalFieldOf("credits", Map.of()).forGetter(Extra::credits)
		).apply(i, (margins, company, perks, category, free, credits) -> new Extra(margins, company,
				perks.orElseGet(ShopUpgrades.Perks::new), category, free, credits)));
	}

	public static final class Shop {
		static final Codec<Shop> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.fieldOf("id").forGetter(s -> s.id),
				Codec.STRING.fieldOf("dimension").forGetter(s -> s.dimension),
				BlockPos.CODEC.fieldOf("pos").forGetter(s -> s.pos),
				Codec.INT.fieldOf("margin").forGetter(s -> s.margin),
				Codec.LONG.optionalFieldOf("sold_total", 0L).forGetter(s -> s.soldTotal),
				Codec.LONG.optionalFieldOf("revenue_total", 0L).forGetter(s -> s.revenueTotal),
				Codec.LONG.optionalFieldOf("last_revenue", 0L).forGetter(s -> s.lastRevenue),
				Codec.INT.optionalFieldOf("last_sold", 0).forGetter(s -> s.lastSold),
				Codec.INT.optionalFieldOf("status", 0).forGetter(s -> s.status),
				Codec.INT.optionalFieldOf("loyalty", 0).forGetter(s -> s.loyalty),
				Codec.BOOL.optionalFieldOf("sell_to_players", true).forGetter(s -> s.sellToPlayers),
				UUIDUtil.STRING_CODEC.optionalFieldOf("label").forGetter(s -> java.util.Optional.ofNullable(s.label)),
				Codec.LONG.listOf().optionalFieldOf("history", List.of()).forGetter(s -> s.history),
				Codec.STRING.optionalFieldOf("owner_name", "").forGetter(s -> s.ownerName),
				Extra.CODEC.forGetter(s -> new Extra(s.itemMargins, s.company, s.perks, s.category, s.categoryFree, s.credits))
		).apply(i, Shop::new));

		public final int id;
		public final String dimension;
		public final BlockPos pos;
		/** Índice em {@link CareerLevels#SHOP_MARGINS}. */
		public int margin;
		public long soldTotal;
		public long revenueTotal;
		public long lastRevenue;
		public int lastSold;
		public int status;
		/** Fidelidade dos fregueses, 0–100: sobe quando a loja vende, cai quando fica vazia. */
		public int loyalty;
		/** Outros jogadores podem comprar clicando no baú. */
		public boolean sellToPlayers;
		/** Letreiro (Text Display) em cima do baú. */
		public java.util.UUID label;
		/** Receita de cada uma das últimas 24 horas (mais antiga primeiro). */
		public final List<Long> history;
		public String ownerName;
		/** Margem própria de alguns itens (índice em {@link CareerLevels#SHOP_MARGINS}); o resto usa {@code margin}. */
		public final Map<String, Integer> itemMargins = new HashMap<>();
		/** Empresa (de jogador) a que a loja pertence, ou -1: a renda vai para o caixa dela. */
		public int company = -1;
		/** Tipo de mercadoria (nome de {@link com.cmsj.market.MarketCategory}); vazio em lojas de antes dessa regra. */
		public String category = "";
		/** O tipo foi deduzido do estoque, não escolhido: a primeira troca é grátis. */
		public boolean categoryFree;
		/** Loja de empresa: unidades de cada item repostas por cada membro e ainda não vendidas (comissão). */
		public final Map<String, Map<UUID, Integer>> credits = new java.util.HashMap<>();
		/** Melhorias compradas (depósito, fachada, balcão). */
		public ShopUpgrades.Perks perks = new ShopUpgrades.Perks();

		/** Índice da margem que vale para esse item. */
		public int marginIndexFor(String itemId) {
			int index = itemMargins.getOrDefault(itemId, margin);
			return Math.clamp(index, 0, CareerLevels.SHOP_MARGINS.length - 1);
		}

		/** Margem do item como fração (0,25 = +25%). */
		public double marginFor(String itemId) {
			return CareerLevels.SHOP_MARGINS[marginIndexFor(itemId)] / 100.0;
		}

		/** Vendas a jogadores desde a última hora (entram na hora seguinte; não são salvas). */
		public long pendingRevenue;
		public int pendingSold;
		/** Item mais valioso à venda e o preço por unidade (classificados do jornal; recalculado a cada hora). */
		public net.minecraft.world.item.ItemStack featured = net.minecraft.world.item.ItemStack.EMPTY;
		public long featuredPrice;



		private Shop(int id, String dimension, BlockPos pos, int margin, long soldTotal, long revenueTotal,
				long lastRevenue, int lastSold, int status, int loyalty, boolean sellToPlayers,
				java.util.Optional<java.util.UUID> label, List<Long> history, String ownerName, Extra extra) {
			this(id, dimension, pos, margin, soldTotal, revenueTotal, lastRevenue, lastSold, status);
			this.company = extra.company();
			this.perks = extra.perks();
			this.category = extra.category();
			this.categoryFree = extra.categoryFree();
			extra.credits().forEach((item, map) -> this.credits.put(item, new java.util.LinkedHashMap<>(map)));
			this.itemMargins.putAll(extra.itemMargins());
			this.loyalty = loyalty;
			this.sellToPlayers = sellToPlayers;
			this.label = label.orElse(null);
			this.history.addAll(history);
			this.ownerName = ownerName;
		}

		public Shop(int id, String dimension, BlockPos pos, int margin, long soldTotal, long revenueTotal,
				long lastRevenue, int lastSold, int status) {
			this.history = new java.util.ArrayList<>();
			this.sellToPlayers = true;
			this.ownerName = "";
			this.id = id;
			this.dimension = dimension;
			this.pos = pos;
			this.margin = margin;
			this.soldTotal = soldTotal;
			this.revenueTotal = revenueTotal;
			this.lastRevenue = lastRevenue;
			this.lastSold = lastSold;
			this.status = status;
		}
	}

	public static final class Profile {
		static final Codec<Profile> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.LONG.fieldOf("xp").forGetter(p -> p.xp),
				Codec.LONG.optionalFieldOf("revenue", 0L).forGetter(p -> p.revenue),
				Codec.STRING.listOf().optionalFieldOf("discovered", List.of()).forGetter(p -> List.copyOf(p.discovered)),
				Codec.LONG.optionalFieldOf("goal_day", -1L).forGetter(p -> p.goalDay),
				Goal.CODEC.listOf().optionalFieldOf("goals", List.of()).forGetter(p -> p.goals),
				Codec.LONG.optionalFieldOf("season", -1L).forGetter(p -> p.season),
				Codec.LONG.optionalFieldOf("season_points", 0L).forGetter(p -> p.seasonPoints),
				Codec.BOOL.optionalFieldOf("season_done", false).forGetter(p -> p.seasonDone),
				Order.CODEC.listOf().optionalFieldOf("orders", List.of()).forGetter(p -> p.orders),
				Shop.CODEC.listOf().optionalFieldOf("shops", List.of()).forGetter(p -> p.shops),
				Codec.INT.optionalFieldOf("rewarded_level", 1).forGetter(p -> p.rewardedLevel),
				Codec.LONG.optionalFieldOf("offline_revenue", 0L).forGetter(p -> p.offlineRevenue),
				Codec.LONG.optionalFieldOf("offline_sold", 0L).forGetter(p -> p.offlineSold),
				Codec.LONG.optionalFieldOf("week_revenue", 0L).forGetter(p -> p.weekRevenue),
				Codec.STRING.optionalFieldOf("name", "").forGetter(p -> p.name),
				Codec.BOOL.optionalFieldOf("pending_top_award", false).forGetter(p -> p.pendingTopAward)
		).apply(i, Profile::new));

		public long xp;
		/** Total recebido em vendas (mercado e lojas), em centavos: base do XP de vendas. */
		public long revenue;
		/** Itens que o jogador já vendeu ao menos uma vez. */
		public final Set<String> discovered;
		public long goalDay;
		public final List<Goal> goals;
		public long season;
		public long seasonPoints;
		public boolean seasonDone;
		public final List<Order> orders;
		public final List<Shop> shops;
		/** Maior nível cujas recompensas em dinheiro já foram pagas. */
		public int rewardedLevel;
		/** Vendas das lojas enquanto o dono estava fora (mostradas quando ele entra). */
		public long offlineRevenue;
		public long offlineSold;
		/** Faturamento das lojas na semana atual (ranking de lojistas). */
		public long weekRevenue;
		/** Último nome visto do jogador (para o ranking mostrar quem está offline). */
		public String name;
		/** Ganhou o ranking da semana offline: recebe a conquista ao entrar. */
		public boolean pendingTopAward;

		public Profile() {
			this(0, 0, List.of(), -1, List.of(), -1, 0, false, List.of(), List.of(), 1, 0, 0, 0, "", false);
		}

		private Profile(long xp, long revenue, List<String> discovered, long goalDay, List<Goal> goals, long season,
				long seasonPoints, boolean seasonDone, List<Order> orders, List<Shop> shops, int rewardedLevel,
				long offlineRevenue, long offlineSold, long weekRevenue, String name, boolean pendingTopAward) {
			this.weekRevenue = weekRevenue;
			this.name = name;
			this.pendingTopAward = pendingTopAward;
			this.xp = xp;
			this.revenue = revenue;
			this.discovered = new HashSet<>(discovered);
			this.goalDay = goalDay;
			this.goals = new ArrayList<>(goals);
			this.season = season;
			this.seasonPoints = seasonPoints;
			this.seasonDone = seasonDone;
			this.orders = new ArrayList<>(orders);
			this.shops = new ArrayList<>(shops);
			this.rewardedLevel = rewardedLevel;
			this.offlineRevenue = offlineRevenue;
			this.offlineSold = offlineSold;
		}

		public int level() {
			return CareerLevels.levelFor(xp);
		}
	}

	private static final Codec<CareerData> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.unboundedMap(UUIDUtil.STRING_CODEC, Profile.CODEC).fieldOf("profiles").forGetter(d -> d.profiles),
			Codec.INT.optionalFieldOf("next_id", 1).forGetter(d -> d.nextId),
			Codec.LONG.optionalFieldOf("week_start", -1L).forGetter(d -> d.weekStart),
			RankEntry.CODEC.listOf().optionalFieldOf("last_week", List.of()).forGetter(d -> d.lastWeek)
	).apply(i, CareerData::new));

	/** Uma posição do ranking de lojistas. */
	public record RankEntry(String name, long revenue) {
		static final Codec<RankEntry> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.fieldOf("name").forGetter(RankEntry::name),
				Codec.LONG.fieldOf("revenue").forGetter(RankEntry::revenue)
		).apply(i, RankEntry::new));
	}

	public static final SavedDataType<CareerData> TYPE = new SavedDataType<>(
			CMSJ_economy.id("career"),
			CareerData::new,
			CODEC,
			null
	);

	public final Map<UUID, Profile> profiles;
	public int nextId;
	/** Hora do mercado em que a semana do ranking começou. */
	public long weekStart;
	/** Top 5 da semana passada. */
	public final List<RankEntry> lastWeek;

	public CareerData() {
		this(Map.of(), 1, -1L, List.of());
	}

	private CareerData(Map<UUID, Profile> profiles, int nextId, long weekStart, List<RankEntry> lastWeek) {
		this.profiles = new HashMap<>(profiles);
		this.nextId = nextId;
		this.weekStart = weekStart;
		this.lastWeek = new ArrayList<>(lastWeek);
	}

	public Profile of(UUID player) {
		return profiles.computeIfAbsent(player, k -> {
			setDirty();
			return new Profile();
		});
	}

	public void markDirty() {
		setDirty();
	}
}
