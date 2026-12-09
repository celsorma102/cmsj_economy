package com.cmsj.career;

import com.cmsj.Advancements;
import com.cmsj.Lang;
import com.cmsj.bank.BankEngine;
import com.cmsj.economy.Economy;
import com.cmsj.market.MarketEngine;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Ranking semanal de lojistas: quem mais faturou com as lojas (clientes e jogadores) em 7 dias de
 * jogo. No fim da semana os 3 primeiros ganham um prêmio na conta e o 1º, uma conquista.
 */
public final class ShopRanking {
	public static final int TOP = 5;

	/** Duração da semana do ranking, em horas ({@code settings.json}: shops.ranking_days). */
	public static int weekHours() {
		return com.cmsj.data.EconomySettings.shops().rankingDays() * MarketEngine.HOURS_PER_DAY;
	}

	private ShopRanking() {
	}

	/** Uma linha do ranking, com o dono. */
	public record Row(UUID uuid, String name, long revenue) {
	}

	public static void hourly(MinecraftServer server) {
		CareerData data = CareerEngine.data(server);
		long now = MarketEngine.data(server).totalHours;
		if (data.weekStart < 0 || data.weekStart > now) {
			data.weekStart = now;
			data.markDirty();
			return;
		}
		if (now - data.weekStart >= weekHours()) {
			finishWeek(server, data);
			data.weekStart = now;
			data.markDirty();
		}
	}

	/** Horas que faltam para a semana fechar. */
	public static int hoursLeft(MinecraftServer server) {
		CareerData data = CareerEngine.data(server);
		long now = MarketEngine.data(server).totalHours;
		return (int) Math.max(0, weekHours() - (now - Math.max(0, data.weekStart)));
	}

	/** Ranking da semana atual (só quem faturou algo), do maior para o menor. */
	public static List<Row> current(MinecraftServer server) {
		List<Row> rows = new ArrayList<>();
		for (Map.Entry<UUID, CareerData.Profile> e : CareerEngine.data(server).profiles.entrySet()) {
			if (e.getValue().weekRevenue > 0) {
				rows.add(new Row(e.getKey(), nameOf(server, e.getKey(), e.getValue()), e.getValue().weekRevenue));
			}
		}
		rows.sort((a, b) -> Long.compare(b.revenue(), a.revenue()));
		return rows;
	}

	/** Posição do jogador (1 = primeiro), ou 0 se ainda não faturou na semana. */
	public static int rankOf(List<Row> rows, UUID uuid) {
		for (int i = 0; i < rows.size(); i++) {
			if (rows.get(i).uuid().equals(uuid)) {
				return i + 1;
			}
		}
		return 0;
	}

	private static String nameOf(MinecraftServer server, UUID uuid, CareerData.Profile profile) {
		ServerPlayer player = server.getPlayerList().getPlayer(uuid);
		if (player != null) {
			profile.name = player.getName().getString();
		}
		if (!profile.name.isEmpty()) {
			return profile.name;
		}
		for (CareerData.Shop shop : profile.shops) {
			if (!shop.ownerName.isEmpty()) {
				return shop.ownerName;
			}
		}
		return "???";
	}

