package com.cmsj.land;

import com.cmsj.Lang;
import com.cmsj.block.ModBlocks;
import com.cmsj.data.EconomySettings;
import com.cmsj.economy.Economy;
import com.cmsj.network.LandPayloads;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.AABB;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Melhorias de terreno. Valem por <b>propriedade</b>: os terrenos encostados (lado a lado) do mesmo dono na
 * mesma dimensão pagam uma vez só. Terrenos separados são outra propriedade e pagam de novo.
 *
 * <p>Cada compra fica presa a um terreno (a âncora). Se a propriedade for dividida, a melhoria fica só com a
 * parte da âncora; se a própria âncora for vendida, passa para a maior parte que sobrou. Assim não dá para
 * multiplicar melhorias juntando e separando terrenos.
 */
public final class LandUpgrades {
	private LandUpgrades() {
	}

	public enum Type {
		LIGHTING, WELCOME, TRAVEL;

		public String label() {
			return switch (this) {
				case LIGHTING -> Lang.t("Iluminação", "Lighting");
				case WELCOME -> Lang.t("Boas-vindas", "Welcome sign");
				case TRAVEL -> Lang.t("Ponto de viagem", "Travel point");
			};
		}

		/** Preço com a correção monetária. */
		public long cost() {
			var s = EconomySettings.upgrades();
			return com.cmsj.tax.TaxState.index(switch (this) {
				case LIGHTING -> s.lighting();
				case WELCOME -> s.welcome();
				case TRAVEL -> s.travelPoint();
			});
		}

		public static Type parse(String name) {
			for (Type t : values()) {
				if (t.name().equals(name)) {
					return t;
				}
			}
			return null;
		}
	}

	public static final int TEXT_MAX = 40;
	/** Depois de apanhar, espera isto (em ticks) para viajar: o Caixa não serve de fuga no meio da luta. */
	private static final int COMBAT_TICKS = 200;

	// ------------------------------------------------------------------ propriedades

	/** Os terrenos da propriedade que contém {@code start} (sempre inclui ele). */
	public static List<LandData.Plot> estate(LandData data, LandData.Plot start) {
		List<LandData.Plot> found = new ArrayList<>();
		Set<String> seen = new HashSet<>();
		ArrayDeque<LandData.Plot> queue = new ArrayDeque<>();
		queue.add(start);
		seen.add(start.key());
		while (!queue.isEmpty()) {
			LandData.Plot p = queue.poll();
			found.add(p);
			for (LandData.Plot next : neighbors(data, p)) {
				if (seen.add(next.key())) {
					queue.add(next);
				}
			}
		}
		return found;
	}

	private static List<LandData.Plot> neighbors(LandData data, LandData.Plot p) {
		List<LandData.Plot> list = new ArrayList<>(4);
		int[][] sides = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
		for (int[] d : sides) {
			LandData.Plot next = data.at(p.dimension, p.x + d[0], p.z + d[1]);
			if (next != null && next.owner.equals(p.owner)) {
				list.add(next);
			}
		}
		return list;
	}

	/** Todas as propriedades do jogador, das maiores para as menores. */
	public static List<List<LandData.Plot>> estatesOf(LandData data, UUID owner) {
		List<List<LandData.Plot>> list = new ArrayList<>();
		Set<String> seen = new HashSet<>();
		for (LandData.Plot plot : LandEngine.sorted(data.plotsOf(owner))) {
			if (!seen.contains(plot.key())) {
				List<LandData.Plot> estate = LandEngine.sorted(estate(data, plot));
				estate.forEach(p -> seen.add(p.key()));
				list.add(estate);
			}
		}
		list.sort(Comparator.comparingInt((List<LandData.Plot> e) -> -e.size()));
		return list;
	}

	/** Melhorias desse tipo presas a algum terreno da propriedade (mais de uma se duas propriedades se juntaram). */
	public static List<LandData.Upgrade> upgrades(LandData data, List<LandData.Plot> estate, Type type) {
		List<LandData.Upgrade> list = new ArrayList<>();
		for (LandData.Upgrade up : data.upgrades) {
			if (up.type.equals(type.name()) && estate.stream().anyMatch(up::at)) {
				list.add(up);
			}
		}
		return list;
	}

