package com.cmsj.bank;

import com.cmsj.Lang;
import com.cmsj.data.EconomySettings;
import com.cmsj.economy.Economy;
import com.cmsj.market.MarketCategory;
import com.cmsj.market.MarketEngine;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Produtos do banco além da conta e dos empréstimos. Todos os prazos contam horas de mercado só
 * enquanto o dono está online, como os empréstimos.
 * <ul>
 *     <li><b>Renda fixa:</b> aplica da conta corrente por um prazo e recebe um rendimento garantido no
 *     fim. Não dá para sacar antes.</li>
 *     <li><b>Seguro de vida:</b> paga uma diária e, ao morrer, perde menos do bolso até o valor coberto.</li>
 *     <li><b>Licenças:</b> pagas por alguns dias, dão bônus na venda de uma categoria no mercado.</li>
 * </ul>
 */
public final class BankProducts {
	private BankProducts() {
	}

	private static BankEngine.Result ok(String message) {
		return new BankEngine.Result(true, message);
	}

	private static BankEngine.Result fail(String message) {
		return new BankEngine.Result(false, message);
	}

	/** Cobra da conta corrente e, se faltar, do bolso. Tudo ou nada. */
	private static boolean charge(MinecraftServer server, BankData data, UUID player, long cents) {
		long account = data.account(player);
		long wallet = Economy.getBalance(server, player);
		if (account + wallet < cents) {
			return false;
		}
		long fromAccount = Math.min(account, cents);
		data.accounts.put(player, account - fromAccount);
		if (cents > fromAccount) {
			Economy.add(server, player, -(cents - fromAccount));
		}
		data.markDirty();
		return true;
	}

	// ------------------------------------------------------------------ renda fixa

	public static BankEngine.Result invest(ServerPlayer player, long amount, int termIndex) {
		MinecraftServer server = player.level().getServer();
		BankData data = BankEngine.data(server);
		EconomySettings.FixedIncome settings = EconomySettings.fixedIncome();
		if (termIndex < 0 || termIndex >= settings.terms().size()) {
			return fail(Lang.t("Prazo inválido.", "Invalid term."));
		}
		List<BankData.Investment> list = data.investmentsOf(player.getUUID());
		if (list.size() >= settings.maxActive()) {
			return fail(Lang.t("Você já tem " + settings.maxActive() + " aplicações. Espere uma vencer.",
					"You already have " + settings.maxActive() + " investments. Wait for one to mature."));
		}
		if (amount < settings.minAmount()) {
			return fail(Lang.t("O valor mínimo é " + Economy.format(settings.minAmount()) + ".",
					"The minimum is " + Economy.format(settings.minAmount()) + "."));
		}
		if (data.account(player.getUUID()) < amount) {
			return fail(Lang.t("Saldo insuficiente na conta corrente. Deposite primeiro.",
					"Not enough in your checking account. Deposit first."));
		}
		EconomySettings.Term term = settings.terms().get(termIndex);
		long payout = Math.round(amount * (1 + term.effectiveRate()));
		int hours = term.days() * MarketEngine.HOURS_PER_DAY;
		data.accounts.put(player.getUUID(), data.account(player.getUUID()) - amount);
		list.add(new BankData.Investment(data.nextId++, amount, payout, hours, hours));
		data.markDirty();
		return ok(Lang.t("Aplicou " + Economy.format(amount) + " por " + term.days() + " dia(s). No vencimento recebe "
						+ Economy.format(payout) + " na conta.",
				"Invested " + Economy.format(amount) + " for " + term.days() + " day(s). At maturity you get "
						+ Economy.format(payout) + " in your account."));
	}

	private static void hourlyInvestments(MinecraftServer server, BankData data) {
		for (var entry : data.investments.entrySet()) {
			UUID uuid = entry.getKey();
			ServerPlayer player = server.getPlayerList().getPlayer(uuid);
			if (player == null) {
				continue;
			}
			Iterator<BankData.Investment> it = entry.getValue().iterator();
			while (it.hasNext()) {
				BankData.Investment inv = it.next();
				if (--inv.hoursLeft > 0) {
					continue;
				}
				it.remove();
				BankEngine.credit(server, uuid, inv.payout);
				com.cmsj.tax.TaxEngine.flow(server, "juros", inv.payout - inv.principal);
				long profit = inv.payout - inv.principal;
				Lang.say(player, () -> Component.literal(Lang.t("[Banco] Renda fixa venceu: ", "[Bank] Investment matured: "))
						.withStyle(ChatFormatting.GREEN)
						.append(Component.literal(Economy.format(inv.payout) + Lang.t(" na conta (+", " in your account (+")
								+ Economy.format(profit) + ").").withStyle(ChatFormatting.GOLD)));
			}
		}
		data.markDirty();
	}

