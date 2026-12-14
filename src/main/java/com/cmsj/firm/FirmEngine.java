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
			case FirmData.OWNER -> "CEO";
			case FirmData.COO -> "COO";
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

	public static Result create(ServerPlayer player, String rawName, int categoryIndex, int subIndex) {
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
		if (subIndex < 0 || subIndex >= categories.length || subIndex == categoryIndex) {
			return fail(Lang.t("Escolha uma sub-área diferente da área principal.", "Pick a sub-area different from the main one."));
		}
		if (!charge(server, player.getUUID(), settings.openCost())) {
			return fail(Lang.t("Dinheiro insuficiente: abrir custa " + Economy.format(settings.openCost()) + " (conta + bolso).",
					"Not enough money: opening costs " + Economy.format(settings.openCost()) + " (account + pocket)."));
		}
		Map<UUID, FirmData.Member> members = new LinkedHashMap<>();
		members.put(player.getUUID(), new FirmData.Member(player.getName().getString(), FirmData.OWNER));
		FirmData.Firm firm = new FirmData.Firm(data.nextId++, name, ticker(server, name), categories[categoryIndex].name(), 0,
				members, Map.of(), 0, List.of(), 0, MarketEngine.data(server).totalHours, MarketEngine.HOURS_PER_DAY, 0, 0,
				categories[subIndex].name());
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

	/** O dono troca a sub-área (não pode ser igual à área principal). */
	public static Result setSubSpecialty(ServerPlayer player, int subIndex) {
		MinecraftServer server = player.level().getServer();
		FirmData.Firm firm = of(server, player.getUUID());
		if (firm == null || !FirmData.isOwner(firm.roleOf(player.getUUID()))) {
			return fail(Lang.t("Só CEO e COO mudam a sub-área.", "Only the CEO and COO change the sub-area."));
		}
		MarketCategory[] categories = MarketCategory.values();
		if (subIndex < 0 || subIndex >= categories.length || categories[subIndex].name().equals(firm.specialty)) {
			return fail(Lang.t("Escolha uma sub-área diferente da área principal.", "Pick a sub-area different from the main one."));
		}
		if (categories[subIndex].name().equals(firm.subSpecialty)) {
			return fail(Lang.t("Essa já é a sub-área.", "That's already the sub-area."));
		}
		// Trocar custa (sai do caixa); a primeira escolha de empresa antiga, sem sub-área, é grátis.
		long price = firm.subSpecialty.isEmpty() ? 0 : EconomySettings.firms().subChangeCost();
		if (firm.cash < price) {
			return fail(Lang.t("Trocar a sub-área custa " + Economy.format(price) + " do caixa.",
					"Changing the sub-area costs " + Economy.format(price) + " from the cash."));
		}
		firm.cash -= price;
		com.cmsj.tax.TaxEngine.flow(server, "empresas", -price);
		firm.subSpecialty = categories[subIndex].name();
		data(server).markDirty();
		return ok(Lang.t("Sub-área agora é " + categories[subIndex].label()
						+ (price > 0 ? " (" + Economy.format(price) + " do caixa)." : "."),
				"Sub-area is now " + categories[subIndex].label()
						+ (price > 0 ? " (" + Economy.format(price) + " from the cash)." : ".")));
	}

	public static Result close(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		FirmData data = data(server);
		FirmData.Firm firm = data.of(player.getUUID());
		if (firm == null || firm.roleOf(player.getUUID()) != FirmData.OWNER) {
			return fail(Lang.t("Só o CEO pode fechar a empresa.", "Only the CEO can close the company."));
		}
		// Quita o empréstimo e recompra as ações do público antes de devolver o caixa.
		if (!FirmFinanceEngine.settleOnClose(server, firm)) {
			return fail(Lang.t("Quite o empréstimo antes de fechar (o caixa não cobre a dívida).",
					"Pay off the loan before closing (the cash doesn't cover the debt)."));
		}
		// Antes do dono: salários atrasados e multas dos contratos em vigor.
		firm.members.forEach((uuid, m) -> {
			if (!uuid.equals(player.getUUID())) {
				exitMessage(server, uuid, FirmFinanceEngine.settleExit(server, firm, uuid, m, true), true);
			}
		});
		long cash = firm.cash;
		BankEngine.credit(server, player.getUUID(), cash);
		for (UUID member : new ArrayList<>(firm.members.keySet())) {
			unlinkAssets(server, member, firm.id);
			if (!member.equals(player.getUUID())) {
				notify(server, member, () -> Lang.t("[Empresa] " + firm.name + " foi fechada pelo dono.",
						"[Company] " + firm.name + " was closed by its owner."), ChatFormatting.GOLD);
			}
		}
		data.remove(firm.id);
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
		if (firm == null || !FirmData.isOwner(firm.roleOf(player.getUUID()))) {
			return fail(Lang.t("Só CEO e COO podem sacar do caixa.", "Only the CEO and COO can withdraw cash."));
		}
		if (cents <= 0) {
			return fail(Lang.t("Digite um valor.", "Type an amount."));
		}
		if (firm.landOwed > 0) {
			return fail(Lang.t("Pague o IPTU atrasado da empresa antes de sacar.", "Pay the company's overdue land tax first."));
		}
		if (firm.finance.loanDebt > 0) {
			return fail(Lang.t("A empresa deve ao banco: quite o empréstimo antes de sacar.",
					"The company owes the bank: pay off the loan before withdrawing."));
		}
		if (cents > firm.cash) {
			return fail(Lang.t("O caixa só tem " + Economy.format(firm.cash) + ".", "The cash only has " + Economy.format(firm.cash) + "."));
		}
		long fee = Math.round(cents * Math.max(0, EconomySettings.firms().withdrawFee() - FirmLevels.feeCut(firm)));
		firm.cash -= cents;
		BankEngine.credit(server, player.getUUID(), cents - fee);
		com.cmsj.tax.TaxEngine.flow(server, "empresas", -fee);
		data(server).markDirty();
		return ok(Lang.t("Sacou " + Economy.format(cents - fee) + " para a sua conta (taxa " + Economy.format(fee) + ").",
				"Withdrew " + Economy.format(cents - fee) + " to your account (fee " + Economy.format(fee) + ")."));
	}

	/** Paga o IPTU atrasado dos terrenos da empresa com o caixa. */
	public static Result payLandTax(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		FirmData.Firm firm = of(server, player.getUUID());
		if (firm == null || !FirmData.isBoss(firm.roleOf(player.getUUID()))) {
			return fail(Lang.t("Só CEO, COO ou gerente pagam contas da empresa.", "Only the CEO, COO or a manager pays company bills."));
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

	/** {atrasado, multa} do acerto, para quem saiu. */
	private static void exitMessage(MinecraftServer server, UUID uuid, long[] paid, boolean fired) {
		if (paid[0] > 0) {
			notify(server, uuid, () -> Lang.t("[Empresa] Salário atrasado pago: " + Economy.format(paid[0]) + ".",
					"[Company] Overdue salary paid: " + Economy.format(paid[0]) + "."), ChatFormatting.GREEN);
		}
		if (paid[1] > 0) {
			notify(server, uuid, () -> fired
					? Lang.t("[Empresa] Multa do contrato: você recebeu " + Economy.format(paid[1]) + ".",
							"[Company] Contract penalty: you received " + Economy.format(paid[1]) + ".")
					: Lang.t("[Empresa] Multa do contrato: você pagou " + Economy.format(paid[1]) + ".",
							"[Company] Contract penalty: you paid " + Economy.format(paid[1]) + "."),
					fired ? ChatFormatting.GREEN : ChatFormatting.RED);
		}
	}

	public static final int MAX_DAYS = 60;
	public static final int MAX_COMMISSION = 50;

	/** CEO ou COO propõe um contrato a um jogador de fora ou a um membro. {@code request}: nome|termos. */
	public static Result propose(ServerPlayer player, String request) {
		FirmData.Firm firm = of(player.level().getServer(), player.getUUID());
		if (firm == null || !FirmData.isOwner(firm.roleOf(player.getUUID()))) {
			return fail(Lang.t("Só CEO e COO propõem contratos.", "Only the CEO and COO offer contracts."));
		}
		int bar = request.indexOf('|');
		FirmData.Contract c = bar < 0 ? null : FirmData.Contract.parse(request.substring(bar + 1));
		if (c == null) {
			return fail(Lang.t("Proposta inválida.", "Invalid offer."));
		}
		long max = EconomySettings.firms().finance().maxSalary();
		int days = Math.clamp(c.daysLeft(), 0, MAX_DAYS);
		return invite(player, request.substring(0, bar), new FirmData.Contract(
				c.role() == FirmData.MANAGER ? FirmData.MANAGER : FirmData.EMPLOYEE, Math.clamp(c.salary(), -1, max), days,
				Math.clamp(c.commission(), 0, MAX_COMMISSION), days == 0 ? 0 : Math.clamp(c.penalty(), 0, max * 10)));
	}

	/** Convite simples: funcionário com o salário do cargo. */
	public static Result invite(ServerPlayer player, String name) {
		return invite(player, name, FirmData.Contract.STANDARD);
	}

	private static Result invite(ServerPlayer player, String name, FirmData.Contract contract) {
		MinecraftServer server = player.level().getServer();
		FirmData data = data(server);
		FirmData.Firm firm = data.of(player.getUUID());
		if (firm == null || !FirmData.isBoss(firm.roleOf(player.getUUID()))) {
			return fail(Lang.t("Só CEO, COO ou gerente convidam.", "Only the CEO, COO or a manager can invite."));
		}
		for (var e : firm.members.entrySet()) {
			if (!e.getValue().name.equalsIgnoreCase(name.trim())) {
				continue;
			}
			if (FirmData.isOwner(e.getValue().role) || !FirmData.isOwner(firm.roleOf(player.getUUID()))) {
				return fail(Lang.t(e.getValue().name + " já faz parte da empresa.", e.getValue().name + " is already in the company."));
			}
			firm.invites.put(e.getKey(), new FirmData.Offer(e.getValue().name, contract));
			data.markDirty();
			notify(server, e.getKey(), () -> Lang.t("[Empresa] " + firm.name + " propôs um contrato novo. Responda em Negócios › Empresa.",
					"[Company] " + firm.name + " offered you a new contract. Answer in Business › Company."), ChatFormatting.AQUA);
			return ok(Lang.t("Contrato proposto a " + e.getValue().name + ". Vale quando for aceito.",
					"Contract offered to " + e.getValue().name + ". It starts once accepted."));
		}
		ServerPlayer target = server.getPlayerList().getPlayerByName(name.trim());
		if (target == null) {
			return fail(Lang.t("Jogador \"" + name.trim() + "\" não está online.", "Player \"" + name.trim() + "\" isn't online."));
		}
		if (data.of(target.getUUID()) != null) {
			return fail(Lang.t(target.getName().getString() + " já faz parte de uma empresa.",
					target.getName().getString() + " is already part of a company."));
		}
		int maxMembers = EconomySettings.firms().maxMembers() + FirmLevels.extraSlots(firm);
		long waiting = firm.invites.keySet().stream().filter(u -> !firm.members.containsKey(u) && !u.equals(target.getUUID())).count();
		if (firm.members.size() + waiting >= maxMembers) {
			return fail(Lang.t("Limite de " + maxMembers + " membros (contando convites). Suba o nível da empresa para mais vagas.",
					"Limit of " + maxMembers + " members (invites included). Level up the company for more slots."));
		}
		firm.invites.put(target.getUUID(), new FirmData.Offer(target.getName().getString(), contract));
		data.markDirty();
		Lang.say(target, () -> Component.literal(Lang.t("[Empresa] " + player.getName().getString() + " convidou você para "
				+ firm.name + ". Veja a proposta em Negócios › Empresa.", "[Company] " + player.getName().getString() + " invited you to "
				+ firm.name + ". See the offer in Business › Company.")).withStyle(ChatFormatting.AQUA));
		return ok(Lang.t("Convite enviado para " + target.getName().getString() + ".",
				"Invite sent to " + target.getName().getString() + "."));
	}

	public static Result cancelInvite(ServerPlayer player, String uuid) {
		MinecraftServer server = player.level().getServer();
		FirmData.Firm firm = of(server, player.getUUID());
		UUID target = parse(uuid);
		if (firm == null || !FirmData.isBoss(firm.roleOf(player.getUUID())) || target == null
				|| firm.invites.remove(target) == null) {
			return fail(Lang.t("Convite não encontrado.", "Invite not found."));
		}
		data(server).markDirty();
		return ok(Lang.t("Convite cancelado.", "Invite cancelled."));
	}

	/** {@code terms}: os termos que o jogador viu; se mudaram, o aceite não vale. */
	public static Result answerInvite(ServerPlayer player, int firmId, boolean accept, String terms) {
		MinecraftServer server = player.level().getServer();
		FirmData data = data(server);
		FirmData.Firm firm = data.get(firmId);
		if (firm == null || !firm.invites.containsKey(player.getUUID())) {
			return fail(Lang.t("Esse convite não vale mais.", "That invite is no longer valid."));
		}
		FirmData.Contract contract = firm.invites.get(player.getUUID()).contract();
		if (accept && !contract.terms().equals(terms)) {
			return fail(Lang.t("A proposta mudou. Confira os termos e aceite de novo.", "The offer changed. Check the terms and accept again."));
		}
		firm.invites.remove(player.getUUID());
		FirmData.Member current = firm.members.get(player.getUUID());
		if (current != null) {
			data.markDirty();
			if (FirmData.isOwner(current.role)) {
				return fail(Lang.t("Esse convite não vale mais.", "That invite is no longer valid."));
			}
			if (accept) {
				current.role = contract.role();
				current.contract = contract;
			}
			notifyMembers(server, firm, player.getUUID(), () -> accept
					? Lang.t("[Empresa] " + current.name + " aceitou o contrato novo.", "[Company] " + current.name + " accepted the new contract.")
					: Lang.t("[Empresa] " + current.name + " recusou o contrato novo.", "[Company] " + current.name + " declined the new contract."),
					ChatFormatting.AQUA);
			return ok(accept ? Lang.t("Contrato novo em vigor.", "New contract in effect.")
					: Lang.t("Proposta recusada. Nada muda.", "Offer declined. Nothing changes."));
		}
		if (!accept) {
			data.markDirty();
			return ok(Lang.t("Convite recusado.", "Invite declined."));
		}
		if (data.of(player.getUUID()) != null) {
			data.markDirty();
			return fail(Lang.t("Saia da sua empresa antes de entrar em outra.", "Leave your company before joining another."));
		}
		FirmData.Member joined = new FirmData.Member(player.getName().getString(), contract.role());
		joined.contract = contract;
		firm.members.put(player.getUUID(), joined);
		// Um convite aceito apaga os outros.
		data.firms.values().forEach(f -> f.invites.remove(player.getUUID()));
		data.markDirty();
		notifyMembers(server, firm, player.getUUID(), () -> Lang.t("[Empresa] " + player.getName().getString() + " entrou na empresa.",
				"[Company] " + player.getName().getString() + " joined the company."), ChatFormatting.AQUA);
		return ok(Lang.t("Você entrou em " + firm.name + " como " + roleName(joined.role).toLowerCase() + "!",
				"You joined " + firm.name + " as " + roleName(joined.role).toLowerCase() + "!"));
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
		if (target.equals(player.getUUID()) || !FirmData.isBoss(myRole) || FirmData.rank(theirRole) <= FirmData.rank(myRole)) {
			return fail(Lang.t("Você não pode tirar esse membro.", "You can't remove that member."));
		}
		if (firm.members.get(target).contract.hasPenalty() && !FirmData.isOwner(myRole)) {
			return fail(Lang.t("Esse contrato tem multa: só CEO e COO demitem.", "That contract has a penalty: only the CEO and COO can fire."));
		}
		FirmData.Member removed = firm.members.remove(target);
		firm.invites.remove(target);
		long[] paid = FirmFinanceEngine.settleExit(server, firm, target, removed, true);
		exitMessage(server, target, paid, true);
		unlinkAssets(server, target, firm.id);
		data(server).markDirty();
		notify(server, target, () -> Lang.t("[Empresa] Você foi removido de " + firm.name + ".",
				"[Company] You were removed from " + firm.name + "."), ChatFormatting.GOLD);
		String cost = paid[0] + paid[1] <= 0 ? "" : Lang.t(" Acerto pago pelo caixa: ", " Settlement paid from the cash: ") + Economy.format(paid[0] + paid[1]) + ".";
		return ok(Lang.t(removed.name + " saiu da empresa.", removed.name + " left the company.") + cost);
	}

	/** O dono troca o cargo de um membro entre gerente e funcionário. */
	public static Result toggleRole(ServerPlayer player, String uuid) {
		MinecraftServer server = player.level().getServer();
		FirmData.Firm firm = of(server, player.getUUID());
		UUID target = parse(uuid);
		if (firm == null || !FirmData.isOwner(firm.roleOf(player.getUUID())) || target == null) {
			return fail(Lang.t("Só CEO e COO mudam cargos.", "Only the CEO and COO change roles."));
		}
		FirmData.Member member = firm.members.get(target);
		if (member == null || FirmData.isOwner(member.role)) {
			return fail(Lang.t("Membro não encontrado.", "Member not found."));
		}
		member.role = member.role == FirmData.MANAGER ? FirmData.EMPLOYEE : FirmData.MANAGER;
		data(server).markDirty();
		notify(server, target, () -> Lang.t("[Empresa] Seu cargo em " + firm.name + " agora é " + roleName(member.role) + ".",
				"[Company] Your role at " + firm.name + " is now " + roleName(member.role) + "."), ChatFormatting.AQUA);
		return ok(Lang.t(member.name + " agora é " + roleName(member.role) + ".", member.name + " is now " + roleName(member.role) + "."));
	}

	/**
	 * O CEO nomeia um membro como COO (segundo dono), ou tira o COO (volta a gerente). Só pode haver
	 * um COO: nomear outro rebaixa o atual a gerente.
	 */
	public static Result toggleCoo(ServerPlayer player, String uuid) {
		MinecraftServer server = player.level().getServer();
		FirmData.Firm firm = of(server, player.getUUID());
		UUID target = parse(uuid);
		if (firm == null || firm.roleOf(player.getUUID()) != FirmData.OWNER || target == null) {
			return fail(Lang.t("Só o CEO escolhe o COO.", "Only the CEO picks the COO."));
		}
		FirmData.Member member = firm.members.get(target);
		if (member == null || member.role == FirmData.OWNER) {
			return fail(Lang.t("Membro não encontrado.", "Member not found."));
		}
		if (member.role == FirmData.COO) {
			member.role = FirmData.MANAGER;
		} else {
			for (FirmData.Member other : firm.members.values()) {
				if (other.role == FirmData.COO) {
					other.role = FirmData.MANAGER;
				}
			}
			member.role = FirmData.COO;
		}
		member.contract = FirmData.Contract.STANDARD; // o COO é dono: não tem contrato
		firm.invites.remove(target);
		data(server).markDirty();
		boolean coo = member.role == FirmData.COO;
		notifyMembers(server, firm, null, () -> coo
				? Lang.t("[Empresa] " + member.name + " agora é COO de " + firm.name + " (segundo dono).",
						"[Company] " + member.name + " is now COO of " + firm.name + " (second owner).")
				: Lang.t("[Empresa] " + member.name + " deixou de ser COO.", "[Company] " + member.name + " is no longer COO."),
				ChatFormatting.AQUA);
		return ok(coo ? Lang.t(member.name + " agora é COO.", member.name + " is now COO.")
				: Lang.t(member.name + " voltou a ser gerente.", member.name + " is a manager again."));
	}

	public static Result leave(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		FirmData.Firm firm = of(server, player.getUUID());
		if (firm == null) {
			return fail(Lang.t("Você não está em nenhuma empresa.", "You're not in a company."));
		}
		if (firm.roleOf(player.getUUID()) == FirmData.OWNER) {
			return fail(Lang.t("O CEO não sai: feche a empresa.", "The CEO can't leave: close the company instead."));
		}
		FirmData.Member me = firm.members.remove(player.getUUID());
		firm.invites.remove(player.getUUID());
		exitMessage(server, player.getUUID(), FirmFinanceEngine.settleExit(server, firm, player.getUUID(), me, false), false);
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
				int limit = link ? FirmLevels.shopLimit(firm) : com.cmsj.career.ShopRules.personalLimit(server, player.getUUID());
				if (link && com.cmsj.career.ShopRules.linked(server, firm).size() >= limit) {
					return fail(Lang.t("A empresa já tem " + limit + " lojas, o limite do nível dela.",
							"The company already has " + limit + " shops, its level's limit."));
				}
				if (!link && com.cmsj.career.ShopRules.personal(server, player.getUUID()).size() >= limit) {
					return fail(Lang.t("Você já tem " + limit + " lojas próprias, o seu limite. Feche uma antes de desvincular.",
							"You already have " + limit + " shops of your own, your limit. Close one before unlinking."));
				}
				shop.company = link ? firm.id : -1;
				shop.credits.clear();
				CareerEngine.data(server).markDirty();
				refreshLabel(server, shop);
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
				shop.credits.clear();
				refreshLabel(server, shop);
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
			CareerEngine.data(server).markDirty();
			return null;
		}
		return firm;
	}

	/** Atualiza o letreiro em cima do baú (nome da empresa ou do dono) sem esperar a próxima hora. */
	private static void refreshLabel(MinecraftServer server, CareerData.Shop shop) {
		net.minecraft.resources.Identifier dimId = net.minecraft.resources.Identifier.tryParse(shop.dimension);
		net.minecraft.server.level.ServerLevel level = dimId == null ? null : server.getLevel(
				net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, dimId));
		if (level == null || !level.isLoaded(shop.pos)) {
			return;
		}
		net.minecraft.world.Container container = CareerEngine.containerAt(level, shop.pos);
		if (container != null) {
			com.cmsj.career.ShopGuard.updateLabel(level, shop, container);
		}
	}

	/** O item é da especialidade da empresa dona da loja? */
	public static boolean isSpecialty(FirmData.Firm firm, MarketCatalog.Entry entry) {
		return firm != null && entry != null && entry.category().name().equals(firm.specialty);
	}

	/** Clientes a mais por hora nas lojas de empresa. */
	public static int customerBonus(FirmData.Firm firm) {
		return firm == null ? 0 : EconomySettings.firms().customerBonus() + FirmLevels.extraCustomers(firm);
	}

	/** O item é da sub-área da empresa dona da loja? */
	public static boolean isSubSpecialty(FirmData.Firm firm, MarketCatalog.Entry entry) {
		return firm != null && entry != null && !firm.subSpecialty.isEmpty() && entry.category().name().equals(firm.subSpecialty);
	}

	/** Receita com o bônus da área principal ou da sub-área (clientes pagam mais pelo produto de especialista). */
	public static long withSpecialty(FirmData.Firm firm, MarketCatalog.Entry entry, long revenue) {
		var settings = EconomySettings.firms();
		if (isSpecialty(firm, entry)) {
			return Math.round(revenue * (1 + settings.specialtyBonus() + FirmLevels.specialtyBonus(firm)));
		}
		if (isSubSpecialty(firm, entry)) {
			return Math.round(revenue * (1 + settings.subSpecialtyBonus() + FirmLevels.subBonus(firm)));
		}
		return revenue;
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
		FirmFinanceEngine.hourly(server); // salários, empréstimo, dividendos e preço da ação
		for (FirmData.Firm firm : data.firms.values()) {
			FirmLevels.check(server, firm); // marcos: sobe de nível ao cumprir as metas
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