	/** Melhoria ligada que vale nesse terreno, ou null. Usa cache: é chamado a cada tentativa de spawn. */
	public static LandData.Upgrade active(LandData data, LandData.Plot plot, Type type) {
		if (data.activeCache == null) {
			Map<String, LandData.Upgrade> cache = new HashMap<>();
			for (LandData.Upgrade up : data.upgrades) {
				LandData.Plot anchor = data.at(up.dimension, up.x, up.z);
				if (up.enabled && anchor != null && up.at(anchor)) {
					for (LandData.Plot p : estate(data, anchor)) {
						cache.putIfAbsent(p.key() + "|" + up.type, up);
					}
				}
			}
			data.activeCache = cache;
		}
		return data.activeCache.get(plot.key() + "|" + type.name());
	}

	/** Iluminação: monstros não nascem sozinhos ali (geradores, invasões e ovos continuam valendo). */
	public static boolean blocksMonsters(ServerLevel level, BlockPos pos) {
		LandData data = LandEngine.data(level.getServer());
		if (data.upgrades.isEmpty()) {
			return false;
		}
		LandData.Plot plot = LandEngine.plotAt(level, pos);
		return plot != null && active(data, plot, Type.LIGHTING) != null;
	}

	/** Texto de boas-vindas do terreno, ou "" se não tem. */
	public static String welcome(LandData data, LandData.Plot plot) {
		LandData.Upgrade up = active(data, plot, Type.WELCOME);
		return up == null ? "" : up.text;
	}

	/** Mensagem ao entrar na propriedade (com o nome do dono, para ninguém se passar por outro). */
	static Component welcomeLine(String text, LandData.Plot plot, boolean mine) {
		return Component.literal("⌂ " + text).withStyle(ChatFormatting.YELLOW)
				.append(Component.literal(mine ? "" : " — " + plot.ownerName).withStyle(ChatFormatting.GRAY));
	}

	/**
	 * Um terreno saiu da propriedade: leva as melhorias presas nele para a maior parte que sobrou. Se não
	 * sobrou nada, elas acabam. Devolve quanto tinha sido pago pelas que acabaram.
	 */
	static long onRemoved(LandData data, LandData.Plot removed) {
		List<LandData.Plot> largest = List.of();
		for (LandData.Plot side : neighbors(data, removed)) {
			List<LandData.Plot> part = estate(data, side);
			if (part.size() > largest.size()) {
				largest = part;
			}
		}
		long lost = 0;
		var it = data.upgrades.iterator();
		while (it.hasNext()) {
			LandData.Upgrade up = it.next();
			if (!up.at(removed)) {
				continue;
			}
			if (largest.isEmpty()) {
				it.remove();
				lost += up.paid;
			} else {
				up.x = largest.getFirst().x;
				up.z = largest.getFirst().z;
			}
		}
		data.markDirty();
		return lost;
	}

	// ------------------------------------------------------------------ ações da tela

	private static LandEngine.Result ok(String message) {
		return new LandEngine.Result(true, message);
	}

	private static LandEngine.Result fail(String message) {
		return new LandEngine.Result(false, message);
	}

	/** Terreno do próprio jogador, ou null. */
	private static LandData.Plot mine(ServerPlayer player, String dimension, int x, int z) {
		LandData.Plot plot = LandEngine.data(player.level().getServer()).at(dimension, x, z);
		return plot != null && plot.owner.equals(player.getUUID()) ? plot : null;
	}

	private static LandEngine.Result notMine() {
		return fail(Lang.t("Esse terreno não é seu.", "This plot isn't yours."));
	}

	private static LandEngine.Result notOwned() {
		return fail(Lang.t("Compre essa melhoria primeiro.", "Buy that upgrade first."));
	}