	// ------------------------------------------------------------------ seguro de vida

	/** Contrata (ou troca) o plano {@code planIndex}; -1 cancela. A primeira diária é cobrada na hora. */
	public static BankEngine.Result insure(ServerPlayer player, int planIndex) {
		MinecraftServer server = player.level().getServer();
		BankData data = BankEngine.data(server);
		UUID uuid = player.getUUID();
		if (planIndex < 0) {
			if (data.insurance.remove(uuid) == null) {
				return fail(Lang.t("Você não tem seguro.", "You have no insurance."));
			}
			data.markDirty();
			return ok(Lang.t("Seguro cancelado. Ao morrer, volta a perder " + percent(EconomySettings.bank().deathLoss()) + " do bolso.",
					"Insurance cancelled. You lose " + percent(EconomySettings.bank().deathLoss()) + " of your pocket on death again."));
		}
		List<EconomySettings.Plan> plans = EconomySettings.insurance().plans();
		if (planIndex >= plans.size()) {
			return fail(Lang.t("Plano inválido.", "Invalid plan."));
		}
		BankData.Policy current = data.insurance.get(uuid);
		if (current != null && current.plan == planIndex) {
			return fail(Lang.t("Esse plano já está ativo.", "That plan is already active."));
		}
		EconomySettings.Plan plan = plans.get(planIndex);
		if (!charge(server, data, uuid, plan.dailyPrice())) {
			return fail(Lang.t("Sem dinheiro para a primeira diária (" + Economy.format(plan.dailyPrice()) + ").",
					"Not enough money for the first day (" + Economy.format(plan.dailyPrice()) + ")."));
		}
		data.insurance.put(uuid, new BankData.Policy(planIndex, MarketEngine.HOURS_PER_DAY));
		data.markDirty();
		return ok(Lang.t("Seguro ativo: cobre até " + Economy.format(plan.coverage()) + " do bolso por "
						+ Economy.format(plan.dailyPrice()) + "/dia.",
				"Insurance active: covers up to " + Economy.format(plan.coverage()) + " of your pocket for "
						+ Economy.format(plan.dailyPrice()) + "/day."));
	}

	/** Plano ativo do jogador, ou null. */
	public static EconomySettings.Plan planOf(BankData data, UUID player) {
		BankData.Policy policy = data.insurance.get(player);
		List<EconomySettings.Plan> plans = EconomySettings.insurance().plans();
		return policy == null || policy.plan < 0 || policy.plan >= plans.size() ? null : plans.get(policy.plan);
	}

	/** Quanto se perde do bolso {@code wallet} ao morrer, com ou sem seguro. */
	public static long deathLoss(MinecraftServer server, UUID player, long wallet) {
		double normal = EconomySettings.bank().deathLoss();
		EconomySettings.Plan plan = planOf(BankEngine.data(server), player);
		if (plan == null) {
			return Math.round(wallet * normal);
		}
		long covered = Math.min(wallet, plan.coverage());
		double insured = Math.min(normal, EconomySettings.insurance().deathLoss());
		return Math.round(covered * insured + (wallet - covered) * normal);
	}

	private static void hourlyInsurance(MinecraftServer server, BankData data) {
		Iterator<Map.Entry<UUID, BankData.Policy>> it = data.insurance.entrySet().iterator();
		while (it.hasNext()) {
			var entry = it.next();
			UUID uuid = entry.getKey();
			BankData.Policy policy = entry.getValue();
			ServerPlayer player = server.getPlayerList().getPlayer(uuid);
			if (player == null) {
				continue;
			}
			EconomySettings.Plan plan = planOf(data, uuid);
			if (plan == null) {
				it.remove(); // o plano sumiu do settings.json
				continue;
			}
			if (--policy.hoursToBill > 0) {
				continue;
			}
			if (charge(server, data, uuid, plan.dailyPrice())) {
				policy.hoursToBill = MarketEngine.HOURS_PER_DAY;
				Lang.say(player, () -> Component.literal(Lang.t("[Banco] Diária do seguro: -", "[Bank] Insurance fee: -")
						+ Economy.format(plan.dailyPrice())).withStyle(ChatFormatting.GRAY));
			} else {
				it.remove();
				Lang.say(player, () -> Component.literal(Lang.t("[Banco] Seguro cancelado: sem dinheiro para a diária.",
						"[Bank] Insurance cancelled: not enough money for the fee.")).withStyle(ChatFormatting.RED));
			}
		}
		data.markDirty();
	}

