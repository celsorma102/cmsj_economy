package com.cmsj.firm;

import com.cmsj.Lang;
import com.cmsj.bank.BankData;
import com.cmsj.bank.BankEngine;
import com.cmsj.career.CareerData;
import com.cmsj.career.CareerEngine;
import com.cmsj.data.EconomySettings;
import com.cmsj.economy.Economy;
import com.cmsj.land.LandData;
import com.cmsj.land.LandEngine;
import com.cmsj.market.MarketCatalog;
import com.cmsj.market.MarketCategory;
import com.cmsj.market.MarketEngine;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Empresas de jogadores (fase 1): abrir e fechar, caixa próprio, membros com cargos, lojas e terrenos
 * vinculados e a especialidade (uma categoria do mercado) que faz as lojas venderem mais desses produtos.
 */
public final class FirmEngine {
	private FirmEngine() {
	}

	public record Result(boolean success, String message) {
	}

	private static Result ok(String message) {
		return new Result(true, message);
	}

	private static Result fail(String message) {
		return new Result(false, message);
	}

	private static final Pattern NAME = Pattern.compile("[\\p{L}\\p{N} .&'-]+");
	public static final int NAME_MIN = 3;
	public static final int NAME_MAX = 24;
	/** Horas de faturamento guardadas (o "hoje" da tela). */
	private static final int HISTORY = MarketEngine.HOURS_PER_DAY;

	public static FirmData data(MinecraftServer server) {
		return server.getDataStorage().computeIfAbsent(FirmData.TYPE);
	}

	public static FirmData.Firm of(MinecraftServer server, UUID player) {
		return data(server).of(player);
	}

	public static FirmData.Firm get(MinecraftServer server, int id) {
		return data(server).get(id);
	}

	public static String roleName(int role) {
		return switch (role) {
			case FirmData.OWNER -> Lang.t("Dono", "Owner");
			case FirmData.MANAGER -> Lang.t("Gerente", "Manager");
			default -> Lang.t("Funcionário", "Employee");
		};
	}

	public static MarketCategory specialty(FirmData.Firm firm) {
		try {
			return MarketCategory.valueOf(firm.specialty);
		} catch (IllegalArgumentException e) {
			return MarketCategory.MISC;
		}
	}

	// ------------------------------------------------------------------ dinheiro do jogador

	/** Tira da conta e, se faltar, do bolso (tudo ou nada). */
	private static boolean charge(MinecraftServer server, UUID player, long cents) {
		BankData bank = BankEngine.data(server);
		long account = bank.account(player);
		long wallet = Economy.getBalance(server, player);
		if (account + wallet < cents) {
			return false;
		}
		long fromAccount = Math.min(account, cents);
		bank.accounts.put(player, account - fromAccount);
		bank.markDirty();
		if (cents > fromAccount) {
			Economy.add(server, player, -(cents - fromAccount));
		}
		return true;
	}

	// ------------------------------------------------------------------ abrir e fechar

	/** Nome limpo (espaços extras tirados) ou null se não serve. */
	public static String cleanName(String raw) {
		String name = raw == null ? "" : raw.trim().replaceAll("\\s+", " ");
		if (name.length() < NAME_MIN || name.length() > NAME_MAX || !NAME.matcher(name).matches()) {
			return null;
		}
		return name;
	}

