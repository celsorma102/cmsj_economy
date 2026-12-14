package com.cmsj.firm;

import com.cmsj.Lang;
import com.cmsj.career.CareerData;
import com.cmsj.career.CareerEngine;
import com.cmsj.economy.Economy;
import com.cmsj.land.LandData;
import com.cmsj.land.LandEngine;
import com.cmsj.market.MarketEngine;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.UUID;

/**
 * Marcos da empresa: 10 níveis. Para subir, a empresa precisa cumprir todas as metas do próximo nível
 * (vendas totais, lojas vinculadas e terrenos). O número de membros não conta: dá para subir jogando só. Cada nível dá um prêmio no caixa e melhorias
 * permanentes, que se somam.
 */
public final class FirmLevels {
	private FirmLevels() {
	}

	/**
	 * Um nível. Metas: {@code revenue} (centavos, vendas totais), {@code shops},
	 * {@code plots}. Melhorias: {@code specialty}/{@code sub} (bônus a mais, fração), {@code customers}
	 * (clientes/h), {@code slots} (membros a mais), {@code feeCut} (desconto na taxa de saque),
	 * {@code loan} (limite de empréstimo a mais, em dias de vendas). {@code prize}: vai para o caixa.
	 */
	public record Level(String pt, String en, long revenue, int shops, int plots, long prize,
			double specialty, double sub, int customers, int slots, double feeCut, double loan) {
		public String name() {
			return Lang.t(pt, en);
		}

		/** As melhorias deste nível, em texto curto. */
		public List<String> perks() {
			List<String> out = new java.util.ArrayList<>();
			if (specialty > 0) {
				out.add(Lang.t("+" + pct(specialty) + " na área principal", "+" + pct(specialty) + " on the main area"));
			}
			if (sub > 0) {
				out.add(Lang.t("+" + pct(sub) + " na sub-área", "+" + pct(sub) + " on the sub-area"));
			}
			if (customers > 0) {
				out.add(Lang.t("+" + customers + " cliente/h por loja", "+" + customers + " customer/h per shop"));
			}
			int index = LEVELS.indexOf(this);
			if (index >= 0) {
				out.add(Lang.t("Até " + SHOP_LIMITS[index] + " lojas na empresa", "Up to " + SHOP_LIMITS[index] + " company shops"));
			}
			if (slots > 0) {
				out.add(Lang.t("+" + slots + " vaga(s) de membro", "+" + slots + " member slot(s)"));
			}
			if (feeCut > 0) {
				out.add(Lang.t("-" + pct(feeCut) + " na taxa de saque", "-" + pct(feeCut) + " withdrawal fee"));
			}
			if (loan > 0) {
				out.add(Lang.t("+" + fmt(loan) + "× vendas no limite do empréstimo", "+" + fmt(loan) + "× sales on the loan limit"));
			}
			if (prize > 0) {
				out.add(Lang.t("Prêmio de " + Economy.format(prize) + " no caixa", Economy.format(prize) + " prize to the cash"));
			}
			return out;
		}
	}

	public static final List<Level> LEVELS = List.of(
			new Level("Startup", "Startup", 0, 0, 0, 0, 0, 0, 0, 0, 0, 0),
			new Level("Pequena empresa", "Small business", 100_000, 2, 0, 10_000, 0.02, 0, 0, 1, 0, 0),
			new Level("Comércio local", "Local trade", 400_000, 3, 0, 25_000, 0, 0.02, 1, 0, 0, 0),
			new Level("Empresa regional", "Regional company", 1_200_000, 4, 1, 50_000, 0.02, 0, 0, 2, 0.01, 0),
			new Level("Rede de lojas", "Store chain", 2_500_000, 5, 1, 80_000, 0.03, 0.03, 0, 0, 0, 1.0),
			new Level("Grande empresa", "Large company", 5_000_000, 6, 2, 120_000, 0, 0, 1, 1, 0.01, 0),
			new Level("Corporação", "Corporation", 9_000_000, 8, 2, 180_000, 0.03, 0.02, 0, 2, 0, 1.0),
			new Level("Conglomerado", "Conglomerate", 15_000_000, 10, 3, 250_000, 0.05, 0, 0, 0, 0.01, 0),
			new Level("Multinacional", "Multinational", 24_000_000, 11, 3, 350_000, 0, 0.05, 1, 2, 0, 1.0),
			new Level("Império", "Empire", 36_000_000, 12, 4, 500_000, 0.05, 0.05, 1, 2, 0.01, 2.0));

	/** Lojas vinculadas que cada nível permite. Sempre dá para cumprir a meta de lojas do nível seguinte. */
	private static final int[] SHOP_LIMITS = {3, 4, 5, 6, 8, 10, 12, 13, 14, 15};

	public static int shopLimitAt(int level) {
		return SHOP_LIMITS[Math.clamp(level, 1, SHOP_LIMITS.length) - 1];
	}

	public static int shopLimit(FirmData.Firm firm) {
		return shopLimitAt(level(firm));
	}