	public static LandEngine.Result buy(ServerPlayer player, String dimension, int x, int z, String typeName) {
		MinecraftServer server = player.level().getServer();
		LandData data = LandEngine.data(server);
		LandData.Plot plot = mine(player, dimension, x, z);
		Type type = Type.parse(typeName);
		if (plot == null || type == null) {
			return notMine();
		}
		List<LandData.Plot> estate = estate(data, plot);
		if (!upgrades(data, estate, type).isEmpty()) {
			return fail(Lang.t("Essa propriedade já tem essa melhoria.", "This estate already has that upgrade."));
		}
		long price = type.cost();
		if (price > 0 && LandEngine.charge(server, player.getUUID(), price, false, "melhorias") <= 0) {
			return fail(Lang.t("Dinheiro insuficiente: precisa de " + Economy.format(price) + " (conta + bolso).",
					"Not enough money: you need " + Economy.format(price) + " (account + pocket)."));
		}
		LandData.Upgrade up = new LandData.Upgrade(player.getUUID(), dimension, plot.x, plot.z, type.name(), price);
		if (type == Type.WELCOME) {
			up.text = Lang.t("Boas-vindas!", "Welcome!");
		}
		boolean placed = type == Type.TRAVEL && player.onGround() && placeHere(player, estate, up);
		data.upgrades.add(up);
		data.markDirty();
		String extra = type != Type.TRAVEL ? "" : placed ? Lang.t(" O ponto ficou onde você está.", " The point was set where you stand.")
				: Lang.t(" Vá até lá e use \"Definir aqui\".", " Go there and use \"Set here\".");
		return ok(type.label() + Lang.t(": comprado por ", ": bought for ") + Economy.format(price) + "." + extra);
	}

	public static LandEngine.Result toggle(ServerPlayer player, String dimension, int x, int z, String typeName) {
		LandData data = LandEngine.data(player.level().getServer());
		LandData.Plot plot = mine(player, dimension, x, z);
		Type type = Type.parse(typeName);
		if (plot == null || type == null) {
			return notMine();
		}
		List<LandData.Upgrade> owned = upgrades(data, estate(data, plot), type);
		if (owned.isEmpty()) {
			return notOwned();
		}
		boolean on = owned.stream().noneMatch(u -> u.enabled);
		owned.forEach(u -> u.enabled = on);
		data.markDirty();
		return ok(type.label() + (on ? Lang.t(": ligado.", ": on.") : Lang.t(": desligado.", ": off.")));
	}

	public static LandEngine.Result setText(ServerPlayer player, String dimension, int x, int z, String text) {
		LandData data = LandEngine.data(player.level().getServer());
		LandData.Plot plot = mine(player, dimension, x, z);
		if (plot == null) {
			return notMine();
		}
		List<LandData.Upgrade> owned = upgrades(data, estate(data, plot), Type.WELCOME);
		if (owned.isEmpty()) {
			return notOwned();
		}
		String clean = text.replaceAll("[§\\p{Cntrl}]", "").strip();
		if (clean.isEmpty()) {
			return fail(Lang.t("Escreva uma mensagem.", "Type a message."));
		}
		String value = clean.substring(0, Math.min(TEXT_MAX, clean.length()));
		owned.forEach(u -> u.text = value);
		data.markDirty();
		return ok(Lang.t("Mensagem salva.", "Message saved."));
	}

	/** Põe o ponto de viagem onde o jogador está, se for dentro da propriedade. */
	private static boolean placeHere(ServerPlayer player, List<LandData.Plot> estate, LandData.Upgrade up) {
		String dimension = LandEngine.dimension(player.level());
		int cx = player.blockPosition().getX() >> 4;
		int cz = player.blockPosition().getZ() >> 4;
		if (estate.stream().noneMatch(p -> p.dimension.equals(dimension) && p.x == cx && p.z == cz)) {
			return false;
		}
		up.placed = true;
		up.px = player.getX();
		up.py = player.getY();
		up.pz = player.getZ();
		up.yaw = player.getYRot();
		return true;
	}