	public static Result create(ServerPlayer player, String rawName, int categoryIndex) {
		MinecraftServer server = player.level().getServer();
		var settings = EconomySettings.firms();
		FirmData data = data(server);
		if (data.of(player.getUUID()) != null) {
			return fail(Lang.t("Você já faz parte de uma empresa.", "You're already part of a company."));
		}
		int level = CareerEngine.level(server, player.getUUID());
		if (level < settings.minCareerLevel()) {
			return fail(Lang.t("Empresas liberam no nível " + settings.minCareerLevel() + " da carreira.",
					"Companies unlock at career level " + settings.minCareerLevel() + "."));
		}
		String name = cleanName(rawName);
		if (name == null) {
			return fail(Lang.t("Nome inválido: de " + NAME_MIN + " a " + NAME_MAX + " letras, números ou espaços.",
					"Invalid name: " + NAME_MIN + " to " + NAME_MAX + " letters, digits or spaces."));
		}
		for (FirmData.Firm other : data.firms.values()) {
			if (other.name.equalsIgnoreCase(name)) {
				return fail(Lang.t("Já existe uma empresa com esse nome.", "A company with that name already exists."));
			}
		}
		MarketCategory[] categories = MarketCategory.values();
		if (categoryIndex < 0 || categoryIndex >= categories.length) {
			return fail(Lang.t("Escolha o tipo de produto da empresa.", "Pick the company's product type."));
		}
		if (!charge(server, player.getUUID(), settings.price())) {
			return fail(Lang.t("Dinheiro insuficiente: abrir custa " + Economy.format(settings.price()) + " (conta + bolso).",
					"Not enough money: opening costs " + Economy.format(settings.price()) + " (account + pocket)."));
		}
		Map<UUID, FirmData.Member> members = new LinkedHashMap<>();
		members.put(player.getUUID(), new FirmData.Member(player.getName().getString(), FirmData.OWNER));
		FirmData.Firm firm = new FirmData.Firm(data.nextId++, name, ticker(server, name), categories[categoryIndex].name(), 0,
				members, Map.of(), 0, List.of(), 0, MarketEngine.data(server).totalHours, MarketEngine.HOURS_PER_DAY, 0, 0);
		data.firms.put(firm.id, firm);
		data.markDirty();
		return ok(Lang.t("Empresa \"" + name + "\" aberta! Vincule suas lojas e terrenos a ela.",
				"Company \"" + name + "\" opened! Link your shops and plots to it."));
	}

	/** Código de 4 letras + número, sem repetir nenhum da bolsa nem de outra empresa. */
	private static String ticker(MinecraftServer server, String name) {
		Set<String> used = new HashSet<>();
		BankEngine.data(server).companies.forEach(c -> used.add(c.ticker));
		data(server).firms.values().forEach(f -> used.add(f.ticker));
		String plain = Normalizer.normalize(name, Normalizer.Form.NFD).replaceAll("[^A-Za-z0-9 ]", "").toUpperCase()
				.trim();
		String[] words = plain.isEmpty() ? new String[]{"FIRM"} : plain.split(" +");
		String first = words[0];
		String last = words[words.length - 1];
		String base = words.length == 1
				? (first + "XXXX").substring(0, 4)
				: (first + "XX").substring(0, 2) + (last + "XX").substring(0, 2);
		for (int n = 3; n < 100; n++) {
			if (used.add(base + n)) {
				return base + n;
			}
		}
		return base + used.size();
	}

	public static Result close(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		FirmData data = data(server);
		FirmData.Firm firm = data.of(player.getUUID());
		if (firm == null || firm.roleOf(player.getUUID()) != FirmData.OWNER) {
			return fail(Lang.t("Só o dono pode fechar a empresa.", "Only the owner can close the company."));
		}
		long cash = firm.cash;
		BankEngine.credit(server, player.getUUID(), cash);
		for (UUID member : new ArrayList<>(firm.members.keySet())) {
			unlinkAssets(server, member, firm.id);
			if (!member.equals(player.getUUID())) {
				notify(server, member, () -> Lang.t("[Empresa] " + firm.name + " foi fechada pelo dono.",
						"[Company] " + firm.name + " was closed by its owner."), ChatFormatting.GOLD);
			}
		}
		data.firms.remove(firm.id);
		data.markDirty();
		return ok(Lang.t("Empresa fechada. " + Economy.format(cash) + " do caixa foram para a sua conta.",
				"Company closed. " + Economy.format(cash) + " from its cash went to your account."));
	}

	// ------------------------------------------------------------------ caixa

	public static Result deposit(ServerPlayer player, long cents) {
		MinecraftServer server = player.level().getServer();
		FirmData.Firm firm = of(server, player.getUUID());
		if (firm == null) {
			return fail(Lang.t("Você não está em nenhuma empresa.", "You're not in a company."));
		}
		if (cents <= 0) {
			return fail(Lang.t("Digite um valor.", "Type an amount."));
		}
		if (!charge(server, player.getUUID(), cents)) {
			return fail(Lang.t("Dinheiro insuficiente (conta + bolso).", "Not enough money (account + pocket)."));
		}
		firm.cash += cents;
		data(server).markDirty();
		return ok(Lang.t("Aportou " + Economy.format(cents) + " no caixa da empresa.",
				"Put " + Economy.format(cents) + " into the company's cash."));
	}

