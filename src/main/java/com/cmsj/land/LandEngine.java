package com.cmsj.land;

import com.cmsj.Lang;
import com.cmsj.bank.BankData;
import com.cmsj.bank.BankEngine;
import com.cmsj.career.ShopGuard;
import com.cmsj.data.EconomySettings;
import com.cmsj.data.ModTags;
import com.cmsj.economy.Economy;
import com.cmsj.market.MarketEngine;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.Structure;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Regras dos terrenos: compra, venda, IPTU, amigos e estruturas onde não dá para comprar. */
public final class LandEngine {
	private LandEngine() {
	}

	public record Result(boolean success, String message) {
	}

	private static Result ok(String message) {
		return new Result(true, message);
	}

	private static Result fail(String message) {
		return new Result(false, message);
	}

	public static LandData data(MinecraftServer server) {
		return server.getDataStorage().computeIfAbsent(LandData.TYPE);
	}

	public static String dimension(Level level) {
		return level.dimension().identifier().toString();
	}

	public static LandData.Plot plotAt(ServerLevel level, BlockPos pos) {
		return data(level.getServer()).at(dimension(level), pos.getX() >> 4, pos.getZ() >> 4);
	}

	/** Dimensões onde se compra terreno (settings: land.dimensions). */
	public static boolean allowedDimension(Level level) {
		return EconomySettings.land().dimensions().contains(dimension(level));
	}

	/** Empresa a que o terreno está vinculado (só vale se o dono ainda for membro dela), ou null. */
	public static com.cmsj.firm.FirmData.Firm firmOf(MinecraftServer server, LandData.Plot plot) {
		if (plot == null || plot.company < 0) {
			return null;
		}
		var firm = com.cmsj.firm.FirmEngine.get(server, plot.company);
		return firm != null && firm.members.containsKey(plot.owner) ? firm : null;
	}

	/** O jogador é dono, amigo do dono, membro da empresa do terreno ou operador agachado. */
	public static boolean canUse(ServerPlayer player, LandData.Plot plot) {
		return hasAccess(player, plot) || (ShopGuard.isOperator(player) && player.isShiftKeyDown());
	}

	/** Dono, amigo do dono ou membro da empresa do terreno (sem o privilégio de operador). */
	public static boolean hasAccess(ServerPlayer player, LandData.Plot plot) {
		if (plot == null || plot.owner.equals(player.getUUID())) {
			return true;
		}
		var firm = firmOf(player.level().getServer(), plot);
		if (firm != null && firm.members.containsKey(player.getUUID())) {
			return true;
		}
		LandData.Owner owner = data(player.level().getServer()).ownerOrNull(plot.owner);
		return owner != null && owner.trusted.containsKey(player.getUUID());
	}

	public static boolean canBuild(ServerPlayer player, ServerLevel level, BlockPos pos) {
		return canUse(player, plotAt(level, pos));
	}

	// ------------------------------------------------------------------ estruturas

	/** Cache "dimensão|x|z" → id da estrutura bloqueada no chunk, ou "" se não tem. */
	private static final Map<String, String> STRUCTURES = new HashMap<>();

	/** Limpa o cache (o datapack pode ter mudado a tag). */
	public static void clearCache() {
		STRUCTURES.clear();
	}

	/**
	 * Estrutura bloqueada que encosta nesse chunk, "" se nenhuma, ou {@code null} se o chunk não está
	 * carregado e {@code generate} é falso.
	 */
	private static String structureIn(ServerLevel level, int x, int z, boolean generate) {
		String key = LandData.key(dimension(level), x, z);
		String cached = STRUCTURES.get(key);
		if (cached != null) {
			return cached;
		}
		ChunkAccess chunk = generate ? level.getChunkSource().getChunk(x, z, ChunkStatus.STRUCTURE_REFERENCES, true)
				: level.getChunkSource().getChunkNow(x, z);
		if (chunk == null) {
			return null;
		}
		Registry<Structure> registry = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
		String found = "";
		for (var entry : chunk.getAllReferences().entrySet()) {
			if (!entry.getValue().isEmpty() && registry.wrapAsHolder(entry.getKey()).is(ModTags.LAND_BLOCKED)) {
				var id = registry.getKey(entry.getKey());
				found = id == null ? "?" : id.toString();
				break;
			}
		}
		if (found.isEmpty()) {
			for (var entry : chunk.getAllStarts().entrySet()) {
				if (!entry.getValue().getPieces().isEmpty() && registry.wrapAsHolder(entry.getKey()).is(ModTags.LAND_BLOCKED)) {
					var id = registry.getKey(entry.getKey());
					found = id == null ? "?" : id.toString();
					break;
				}
			}
		}
		if (STRUCTURES.size() > 50_000) {
			STRUCTURES.clear();
		}
		// Chunks só com referências parciais ainda podem ganhar mais; o cache só guarda chunks completos.
		if (chunk instanceof net.minecraft.world.level.chunk.LevelChunk) {
			STRUCTURES.put(key, found);
		}
		return found;
	}