	private static void finishWeek(MinecraftServer server, CareerData data) {
		List<Row> rows = current(server);
		data.lastWeek.clear();
		for (int i = 0; i < Math.min(TOP, rows.size()); i++) {
			data.lastWeek.add(new CareerData.RankEntry(rows.get(i).name(), rows.get(i).revenue()));
		}
		for (CareerData.Profile profile : data.profiles.values()) {
			profile.weekRevenue = 0;
		}
		if (rows.isEmpty()) {
			return;
		}
		for (int i = 0; i < Math.min(com.cmsj.data.EconomySettings.shops().rankingPrizes().size(), rows.size()); i++) {
			Row row = rows.get(i);
			BankEngine.credit(server, row.uuid(), com.cmsj.data.EconomySettings.shops().prize(i));
			com.cmsj.tax.TaxEngine.flow(server, "premios", com.cmsj.data.EconomySettings.shops().prize(i));
			ServerPlayer player = server.getPlayerList().getPlayer(row.uuid());
			if (i == 0) {
				if (player != null) {
					Advancements.grant(player, "top_shopkeeper");
				} else {
					data.profiles.get(row.uuid()).pendingTopAward = true;
				}
			}
		}
		MarketEngine.broadcast(server, () -> {
			MutableComponent msg = Component.literal(Lang.t("[Lojas] Fim da semana! Maiores lojistas: ",
					"[Shops] Week over! Top shopkeepers: ")).withStyle(ChatFormatting.GOLD);
			for (int i = 0; i < Math.min(com.cmsj.data.EconomySettings.shops().rankingPrizes().size(), rows.size()); i++) {
				Row row = rows.get(i);
				msg.append(Component.literal((i == 0 ? "" : " • ") + (i + 1) + "º " + row.name() + " ")
						.withStyle(i == 0 ? ChatFormatting.YELLOW : ChatFormatting.WHITE))
						.append(Component.literal(Economy.format(row.revenue())).withStyle(ChatFormatting.GREEN))
						.append(Component.literal(" (+" + Economy.format(com.cmsj.data.EconomySettings.shops().prize(i)) + ")").withStyle(ChatFormatting.GRAY));
			}
			return msg;
		});
	}

	/** Texto do comando /lojas: top da semana atual e da semana passada. */
	public static List<Component> describe(MinecraftServer server, UUID viewer) {
		List<Component> lines = new ArrayList<>();
		List<Row> rows = current(server);
		int left = hoursLeft(server);
		lines.add(Component.literal(Lang.t("— Ranking de lojistas da semana —", "— Weekly shopkeeper ranking —"))
				.withStyle(ChatFormatting.GOLD));
		lines.add(Component.literal(Lang.t("Fecha em ", "Ends in ") + left / MarketEngine.HOURS_PER_DAY + "d "
				+ left % MarketEngine.HOURS_PER_DAY + "h • " + Lang.t("prêmios: ", "prizes: ")
				+ Economy.format(com.cmsj.data.EconomySettings.shops().prize(0)) + " / " + Economy.format(com.cmsj.data.EconomySettings.shops().prize(1)) + " / " + Economy.format(com.cmsj.data.EconomySettings.shops().prize(2)))
				.withStyle(ChatFormatting.GRAY));
		if (rows.isEmpty()) {
			lines.add(Component.literal(Lang.t("Nenhuma loja vendeu nesta semana ainda.", "No shop has sold this week yet."))
					.withStyle(ChatFormatting.GRAY));
		}
		for (int i = 0; i < Math.min(TOP, rows.size()); i++) {
			Row row = rows.get(i);
			lines.add(Component.literal((i + 1) + "º " + row.name() + "  ")
					.withStyle(row.uuid().equals(viewer) ? ChatFormatting.YELLOW : ChatFormatting.WHITE)
					.append(Component.literal(Economy.format(row.revenue())).withStyle(ChatFormatting.GREEN)));
		}
		int mine = rankOf(rows, viewer);
		if (mine > TOP) {
			lines.add(Component.literal(Lang.t("Você: ", "You: ") + mine + "º • " + Economy.format(rows.get(mine - 1).revenue()))
					.withStyle(ChatFormatting.YELLOW));
		}
		List<CareerData.RankEntry> last = CareerEngine.data(server).lastWeek;
		if (!last.isEmpty()) {
			lines.add(Component.literal(Lang.t("Semana passada: ", "Last week: ") + last.getFirst().name() + " ("
					+ Economy.format(last.getFirst().revenue()) + ")").withStyle(ChatFormatting.GRAY));
		}
		return lines;
	}
}