	/** Pró-labore: só o dono saca, e paga uma taxa. */
	public static Result withdraw(ServerPlayer player, long cents) {
		MinecraftServer server = player.level().getServer();
		FirmData.Firm firm = of(server, player.getUUID());
		if (firm == null || firm.roleOf(player.getUUID()) != FirmData.OWNER) {
			return fail(Lang.t("Só o dono pode sacar do caixa.", "Only the owner can withdraw cash."));
		}
		if (cents <= 0) {
			return fail(Lang.t("Digite um valor.", "Type an amount."));
		}
		if (firm.landOwed > 0) {
			return fail(Lang.t("Pague o IPTU atrasado da empresa antes de sacar.", "Pay the company's overdue land tax first."));
		}
		if (cents > firm.cash) {
			return fail(Lang.t("O caixa só tem " + Economy.format(firm.cash) + ".", "The cash only has " + Economy.format(firm.cash) + "."));
		}
		long fee = Math.round(cents * EconomySettings.firms().withdrawFee());
		firm.cash -= cents;
		BankEngine.credit(server, player.getUUID(), cents - fee);
		data(server).markDirty();
		return ok(Lang.t("Sacou " + Economy.format(cents - fee) + " para a sua conta (taxa " + Economy.format(fee) + ").",
				"Withdrew " + Economy.format(cents - fee) + " to your account (fee " + Economy.format(fee) + ")."));
	}

	/** Paga o IPTU atrasado dos terrenos da empresa com o caixa. */
	public static Result payLandTax(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		FirmData.Firm firm = of(server, player.getUUID());
		if (firm == null || firm.roleOf(player.getUUID()) > FirmData.MANAGER) {
			return fail(Lang.t("Só dono ou gerente pagam contas da empresa.", "Only the owner or a manager pays company bills."));
		}
		if (firm.landOwed <= 0) {
			return fail(Lang.t("Nenhum IPTU atrasado.", "No overdue land tax."));
		}
		long paid = Math.min(firm.cash, firm.landOwed);
		if (paid <= 0) {
			return fail(Lang.t("O caixa está vazio: faça um aporte.", "The cash is empty: put money in."));
		}
		firm.cash -= paid;
		firm.landOwed -= paid;
		if (firm.landOwed <= 0) {
			firm.landOwed = 0;
			firm.landOverdue = 0;
		}
		data(server).markDirty();
		return ok(firm.landOwed == 0 ? Lang.t("IPTU da empresa quitado!", "Company land tax paid off!")
				: Lang.t("Pago " + Economy.format(paid) + ". Ainda deve " + Economy.format(firm.landOwed) + ".",
						"Paid " + Economy.format(paid) + ". Still owes " + Economy.format(firm.landOwed) + "."));
	}

	// ------------------------------------------------------------------ membros

	public static Result invite(ServerPlayer player, String name) {
		MinecraftServer server = player.level().getServer();
		FirmData data = data(server);
		FirmData.Firm firm = data.of(player.getUUID());
		if (firm == null || firm.roleOf(player.getUUID()) > FirmData.MANAGER) {
			return fail(Lang.t("Só dono ou gerente convidam.", "Only the owner or a manager can invite."));
		}
		ServerPlayer target = server.getPlayerList().getPlayerByName(name.trim());
		if (target == null) {
			return fail(Lang.t("Jogador \"" + name.trim() + "\" não está online.", "Player \"" + name.trim() + "\" isn't online."));
		}
		if (data.of(target.getUUID()) != null) {
			return fail(Lang.t(target.getName().getString() + " já faz parte de uma empresa.",
					target.getName().getString() + " is already part of a company."));
		}
		if (firm.members.size() + firm.invites.size() >= EconomySettings.firms().maxMembers()) {
			return fail(Lang.t("Limite de " + EconomySettings.firms().maxMembers() + " membros (contando convites).",
					"Limit of " + EconomySettings.firms().maxMembers() + " members (invites included)."));
		}
		firm.invites.put(target.getUUID(), target.getName().getString());
		data.markDirty();
		Lang.say(target, () -> Component.literal(Lang.t("[Empresa] " + player.getName().getString() + " convidou você para "
				+ firm.name + ". Aceite em Negócios › Empresa.", "[Company] " + player.getName().getString() + " invited you to "
				+ firm.name + ". Accept in Business › Company.")).withStyle(ChatFormatting.AQUA));
		return ok(Lang.t("Convite enviado para " + target.getName().getString() + ".",
				"Invite sent to " + target.getName().getString() + "."));
	}