	public static int max() {
		return LEVELS.size();
	}

	/** Nível atual (1 a 10). */
	public static int level(FirmData.Firm firm) {
		return firm == null ? 0 : Math.clamp(firm.finance.level, 1, max());
	}

	private static Level reached(FirmData.Firm firm, int index) {
		return LEVELS.get(index);
	}

	// ------------------------------------------------------------------ melhorias somadas

	/** Bônus a mais na área principal até o nível dado (para a tela). */
	public static double specialtyAt(int level) {
		double sum = 0;
		for (int i = 0; i < Math.min(level, max()); i++) {
			sum += LEVELS.get(i).specialty();
		}
		return sum;
	}

	public static double subAt(int level) {
		double sum = 0;
		for (int i = 0; i < Math.min(level, max()); i++) {
			sum += LEVELS.get(i).sub();
		}
		return sum;
	}

	public static double specialtyBonus(FirmData.Firm firm) {
		double sum = 0;
		for (int i = 0; i < level(firm); i++) {
			sum += reached(firm, i).specialty();
		}
		return sum;
	}

	public static double subBonus(FirmData.Firm firm) {
		double sum = 0;
		for (int i = 0; i < level(firm); i++) {
			sum += reached(firm, i).sub();
		}
		return sum;
	}

	public static int extraCustomers(FirmData.Firm firm) {
		int sum = 0;
		for (int i = 0; i < level(firm); i++) {
			sum += reached(firm, i).customers();
		}
		return sum;
	}

	public static int extraSlots(FirmData.Firm firm) {
		int sum = 0;
		for (int i = 0; i < level(firm); i++) {
			sum += reached(firm, i).slots();
		}
		return sum;
	}

	public static double feeCut(FirmData.Firm firm) {
		double sum = 0;
		for (int i = 0; i < level(firm); i++) {
			sum += reached(firm, i).feeCut();
		}
		return sum;
	}

	public static double extraLoanDays(FirmData.Firm firm) {
		double sum = 0;
		for (int i = 0; i < level(firm); i++) {
			sum += reached(firm, i).loan();
		}
		return sum;
	}

	// ------------------------------------------------------------------ progresso

	/** Contagens atuais para as metas: lojas e terrenos vinculados. */
	public record Progress(long revenue, int shops, int plots) {
		public boolean meets(Level l) {
			return revenue >= l.revenue() && shops >= l.shops() && plots >= l.plots();
		}
	}

	public static Progress progress(MinecraftServer server, FirmData.Firm firm) {
		int shops = 0;
		for (UUID member : firm.members.keySet()) {
			for (CareerData.Shop shop : CareerEngine.profile(server, member).shops) {
				if (shop.company == firm.id) {
					shops++;
				}
			}
		}
		int plots = 0;
		for (LandData.Plot plot : LandEngine.data(server).all()) {
			if (plot.company == firm.id && firm.members.containsKey(plot.owner)) {
				plots++;
			}
		}
		return new Progress(firm.revenueTotal, shops, plots);
	}

	/** Sobe de nível quantas vezes as metas permitirem; paga o prêmio e anuncia. */
	public static void check(MinecraftServer server, FirmData.Firm firm) {
		if (firm.finance.level < 1) {
			firm.finance.level = 1;
		}
		if (firm.finance.level >= max()) {
			return;
		}
		Progress p = progress(server, firm);
		while (firm.finance.level < max() && p.meets(LEVELS.get(firm.finance.level))) {
			Level next = LEVELS.get(firm.finance.level);
			firm.finance.level++;
			long prize = com.cmsj.tax.TaxState.index(next.prize());
			firm.cash += prize;
			com.cmsj.tax.TaxEngine.flow(server, "premios", prize);
			int lv = firm.finance.level;
			String name = firm.name;
			MarketEngine.broadcast(server, () -> Component.literal(Lang.t("[Empresa] ", "[Company] ")).withStyle(ChatFormatting.GOLD)
					.append(Component.literal(Lang.t(name + " chegou ao nível " + lv + ": " + next.name() + "!",
							name + " reached level " + lv + ": " + next.name() + "!")).withStyle(ChatFormatting.YELLOW)));
			for (UUID uuid : firm.members.keySet()) {
				ServerPlayer player = server.getPlayerList().getPlayer(uuid);
				if (player != null) {
					Lang.say(player, () -> Component.literal(Lang.t("Melhorias: ", "Perks: ") + String.join(", ", next.perks()))
							.withStyle(ChatFormatting.GREEN));
					player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
							net.minecraft.sounds.SoundEvents.UI_TOAST_CHALLENGE_COMPLETE.value(), net.minecraft.sounds.SoundSource.PLAYERS, 0.8f, 1f);
				}
			}
		}
		FirmEngine.data(server).markDirty();
	}

	private static String pct(double fraction) {
		return Math.round(fraction * 100) + "%";
	}

	private static String fmt(double value) {
		return value == Math.floor(value) ? String.valueOf((long) value) : String.valueOf(value);
	}
}