	// ------------------------------------------------------------------ licenças

	/** Compra ou renova a licença da categoria (ordinal de {@link MarketCategory}). */
	public static BankEngine.Result buyLicense(ServerPlayer player, int categoryOrdinal) {
		MinecraftServer server = player.level().getServer();
		BankData data = BankEngine.data(server);
		EconomySettings.Licenses settings = EconomySettings.licenses();
		if (categoryOrdinal < 0 || categoryOrdinal >= MarketCategory.values().length) {
			return fail(Lang.t("Categoria inválida.", "Invalid category."));
		}
		MarketCategory category = MarketCategory.values()[categoryOrdinal];
		Map<String, Integer> owned = data.licensesOf(player.getUUID());
		boolean renew = owned.containsKey(category.name());
		if (!renew && owned.size() >= settings.maxActive()) {
			return fail(Lang.t("Você já tem " + settings.maxActive() + " licenças. Espere uma vencer.",
					"You already have " + settings.maxActive() + " licenses. Wait for one to expire."));
		}
		if (!charge(server, data, player.getUUID(), settings.cost())) {
			return fail(Lang.t("A licença custa " + Economy.format(settings.cost()) + " (conta ou bolso).",
					"The license costs " + Economy.format(settings.cost()) + " (account or pocket)."));
		}
		owned.merge(category.name(), settings.days() * MarketEngine.HOURS_PER_DAY, Integer::sum);
		data.markDirty();
		String bonus = "+" + percent(settings.sellBonus());
		return ok(renew
				? Lang.t("Licença de " + category.label() + " renovada por mais " + settings.days() + " dias.",
						category.label() + " license renewed for " + settings.days() + " more days.")
				: Lang.t("Licença de " + category.label() + ": " + bonus + " na venda por " + settings.days() + " dias.",
						category.label() + " license: " + bonus + " when selling for " + settings.days() + " days."));
	}

	/** Bônus de venda da licença do jogador para a categoria (0 sem licença). */
	public static double licenseBonus(MinecraftServer server, UUID player, MarketCategory category) {
		Map<String, Integer> owned = BankEngine.data(server).licenses.get(player);
		return owned != null && owned.containsKey(category.name()) ? EconomySettings.licenses().sellBonus() : 0;
	}

	private static void hourlyLicenses(MinecraftServer server, BankData data) {
		for (var entry : data.licenses.entrySet()) {
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			if (player == null) {
				continue;
			}
			Iterator<Map.Entry<String, Integer>> it = entry.getValue().entrySet().iterator();
			while (it.hasNext()) {
				var license = it.next();
				int left = license.getValue() - 1;
				MarketCategory category = categoryOf(license.getKey());
				if (left <= 0 || category == null) {
					it.remove();
					if (category != null) {
						Lang.say(player, () -> Component.literal(Lang.t("[Banco] Sua licença de " + category.label() + " venceu.",
								"[Bank] Your " + category.label() + " license expired.")).withStyle(ChatFormatting.GOLD));
					}
					continue;
				}
				license.setValue(left);
				if (left == MarketEngine.HOURS_PER_DAY) {
					Lang.say(player, () -> Component.literal(Lang.t("[Banco] Sua licença de " + category.label() + " vence em 1 dia.",
							"[Bank] Your " + category.label() + " license expires in 1 day.")).withStyle(ChatFormatting.GOLD));
				}
			}
		}
		data.markDirty();
	}

	private static MarketCategory categoryOf(String name) {
		try {
			return MarketCategory.valueOf(name);
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	// ------------------------------------------------------------------ hora a hora

	public static void hourly(MinecraftServer server, BankData data) {
		hourlyInvestments(server, data);
		hourlyInsurance(server, data);
		hourlyLicenses(server, data);
	}

	private static String percent(double fraction) {
		double v = fraction * 100;
		return (v == Math.floor(v) ? String.valueOf((long) v) : String.format(java.util.Locale.ROOT, "%.1f", v)) + "%";
	}
}