	public static Result cancelInvite(ServerPlayer player, String uuid) {
		MinecraftServer server = player.level().getServer();
		FirmData.Firm firm = of(server, player.getUUID());
		UUID target = parse(uuid);
		if (firm == null || firm.roleOf(player.getUUID()) > FirmData.MANAGER || target == null
				|| firm.invites.remove(target) == null) {
			return fail(Lang.t("Convite não encontrado.", "Invite not found."));
		}
		data(server).markDirty();
		return ok(Lang.t("Convite cancelado.", "Invite cancelled."));
	}

	public static Result answerInvite(ServerPlayer player, int firmId, boolean accept) {
		MinecraftServer server = player.level().getServer();
		FirmData data = data(server);
		FirmData.Firm firm = data.get(firmId);
		if (firm == null || !firm.invites.containsKey(player.getUUID())) {
			return fail(Lang.t("Esse convite não vale mais.", "That invite is no longer valid."));
		}
		firm.invites.remove(player.getUUID());
		if (!accept) {
			data.markDirty();
			return ok(Lang.t("Convite recusado.", "Invite declined."));
		}
		if (data.of(player.getUUID()) != null) {
			data.markDirty();
			return fail(Lang.t("Saia da sua empresa antes de entrar em outra.", "Leave your company before joining another."));
		}
		firm.members.put(player.getUUID(), new FirmData.Member(player.getName().getString(), FirmData.EMPLOYEE));
		// Um convite aceito apaga os outros.
		data.firms.values().forEach(f -> f.invites.remove(player.getUUID()));
		data.markDirty();
		notifyMembers(server, firm, player.getUUID(), () -> Lang.t("[Empresa] " + player.getName().getString() + " entrou na empresa.",
				"[Company] " + player.getName().getString() + " joined the company."), ChatFormatting.AQUA);
		return ok(Lang.t("Você entrou em " + firm.name + " como funcionário!", "You joined " + firm.name + " as an employee!"));
	}

	public static Result kick(ServerPlayer player, String uuid) {
		MinecraftServer server = player.level().getServer();
		FirmData.Firm firm = of(server, player.getUUID());
		UUID target = parse(uuid);
		if (firm == null || target == null || !firm.members.containsKey(target)) {
			return fail(Lang.t("Membro não encontrado.", "Member not found."));
		}
		int myRole = firm.roleOf(player.getUUID());
		int theirRole = firm.roleOf(target);
		if (target.equals(player.getUUID()) || myRole > FirmData.MANAGER || theirRole <= myRole) {
			return fail(Lang.t("Você não pode tirar esse membro.", "You can't remove that member."));
		}
		FirmData.Member removed = firm.members.remove(target);
		unlinkAssets(server, target, firm.id);
		data(server).markDirty();
		notify(server, target, () -> Lang.t("[Empresa] Você foi removido de " + firm.name + ".",
				"[Company] You were removed from " + firm.name + "."), ChatFormatting.GOLD);
		return ok(Lang.t(removed.name + " saiu da empresa.", removed.name + " left the company."));
	}

	/** O dono troca o cargo de um membro entre gerente e funcionário. */
	public static Result toggleRole(ServerPlayer player, String uuid) {
		MinecraftServer server = player.level().getServer();
		FirmData.Firm firm = of(server, player.getUUID());
		UUID target = parse(uuid);
		if (firm == null || firm.roleOf(player.getUUID()) != FirmData.OWNER || target == null) {
			return fail(Lang.t("Só o dono muda cargos.", "Only the owner changes roles."));
		}
		FirmData.Member member = firm.members.get(target);
		if (member == null || member.role == FirmData.OWNER) {
			return fail(Lang.t("Membro não encontrado.", "Member not found."));
		}
		member.role = member.role == FirmData.MANAGER ? FirmData.EMPLOYEE : FirmData.MANAGER;
		data(server).markDirty();
		notify(server, target, () -> Lang.t("[Empresa] Seu cargo em " + firm.name + " agora é " + roleName(member.role) + ".",
				"[Company] Your role at " + firm.name + " is now " + roleName(member.role) + "."), ChatFormatting.AQUA);
		return ok(Lang.t(member.name + " agora é " + roleName(member.role) + ".", member.name + " is now " + roleName(member.role) + "."));
	}