	public static LandEngine.Result setPoint(ServerPlayer player, String dimension, int x, int z) {
		LandData data = LandEngine.data(player.level().getServer());
		LandData.Plot plot = mine(player, dimension, x, z);
		if (plot == null) {
			return notMine();
		}
		List<LandData.Plot> estate = estate(data, plot);
		List<LandData.Upgrade> owned = upgrades(data, estate, Type.TRAVEL);
		if (owned.isEmpty()) {
			return notOwned();
		}
		if (!player.onGround() || !placeHere(player, estate, owned.getFirst())) {
			return fail(Lang.t("Fique em pé no chão, dentro dessa propriedade.", "Stand on the ground, inside that estate."));
		}
		// Duas propriedades que se juntaram: os dois pontos vão para o mesmo lugar.
		owned.stream().skip(1).forEach(u -> placeHere(player, estate, u));
		data.markDirty();
		return ok(Lang.t("Ponto de viagem definido aqui.", "Travel point set here."));
	}

	/** Resumo da propriedade para a tela ({@code cx}/{@code cz}: chunk do jogador). */
	public static LandPayloads.EstateRow row(LandData data, List<LandData.Plot> estate, String dimension, int cx, int cz) {
		Type[] types = Type.values();
		byte[] states = new byte[types.length];
		for (int i = 0; i < types.length; i++) {
			List<LandData.Upgrade> owned = upgrades(data, estate, types[i]);
			states[i] = (byte) (owned.isEmpty() ? 0 : owned.stream().anyMatch(u -> u.enabled) ? 1 : 2);
		}
		LandData.Plot first = estate.getFirst();
		String text = upgrades(data, estate, Type.WELCOME).stream().map(u -> u.text).findFirst().orElse("");
		boolean point = upgrades(data, estate, Type.TRAVEL).stream().anyMatch(u -> placed(u, estate));
		boolean here = estate.stream().anyMatch(p -> p.dimension.equals(dimension) && p.x == cx && p.z == cz);
		return new LandPayloads.EstateRow(first.dimension, first.x, first.z, estate.size(), states, text, point, here);
	}

	// ------------------------------------------------------------------ viagem

	/** Um destino que o jogador pode usar agora. */
	public record Destination(LandData.Upgrade upgrade, LandData.Plot plot, String name, long price) {
	}