	/**
	 * Estrutura que impede comprar esse chunk (contando a margem em volta), "" se pode, ou
	 * {@code null} se não deu para saber sem gerar o mundo.
	 */
	public static String blockedBy(ServerLevel level, int x, int z, boolean generate) {
		int margin = EconomySettings.land().structureMargin();
		boolean unknown = false;
		for (int dx = -margin; dx <= margin; dx++) {
			for (int dz = -margin; dz <= margin; dz++) {
				String s = structureIn(level, x + dx, z + dz, generate);
				if (s == null) {
					if (dx == 0 && dz == 0) {
						unknown = true;
					}
				} else if (!s.isEmpty()) {
					return s;
				}
			}
		}
		return unknown ? null : "";
	}

	/** Nome amigável da estrutura ("minecraft:village_plains" → "Vila"). */
	public static String structureName(String id) {
		String path = id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
		if (path.startsWith("village")) {
			return Lang.t("Vila", "Village");
		}
		return switch (path) {
			case "pillager_outpost" -> Lang.t("Posto pillager", "Pillager outpost");
			case "mansion" -> Lang.t("Mansão da floresta", "Woodland mansion");
			case "desert_pyramid" -> Lang.t("Templo do deserto", "Desert temple");
			case "jungle_pyramid" -> Lang.t("Templo da selva", "Jungle temple");
			case "swamp_hut" -> Lang.t("Cabana de bruxa", "Witch hut");
			case "igloo" -> Lang.t("Iglu", "Igloo");
			case "monument" -> Lang.t("Monumento oceânico", "Ocean monument");
			default -> path.startsWith("ruined_portal") ? Lang.t("Portal em ruínas", "Ruined portal") : path.replace('_', ' ');
		};
	}

	// ------------------------------------------------------------------ dinheiro

	/** Tira da conta e, se faltar, do bolso; com {@code partial}, tira o que der. Devolve quanto tirou. */
	private static long charge(MinecraftServer server, UUID player, long cents, boolean partial) {
		return charge(server, player, cents, partial, "terras");
	}

	/** {@code source}: como o gasto aparece no relatório diário da economia. */
	public static long charge(MinecraftServer server, UUID player, long cents, boolean partial, String source) {
		BankData bank = BankEngine.data(server);
		long account = bank.account(player);
		long wallet = Economy.getBalance(server, player);
		if (!partial && account + wallet < cents) {
			return 0;
		}
		long total = Math.min(cents, account + wallet);
		long fromAccount = Math.min(account, total);
		bank.accounts.put(player, account - fromAccount);
		com.cmsj.tax.TaxEngine.flow(server, source, -total);
		bank.markDirty();
		if (total > fromAccount) {
			Economy.add(server, player, -(total - fromAccount));
		}
		return total;
	}

	private static void refund(MinecraftServer server, UUID player, long cents) {
		if (cents <= 0) {
			return;
		}
		BankData bank = BankEngine.data(server);
		bank.accounts.merge(player, cents, Long::sum);
		bank.markDirty();
	}

	// ------------------------------------------------------------------ ações

	public static long nextPrice(MinecraftServer server, UUID player) {
		return EconomySettings.land().priceFor(data(server).plotsOf(player).size());
	}

	public static Result buy(ServerPlayer player, int x, int z) {
		ServerLevel level = (ServerLevel) player.level();
		MinecraftServer server = level.getServer();
		var settings = EconomySettings.land();
		LandData data = data(server);
		if (!allowedDimension(level)) {
			return fail(Lang.t("Não dá para comprar terreno nesta dimensão.", "You can't buy land in this dimension."));
		}
		ChunkPos here = player.chunkPosition();
		if (Math.abs(x - here.x()) > settings.mapRadius() || Math.abs(z - here.z()) > settings.mapRadius()) {
			return fail(Lang.t("Chegue mais perto desse terreno.", "Get closer to that plot."));
		}
		LandData.Plot existing = data.at(dimension(level), x, z);
		if (existing != null) {
			return fail(existing.owner.equals(player.getUUID()) ? Lang.t("Esse terreno já é seu.", "You already own this plot.")
					: Lang.t("Esse terreno é de " + existing.ownerName + ".", "This plot belongs to " + existing.ownerName + "."));
		}
		List<LandData.Plot> mine = data.plotsOf(player.getUUID());
		if (mine.size() >= settings.maxPlots()) {
			return fail(Lang.t("Limite de " + settings.maxPlots() + " terrenos.", "Limit of " + settings.maxPlots() + " plots."));
		}
		LandData.Owner owner = data.ownerOrNull(player.getUUID());
		if (owner != null && owner.owed > 0) {
			return fail(Lang.t("Pague o IPTU atrasado antes de comprar.", "Pay your overdue land tax first."));
		}
		String blocked = blockedBy(level, x, z, true);
		if (blocked != null && !blocked.isEmpty()) {
			return fail(Lang.t("Perto de " + structureName(blocked) + ": não dá para comprar aqui.",
					"Too close to a " + structureName(blocked) + ": can't buy here."));
		}
		long price = settings.priceFor(mine.size());
		if (charge(server, player.getUUID(), price, false) <= 0 && price > 0) {
			return fail(Lang.t("Dinheiro insuficiente: precisa de " + Economy.format(price) + " (conta + bolso).",
					"Not enough money: you need " + Economy.format(price) + " (account + pocket)."));
		}
		if (owner == null) {
			owner = data.owner(player.getUUID());
			owner.hoursToTax = MarketEngine.HOURS_PER_DAY;
		}
		data.add(new LandData.Plot(player.getUUID(), player.getName().getString(), dimension(level), x, z, price,
				MarketEngine.data(server).totalHours));
		return ok(Lang.t("Terreno comprado por " + Economy.format(price) + "!", "Plot bought for " + Economy.format(price) + "!"));
	}