	public static Result leave(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		FirmData.Firm firm = of(server, player.getUUID());
		if (firm == null) {
			return fail(Lang.t("Você não está em nenhuma empresa.", "You're not in a company."));
		}
		if (firm.roleOf(player.getUUID()) == FirmData.OWNER) {
			return fail(Lang.t("O dono não sai: feche a empresa.", "The owner can't leave: close the company instead."));
		}
		firm.members.remove(player.getUUID());
		unlinkAssets(server, player.getUUID(), firm.id);
		data(server).markDirty();
		notifyMembers(server, firm, null, () -> Lang.t("[Empresa] " + player.getName().getString() + " saiu da empresa.",
				"[Company] " + player.getName().getString() + " left the company."), ChatFormatting.GOLD);
		return ok(Lang.t("Você saiu de " + firm.name + ".", "You left " + firm.name + "."));
	}

	// ------------------------------------------------------------------ lojas e terrenos

	public static Result linkShop(ServerPlayer player, int shopId) {
		MinecraftServer server = player.level().getServer();
		FirmData.Firm firm = of(server, player.getUUID());
		if (firm == null) {
			return fail(Lang.t("Você não está em nenhuma empresa.", "You're not in a company."));
		}
		for (CareerData.Shop shop : CareerEngine.profile(server, player.getUUID()).shops) {
			if (shop.id == shopId) {
				boolean link = shop.company != firm.id;
				shop.company = link ? firm.id : -1;
				CareerEngine.data(server).markDirty();
				return ok(link ? Lang.t("Loja vinculada: a renda dela vai para o caixa de " + firm.name + ".",
						"Shop linked: its income goes to " + firm.name + "'s cash.")
						: Lang.t("Loja desvinculada: a renda volta para a sua conta.", "Shop unlinked: its income goes back to your account."));
			}
		}
		return fail(Lang.t("Só dá para vincular lojas suas.", "You can only link your own shops."));
	}

	public static Result linkPlot(ServerPlayer player, String dimension, int x, int z) {
		MinecraftServer server = player.level().getServer();
		FirmData.Firm firm = of(server, player.getUUID());
		if (firm == null) {
			return fail(Lang.t("Você não está em nenhuma empresa.", "You're not in a company."));
		}
		LandData land = LandEngine.data(server);
		LandData.Plot plot = land.at(dimension, x, z);
		if (plot == null || !plot.owner.equals(player.getUUID())) {
			return fail(Lang.t("Só dá para vincular terrenos seus.", "You can only link your own plots."));
		}
		boolean link = plot.company != firm.id;
		plot.company = link ? firm.id : -1;
		land.markDirty();
		return ok(link ? Lang.t("Terreno vinculado: todos da empresa podem construir nele, e o IPTU sai do caixa.",
				"Plot linked: everyone in the company can build there, and the land tax comes from the cash.")
				: Lang.t("Terreno desvinculado: volta a ser só seu.", "Plot unlinked: it's only yours again."));
	}

	/** Tira da empresa as lojas e os terrenos de um jogador (ao sair, ser removido ou fechar). */
	private static void unlinkAssets(MinecraftServer server, UUID player, int firmId) {
		for (CareerData.Shop shop : CareerEngine.profile(server, player).shops) {
			if (shop.company == firmId) {
				shop.company = -1;
			}
		}
		CareerEngine.data(server).markDirty();
		LandData land = LandEngine.data(server);
		for (LandData.Plot plot : land.plotsOf(player)) {
			if (plot.company == firmId) {
				plot.company = -1;
			}
		}
		land.markDirty();
	}

	// ------------------------------------------------------------------ ganchos das lojas e terrenos

	/** Empresa ativa da loja (a loja só conta se o dono ainda é membro). */
	public static FirmData.Firm firmOfShop(MinecraftServer server, UUID shopOwner, CareerData.Shop shop) {
		if (shop.company < 0) {
			return null;
		}
		FirmData.Firm firm = get(server, shop.company);
		if (firm == null || !firm.members.containsKey(shopOwner)) {
			shop.company = -1;
			return null;
		}
		return firm;
	}

	/** O item é da especialidade da empresa dona da loja? */
	public static boolean isSpecialty(FirmData.Firm firm, MarketCatalog.Entry entry) {
		return firm != null && entry != null && entry.category().name().equals(firm.specialty);
	}

	/** Clientes a mais por hora nas lojas de empresa. */
	public static int customerBonus(FirmData.Firm firm) {
		return firm == null ? 0 : EconomySettings.firms().customerBonus();
	}

	/** Receita com o bônus da especialidade (clientes pagam mais pelo produto de especialista). */
	public static long withSpecialty(FirmData.Firm firm, MarketCatalog.Entry entry, long revenue) {
		return isSpecialty(firm, entry) ? Math.round(revenue * (1 + EconomySettings.firms().specialtyBonus())) : revenue;
	}