	private static ServerLevel level(MinecraftServer server, String dimension) {
		Identifier id = Identifier.tryParse(dimension);
		return id == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, id));
	}

	/** O ponto ainda está dentro da propriedade? (o terreno dele pode ter sido vendido) */
	private static boolean placed(LandData.Upgrade up, List<LandData.Plot> estate) {
		int cx = (int) Math.floor(up.px) >> 4;
		int cz = (int) Math.floor(up.pz) >> 4;
		return up.placed && estate.stream().anyMatch(p -> p.x == cx && p.z == cz);
	}

	/** Pontos ligados das próprias propriedades, de amigos e da empresa. */
	public static List<Destination> destinations(ServerPlayer player) {
		LandData data = LandEngine.data(player.level().getServer());
		List<Destination> list = new ArrayList<>();
		Set<String> seen = new HashSet<>();
		for (LandData.Upgrade up : data.upgrades) {
			LandData.Plot anchor = data.at(up.dimension, up.x, up.z);
			if (!up.enabled || !up.type.equals(Type.TRAVEL.name()) || anchor == null || !up.at(anchor)) {
				continue;
			}
			List<LandData.Plot> estate = LandEngine.sorted(estate(data, anchor));
			if (!placed(up, estate)) {
				continue;
			}
			// A permissão é a do terreno onde se chega (numa propriedade, só alguns podem ser da empresa).
			LandData.Plot arrival = data.at(up.dimension, (int) Math.floor(up.px) >> 4, (int) Math.floor(up.pz) >> 4);
			if (arrival == null || !LandEngine.hasAccess(player, arrival) || !seen.add(estate.getFirst().key())) {
				continue;
			}
			String text = upgrades(data, estate, Type.WELCOME).stream().map(u -> u.text).findFirst().orElse("");
			list.add(new Destination(up, arrival, text, travelPrice(player, up)));
		}
		list.sort(Comparator.comparing((Destination d) -> !d.plot().owner.equals(player.getUUID())).thenComparingLong(Destination::price));
		return list;
	}

	private static long travelPrice(ServerPlayer player, LandData.Upgrade up) {
		var s = EconomySettings.upgrades();
		double cost = s.travelBase();
		if (up.dimension.equals(LandEngine.dimension(player.level()))) {
			cost += Math.hypot(up.px - player.getX(), up.pz - player.getZ()) / 100.0 * s.travelPer100Blocks();
		} else {
			cost += s.travelDimension();
		}
		// Dólares redondos, para o preço não mudar a cada passo.
		return Math.round(com.cmsj.tax.TaxState.index(Math.round(cost)) / 100.0) * 100;
	}

	/** Só o bloco Caixa serve de partida (o sino da vila não). */
	public static boolean nearCaixa(ServerPlayer player) {
		BlockPos c = player.blockPosition();
		int r = com.cmsj.bank.BankEngine.BRANCH_RADIUS;
		for (BlockPos pos : BlockPos.betweenClosed(c.offset(-r, -r, -r), c.offset(r, r, r))) {
			if (player.level().getBlockState(pos).is(ModBlocks.CAIXA)) {
				return true;
			}
		}
		return false;
	}

	public static LandEngine.Result travel(ServerPlayer player, String dimension, int x, int z) {
		MinecraftServer server = player.level().getServer();
		Destination to = destinations(player).stream()
				.filter(d -> d.upgrade().dimension.equals(dimension) && d.upgrade().x == x && d.upgrade().z == z).findFirst().orElse(null);
		if (to == null) {
			return fail(Lang.t("Esse ponto de viagem não está mais disponível.", "That travel point is no longer available."));
		}
		if (!nearCaixa(player)) {
			return fail(Lang.t("Para viajar, fique perto de um Caixa.", "To travel, stand near a Cash Machine."));
		}
		if (player.isSpectator() || !player.isAlive()) {
			return fail(Lang.t("Você não pode viajar agora.", "You can't travel right now."));
		}
		if (player.getLastHurtByMob() != null && player.tickCount - player.getLastHurtByMobTimestamp() < COMBAT_TICKS) {
			return fail(Lang.t("Você está em combate. Espere alguns segundos.", "You're in combat. Wait a few seconds."));
		}
		ServerLevel target = level(server, dimension);
		LandData.Upgrade up = to.upgrade();
		double y = target == null ? Double.NaN : safeY(target, player, up);
		if (Double.isNaN(y)) {
			return fail(Lang.t("A chegada está bloqueada ou sem chão. Nada foi cobrado.",
					"The arrival point is blocked or has no floor. Nothing was charged."));
		}
		if (to.price() > 0 && LandEngine.charge(server, player.getUUID(), to.price(), false, "viagens") <= 0) {
			return fail(Lang.t("Dinheiro insuficiente: a viagem custa " + Economy.format(to.price()) + ".",
					"Not enough money: the trip costs " + Economy.format(to.price()) + "."));
		}
		player.stopRiding();
		player.teleportTo(target, up.px, y, up.pz, Set.of(), up.yaw, 0f, true);
		player.resetFallDistance();
		return ok(Lang.t("Viagem feita por " + Economy.format(to.price()) + ".", "Trip made for " + Economy.format(to.price()) + "."));
	}

	/** Altura livre no ponto (ou até 3 blocos acima), com chão firme e sem lava; NaN se não tem. */
	private static double safeY(ServerLevel level, ServerPlayer player, LandData.Upgrade up) {
		level.getChunk((int) Math.floor(up.px) >> 4, (int) Math.floor(up.pz) >> 4); // carrega o chunk
		for (int dy = 0; dy <= 3; dy++) {
			double y = up.py + dy;
			AABB box = player.getDimensions(Pose.STANDING).makeBoundingBox(up.px, y, up.pz);
			BlockPos feet = BlockPos.containing(up.px, y + 0.01, up.pz);
			boolean floor = !level.noCollision(box.move(0, -0.6, 0));
			if (floor && level.noCollision(box) && !lava(level, feet) && !lava(level, feet.above()) && !lava(level, feet.below())) {
				return y;
			}
		}
		return Double.NaN;
	}

	private static boolean lava(ServerLevel level, BlockPos pos) {
		return level.getFluidState(pos).is(FluidTags.LAVA);
	}
}