	/** Vende de volta ao banco. Um operador também pode liberar o terreno de outro (o dono recebe a devolução). */
	public static Result sell(ServerPlayer player, String dimension, int x, int z) {
		MinecraftServer server = player.level().getServer();
		LandData data = data(server);
		LandData.Plot plot = data.at(dimension, x, z);
		if (plot == null) {
			return fail(Lang.t("Esse terreno não é de ninguém.", "Nobody owns this plot."));
		}
		boolean mine = plot.owner.equals(player.getUUID());
		if (!mine && !ShopGuard.isOperator(player)) {
			return fail(Lang.t("Esse terreno não é seu.", "This plot isn't yours."));
		}
		data.remove(plot);
		// Era o último terreno da propriedade: as melhorias dela também são devolvidas.
		long upgrades = LandUpgrades.onRemoved(data, plot);
		long back = Math.round((plot.paid + upgrades) * EconomySettings.land().refund());
		refund(server, plot.owner, back);
		if (!mine) {
			ServerPlayer owner = server.getPlayerList().getPlayer(plot.owner);
			if (owner != null) {
				Lang.say(owner, () -> Component.literal(Lang.t("[Terras] Um administrador liberou seu terreno em " + (x * 16) + ", " + (z * 16)
						+ ". Devolvido: " + Economy.format(back), "[Land] An admin released your plot at " + (x * 16) + ", " + (z * 16)
						+ ". Refunded: " + Economy.format(back))).withStyle(ChatFormatting.GOLD));
			}
			return ok(Lang.t("Terreno de " + plot.ownerName + " liberado.", plot.ownerName + "'s plot released."));
		}
		return ok(Lang.t("Terreno vendido: " + Economy.format(back) + " na conta.", "Plot sold: " + Economy.format(back) + " to your account."));
	}

	public static Result payTax(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		LandData data = data(server);
		LandData.Owner owner = data.ownerOrNull(player.getUUID());
		if (owner == null || owner.owed <= 0) {
			return fail(Lang.t("Nenhum IPTU atrasado.", "No overdue land tax."));
		}
		long paid = charge(server, player.getUUID(), owner.owed, true);
		if (paid <= 0) {
			return fail(Lang.t("Sem dinheiro na conta nem no bolso.", "No money in your account or pocket."));
		}
		owner.owed -= paid;
		if (owner.owed <= 0) {
			owner.owed = 0;
			owner.overdueDays = 0;
		}
		data.markDirty();
		return ok(owner.owed == 0 ? Lang.t("IPTU quitado!", "Land tax paid off!")
				: Lang.t("Pago " + Economy.format(paid) + ". Ainda deve " + Economy.format(owner.owed) + ".",
						"Paid " + Economy.format(paid) + ". Still owe " + Economy.format(owner.owed) + "."));
	}

	public static Result trust(ServerPlayer player, String name) {
		MinecraftServer server = player.level().getServer();
		ServerPlayer friend = server.getPlayerList().getPlayerByName(name.trim());
		if (friend == null) {
			return fail(Lang.t("Jogador \"" + name.trim() + "\" não está online.", "Player \"" + name.trim() + "\" isn't online."));
		}
		if (friend == player) {
			return fail(Lang.t("Você já pode construir nos seus terrenos.", "You can already build on your plots."));
		}
		LandData data = data(server);
		LandData.Owner owner = data.owner(player.getUUID());
		if (owner.trusted.size() >= 20) {
			return fail(Lang.t("Limite de 20 amigos.", "Limit of 20 friends."));
		}
		owner.trusted.put(friend.getUUID(), friend.getName().getString());
		data.markDirty();
		Lang.say(friend, () -> Component.literal(Lang.t("[Terras] " + player.getName().getString() + " deixou você construir nos terrenos dele(a).",
				"[Land] " + player.getName().getString() + " let you build on their plots.")).withStyle(ChatFormatting.GREEN));
		return ok(Lang.t(friend.getName().getString() + " agora pode construir nos seus terrenos.",
				friend.getName().getString() + " can now build on your plots."));
	}