	/** Entrada no caixa da empresa (vendas das lojas). */
	public static void credit(MinecraftServer server, FirmData.Firm firm, long cents) {
		if (cents <= 0) {
			return;
		}
		firm.cash += cents;
		firm.pendingRevenue += cents;
		firm.revenueTotal += cents;
		data(server).markDirty();
	}

	/** Membro da empresa do terreno (dá acesso para construir). */
	public static boolean isMemberOf(MinecraftServer server, int firmId, UUID player) {
		FirmData.Firm firm = get(server, firmId);
		return firm != null && firm.members.containsKey(player);
	}

	/** Nome da empresa do terreno, ou null. */
	public static String nameOf(MinecraftServer server, int firmId) {
		FirmData.Firm firm = get(server, firmId);
		return firm == null ? null : firm.name;
	}

	// ------------------------------------------------------------------ hora a hora

	public static void hourly(MinecraftServer server) {
		FirmData data = data(server);
		if (data.firms.isEmpty()) {
			return;
		}
		var land = EconomySettings.land();
		LandData landData = LandEngine.data(server);
		for (FirmData.Firm firm : data.firms.values()) {
			firm.history.add(firm.pendingRevenue);
			firm.pendingRevenue = 0;
			while (firm.history.size() > HISTORY) {
				firm.history.removeFirst();
			}
			// IPTU dos terrenos vinculados: o relógio anda com algum membro online.
			List<LandData.Plot> plots = landData.plotsOfFirm(firm.id);
			plots.removeIf(p -> !firm.members.containsKey(p.owner));
			if (plots.isEmpty() || firm.members.keySet().stream().noneMatch(u -> server.getPlayerList().getPlayer(u) != null)) {
				continue;
			}
			if (--firm.hoursToTax > 0) {
				continue;
			}
			firm.hoursToTax = MarketEngine.HOURS_PER_DAY;
			long due = land.dailyTax() * plots.size() + firm.landOwed;
			long paid = Math.min(firm.cash, due);
			firm.cash -= paid;
			firm.landOwed = due - paid;
			if (firm.landOwed <= 0) {
				firm.landOwed = 0;
				firm.landOverdue = 0;
				continue;
			}
			firm.landOverdue++;
			if (firm.landOverdue > land.graceDays()) {
				// O terreno mais novo sai da empresa (volta só para o dono dele, que não perde nada).
				LandData.Plot newest = plots.stream().max(Comparator.comparingLong(p -> p.boughtAt)).orElseThrow();
				newest.company = -1;
				landData.markDirty();
				firm.landOwed = Math.max(0, firm.landOwed - land.dailyTax() * firm.landOverdue);
				firm.landOverdue = firm.landOwed > 0 ? land.graceDays() : 0;
				notifyMembers(server, firm, null, () -> Lang.t("[Empresa] IPTU atrasado: o terreno em " + (newest.x * 16) + ", "
						+ (newest.z * 16) + " saiu da empresa.", "[Company] Overdue land tax: the plot at " + (newest.x * 16)
						+ ", " + (newest.z * 16) + " left the company."), ChatFormatting.RED);
			} else {
				notifyMembers(server, firm, null, () -> Lang.t("[Empresa] Caixa sem dinheiro para o IPTU: deve "
						+ Economy.format(firm.landOwed) + ".", "[Company] Not enough cash for land tax: owes "
						+ Economy.format(firm.landOwed) + "."), ChatFormatting.RED);
			}
		}
		data.markDirty();
	}

	// ------------------------------------------------------------------ util

	private static UUID parse(String uuid) {
		try {
			return UUID.fromString(uuid);
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	/** Avisa um jogador online; a mensagem é montada no idioma dele. */
	private static void notify(MinecraftServer server, UUID uuid, java.util.function.Supplier<String> message,
			ChatFormatting color) {
		ServerPlayer player = server.getPlayerList().getPlayer(uuid);
		if (player != null) {
			Lang.say(player, () -> Component.literal(message.get()).withStyle(color));
		}
	}

	/** Avisa os membros online (menos {@code except}), cada um no seu idioma. */
	private static void notifyMembers(MinecraftServer server, FirmData.Firm firm, UUID except,
			java.util.function.Supplier<String> message, ChatFormatting color) {
		for (UUID uuid : firm.members.keySet()) {
			if (!uuid.equals(except)) {
				notify(server, uuid, message, color);
			}
		}
	}
}
