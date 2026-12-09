package com.cmsj.bank;

import com.cmsj.Lang;
import com.cmsj.career.CareerData;
import com.cmsj.career.CareerEngine;
import com.cmsj.economy.Economy;
import com.cmsj.network.MarketPayloads;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Transferência entre jogadores pela tela (Finanças › Transferir), sem taxa. Sai do bolso ou da conta
 * de quem envia e cai na conta corrente de quem recebe (online ou não).
 */
public final class TransferEngine {
	private TransferEngine() {
	}

	/** Teto por transferência, para um clique errado não levar tudo (centavos). */
	public static final long MAX_PER_TRANSFER = 100_000_000L;

	public static BankEngine.Result send(ServerPlayer player, String targetId, long cents, boolean fromAccount) {
		MinecraftServer server = player.level().getServer();
		UUID target;
		try {
			target = UUID.fromString(targetId);
		} catch (IllegalArgumentException e) {
			return BankEngine.Result.fail(Lang.t("Escolha um jogador na lista.", "Pick a player from the list."));
		}
		if (target.equals(player.getUUID())) {
			return BankEngine.Result.fail(Lang.t("Você não pode transferir para si mesmo.", "You can't transfer to yourself."));
		}
		String name = nameOf(server, target);
		if (name == null) {
			return BankEngine.Result.fail(Lang.t("Jogador não encontrado.", "Player not found."));
		}
		if (cents <= 0) {
			return BankEngine.Result.fail(Lang.t("Digite um valor.", "Type an amount."));
		}
		if (cents > MAX_PER_TRANSFER) {
			return BankEngine.Result.fail(Lang.t("Máximo de " + Economy.format(MAX_PER_TRANSFER) + " por transferência.",
					"Max " + Economy.format(MAX_PER_TRANSFER) + " per transfer."));
		}
		BankData bank = BankEngine.data(server);
		if (fromAccount) {
			long account = bank.account(player.getUUID());
			if (account < cents) {
				return BankEngine.Result.fail(Lang.t("Sua conta só tem " + Economy.format(account) + ".",
						"Your account only has " + Economy.format(account) + "."));
			}
			bank.accounts.put(player.getUUID(), account - cents);
			bank.markDirty();
		} else {
			long wallet = Economy.getBalance(server, player.getUUID());
			if (wallet < cents || !Economy.add(server, player.getUUID(), -cents)) {
				return BankEngine.Result.fail(Lang.t("Seu bolso só tem " + Economy.format(wallet) + ".",
						"Your wallet only has " + Economy.format(wallet) + "."));
			}
		}
		BankEngine.credit(server, target, cents);
		String from = player.getName().getString();
		ServerPlayer receiver = server.getPlayerList().getPlayer(target);
		if (receiver != null) {
			Lang.say(receiver, () -> Component.literal(Lang.t("[Banco] ", "[Bank] ")).withStyle(ChatFormatting.GOLD)
					.append(Component.literal(Lang.t(from + " te transferiu " + Economy.format(cents) + " (na conta corrente).",
							from + " sent you " + Economy.format(cents) + " (to your checking account).")).withStyle(ChatFormatting.GREEN)));
		}
		com.cmsj.CMSJ_economy.LOGGER.info("Transferência: {} -> {} {}", from, name, Economy.format(cents));
		return BankEngine.Result.ok(Lang.t("Enviou " + Economy.format(cents) + " para " + name + ".",
				"Sent " + Economy.format(cents) + " to " + name + "."));
	}

	/** Jogadores conhecidos (que já entraram no mundo), online primeiro, sem quem pede. */
	public static List<MarketPayloads.PlayerRow> players(MinecraftServer server, UUID me) {
		List<MarketPayloads.PlayerRow> rows = new ArrayList<>();
		for (Map.Entry<UUID, CareerData.Profile> e : CareerEngine.data(server).profiles.entrySet()) {
			String name = e.getValue().name;
			if (e.getKey().equals(me) || name == null || name.isEmpty()) {
				continue;
			}
			rows.add(new MarketPayloads.PlayerRow(e.getKey().toString(), name, server.getPlayerList().getPlayer(e.getKey()) != null));
		}
		rows.sort((a, b) -> a.online() != b.online() ? (a.online() ? -1 : 1) : a.name().compareToIgnoreCase(b.name()));
		return rows;
	}

	private static String nameOf(MinecraftServer server, UUID uuid) {
		ServerPlayer online = server.getPlayerList().getPlayer(uuid);
		if (online != null) {
			return online.getName().getString();
		}
		CareerData.Profile profile = CareerEngine.data(server).profiles.get(uuid);
		return profile == null || profile.name == null || profile.name.isEmpty() ? null : profile.name;
	}
}