	public static Result untrust(ServerPlayer player, String uuid) {
		LandData data = data(player.level().getServer());
		LandData.Owner owner = data.ownerOrNull(player.getUUID());
		String removed;
		try {
			removed = owner == null ? null : owner.trusted.remove(UUID.fromString(uuid));
		} catch (IllegalArgumentException e) {
			removed = null;
		}
		if (removed == null) {
			return fail(Lang.t("Esse jogador não estava na lista.", "That player wasn't on the list."));
		}
		data.markDirty();
		return ok(Lang.t(removed + " não pode mais construir nos seus terrenos.", removed + " can no longer build on your plots."));
	}

	public static Result toggleBorders(ServerPlayer player) {
		LandData data = data(player.level().getServer());
		boolean shown = !data.showBorders.remove(player.getUUID());
		if (shown) {
			data.showBorders.add(player.getUUID());
		}
		data.markDirty();
		return ok(shown ? Lang.t("Bordas dos terrenos visíveis.", "Plot borders shown.")
				: Lang.t("Bordas dos terrenos escondidas.", "Plot borders hidden."));
	}

	// ------------------------------------------------------------------ IPTU

	/** A cada hora: o relógio do IPTU só anda para quem está online e tem terreno. */
	public static void hourly(MinecraftServer server) {
		LandData data = data(server);
		var settings = EconomySettings.land();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			List<LandData.Plot> plots = data.plotsOf(player.getUUID());
			plots.removeIf(p -> firmOf(server, p) != null); // o IPTU dos terrenos de empresa sai do caixa dela
			if (plots.isEmpty()) {
				continue;
			}
			LandData.Owner owner = data.owner(player.getUUID());
			owner.hoursToTax--;
			data.markDirty();
			if (owner.hoursToTax > 0) {
				continue;
			}
			owner.hoursToTax = MarketEngine.HOURS_PER_DAY;
			long due = settings.dailyTax() * plots.size() + owner.owed;
			long paid = charge(server, player.getUUID(), due, true);
			owner.owed = due - paid;
			if (owner.owed <= 0) {
				owner.owed = 0;
				owner.overdueDays = 0;
				if (paid > 0) {
					Lang.say(player, () -> Component.literal(Lang.t("[Terras] IPTU de " + plots.size() + " terreno(s): " + Economy.format(paid),
							"[Land] Land tax for " + plots.size() + " plot(s): " + Economy.format(paid))).withStyle(ChatFormatting.GRAY));
				}
				continue;
			}
			owner.overdueDays++;
			if (owner.overdueDays > settings.graceDays()) {
				// Perde o terreno mais novo; a dívida dele some junto.
				LandData.Plot newest = plots.stream().max(Comparator.comparingLong(p -> p.boughtAt)).orElseThrow();
				data.remove(newest);
				LandUpgrades.onRemoved(data, newest);
				owner.owed = Math.max(0, owner.owed - settings.dailyTax() * owner.overdueDays);
				owner.overdueDays = owner.owed > 0 ? settings.graceDays() : 0;
				Lang.say(player, () -> Component.literal(Lang.t("[Terras] IPTU atrasado: você perdeu o terreno em " + (newest.x * 16) + ", " + (newest.z * 16) + ".",
						"[Land] Overdue land tax: you lost the plot at " + (newest.x * 16) + ", " + (newest.z * 16) + ".")).withStyle(ChatFormatting.RED));
			} else {
				int left = settings.graceDays() - owner.overdueDays + 1;
				Lang.say(player, () -> Component.literal(Lang.t("[Terras] IPTU não pago: deve " + Economy.format(owner.owed) + ". Em " + left
						+ " cobrança(s) sem pagar, perde um terreno.", "[Land] Land tax unpaid: you owe " + Economy.format(owner.owed) + ". After "
						+ left + " more missed bill(s), you lose a plot.")).withStyle(ChatFormatting.RED));
			}
		}
	}

	/** Ordena os terrenos para a tela: dimensão, depois x e z. */
	public static List<LandData.Plot> sorted(List<LandData.Plot> plots) {
		List<LandData.Plot> list = new ArrayList<>(plots);
		list.sort(Comparator.comparing((LandData.Plot p) -> p.dimension).thenComparingInt(p -> p.x).thenComparingInt(p -> p.z));
		return list;
	}
}
