package com.cmsj.market;

import com.cmsj.Advancements;
import com.cmsj.Lang;
import com.cmsj.bank.BankEngine;
import com.cmsj.economy.Economy;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;

import java.util.List;
import java.util.UUID;
import java.util.function.Function;

/**
 * Leilões: de vez em quando um item raro vai a leilão por algumas horas. Um rival da IA disputa,
 * com um teto secreto. O lance sai do bolso e fica retido; quem é coberto recebe o dinheiro de volta
 * na conta corrente. Lance na última hora estende o leilão em uma hora.
 */
public final class AuctionEngine {
	/** Leilões abertos ao mesmo tempo, no máximo. */
	/** Chance por hora de abrir um leilão (quando há vaga e já passou o intervalo). */
	/** Horas mínimas entre o início de um leilão e o do seguinte. */
	private static final int COOLDOWN_HOURS = 12;
	private static final RandomSource RANDOM = RandomSource.create();

	private record Lot(Function<MinecraftServer, ItemStack> stack, long value, int weight) {
	}

	private static Lot item(net.minecraft.world.item.Item item, long value, int weight) {
		return new Lot(server -> new ItemStack(item), value, weight);
	}

	private static Lot book(ResourceKey<Enchantment> key, int level, long value, int weight) {
		return new Lot(server -> {
			ItemStack book = new ItemStack(Items.ENCHANTED_BOOK);
			var holder = server.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(key);
			EnchantmentHelper.updateEnchantments(book, m -> m.set(holder, level));
			return book;
		}, value, weight);
	}

	/** Itens que vão a leilão, com o valor de referência (centavos) e o peso no sorteio. */
	private static final List<Lot> LOTS = List.of(
			book(Enchantments.MENDING, 1, 40_000, 10),
			item(Items.TOTEM_OF_UNDYING, 60_000, 8),
			item(Items.ENCHANTED_GOLDEN_APPLE, 80_000, 6),
			item(Items.NETHER_STAR, 150_000, 4),
			item(Items.HEART_OF_THE_SEA, 40_000, 6),
			item(Items.TRIDENT, 50_000, 6),
			item(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE, 120_000, 5),
			item(Items.DRAGON_HEAD, 50_000, 3),
			item(Items.SNIFFER_EGG, 30_000, 4),
			item(Items.MUSIC_DISC_PIGSTEP, 25_000, 4),
			book(Enchantments.FORTUNE, 3, 30_000, 6),
			book(Enchantments.SILK_TOUCH, 1, 20_000, 6),
			book(Enchantments.LOOTING, 3, 25_000, 5),
			book(Enchantments.UNBREAKING, 3, 15_000, 7)
	);

	private static final String[] RIVALS = {
			"Dona Esmeralda", "Barão Obsidiana", "Lorde Netherito", "Madame Ametista", "Velho Jorge",
			"Capitão Kelp", "Duquesa Quartzo", "Mestre Redstone"
	};

	private AuctionEngine() {
	}

	public static AuctionData data(MinecraftServer server) {
		return server.getDataStorage().computeIfAbsent(AuctionData.TYPE);
	}

	public record Result(boolean success, String message) {
	}

	/** Próximo lance válido. */
	public static long nextBid(AuctionData.Auction a) {
		if (!a.hasBid()) {
			return a.bid;
		}
		long step = Math.max(100, Math.round(a.bid * 0.05 / 100.0) * 100);
		return a.bid + step;
	}

	// ------------------------------------------------------------------ hora a hora

	public static void hourly(MinecraftServer server) {
		AuctionData data = data(server);
		long now = MarketEngine.data(server).totalHours;
		var it = data.auctions.iterator();
		while (it.hasNext()) {
			AuctionData.Auction a = it.next();
			rivalTurn(server, a);
			if (--a.hoursLeft <= 0) {
				it.remove();
				finish(server, data, a);
				data.lastEnd = now;
			} else if (a.hoursLeft == 2) {
				announce(server, a, null);
			}
		}
		if (data.auctions.size() < com.cmsj.data.EconomySettings.market().maxAuctions() && now - data.lastStart >= COOLDOWN_HOURS
				&& RANDOM.nextDouble() < com.cmsj.data.EconomySettings.market().auctionChance()) {
			start(server, data);
		}
		data.markDirty();
	}

	/** Abre um leilão (também usado pelo comando de admin). */
	public static AuctionData.Auction start(MinecraftServer server, AuctionData data) {
		// Sorteia o item; evita repetir um que já está em leilão.
		// Itens "só venda" também não vão a leilão.
		List<Lot> lots = LOTS.stream().filter(l -> !MarketCatalog.isSellOnly(l.stack().apply(server).getItem())).toList();
		int total = lots.stream().mapToInt(Lot::weight).sum();
		Lot lot = lots.getFirst();
		ItemStack stack = ItemStack.EMPTY;
		for (int attempt = 0; attempt < 10; attempt++) {
			int roll = RANDOM.nextInt(total);
			for (Lot l : lots) {
				roll -= l.weight();
				if (roll < 0) {
					lot = l;
					break;
				}
			}
			stack = lot.stack().apply(server);
			ItemStack candidate = stack;
			if (data.auctions.stream().noneMatch(a -> ItemStack.isSameItemSameComponents(a.stack, candidate))) {
				break;
			}
		}
		long value = Math.round(lot.value() * (0.85 + RANDOM.nextDouble() * 0.3));
		long startBid = Math.max(100, Math.round(value * 0.35 / 100.0) * 100);
		long rivalMax = Math.round(value * (0.8 + RANDOM.nextDouble() * 0.8));
		int hours = 6 + RANDOM.nextInt(5);
		data.lastStart = MarketEngine.data(server).totalHours;
		AuctionData.Auction a = new AuctionData.Auction(data.nextId++, stack, startBid, null, "",
				false, RIVALS[RANDOM.nextInt(RIVALS.length)], rivalMax, hours, 0);
		data.auctions.add(a);
		data.markDirty();
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			Lang.run(p, () -> p.sendSystemMessage(Component.literal(Lang.t("⚖ Leilão aberto: ", "⚖ Auction open: "))
					.withStyle(ChatFormatting.GOLD)
					.append(a.stack.getHoverName())
					.append(Component.literal(Lang.t(" — lance inicial ", " — starting bid ") + Economy.format(a.bid)
							+ Lang.t(", por " + a.hoursLeft + "h (aba Ofertas do mercado).",
							", for " + a.hoursLeft + "h (market Offers tab)."))
							.withStyle(ChatFormatting.GRAY))));
		}
		return a;
	}

	/** O rival decide se cobre o lance. */
	private static void rivalTurn(MinecraftServer server, AuctionData.Auction a) {
		if (a.rivalLeads) {
			return;
		}
		long next = nextBid(a);
		if (next > a.rivalMax) {
			return;
		}
		double chance = a.leader != null ? (a.hoursLeft <= 2 ? 0.9 : 0.65) : 0.3;
		if (RANDOM.nextDouble() >= chance) {
			return;
		}
		UUID outbid = a.leader;
		long refund = a.bid;
		a.bid = next;
		a.rivalLeads = true;
		a.leader = null;
		a.leaderName = "";
		a.bids++;
		if (outbid != null) {
			BankEngine.credit(server, outbid, refund);
			ServerPlayer p = server.getPlayerList().getPlayer(outbid);
			if (p != null) {
				Lang.run(p, () -> {
					p.sendSystemMessage(Component.literal(Lang.t("⚖ " + a.rival + " cobriu seu lance em ",
									"⚖ " + a.rival + " outbid you on "))
							.withStyle(ChatFormatting.RED)
							.append(a.stack.getHoverName())
							.append(Component.literal(Lang.t(": agora " + Economy.format(a.bid) + ". Seus "
											+ Economy.format(refund) + " voltaram para a conta corrente.",
									": now " + Economy.format(a.bid) + ". Your " + Economy.format(refund)
											+ " went back to your checking account."))
									.withStyle(ChatFormatting.GRAY)));
					p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.NOTE_BLOCK_BASS.value(),
							SoundSource.PLAYERS, 0.8f, 0.7f);
				});
			}
		}
	}

	private static void finish(MinecraftServer server, AuctionData data, AuctionData.Auction a) {
		if (a.leader != null) {
			UUID winner = a.leader;
			data.wins.merge(winner, 1, Integer::sum);
			ServerPlayer p = server.getPlayerList().getPlayer(winner);
			if (p != null) {
				deliver(p, a.stack.copy());
				Lang.run(p, () -> p.sendSystemMessage(Component.literal(Lang.t("⚖ Você venceu o leilão! ", "⚖ You won the auction! "))
						.withStyle(ChatFormatting.GREEN)
						.append(a.stack.getHoverName())
						.append(Component.literal(Lang.t(" por ", " for ") + Economy.format(a.bid)).withStyle(ChatFormatting.GOLD))));
				Advancements.grant(p, "auction_won");
			} else {
				data.pending.computeIfAbsent(winner, k -> new java.util.ArrayList<>()).add(a.stack.copy());
			}
			announce(server, a, () -> Lang.t(" vendido para " + a.leaderName + " por ", " sold to " + a.leaderName + " for ")
							+ Economy.format(a.bid));
		} else if (a.rivalLeads) {
			announce(server, a, () -> Lang.t(" arrematado por " + a.rival + " por ", " won by " + a.rival + " for ") + Economy.format(a.bid));
		} else {
			announce(server, a, null);
		}
	}

	private static void announce(MinecraftServer server, AuctionData.Auction a, java.util.function.Supplier<String> tail) {
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			Lang.run(p, () -> {
				String head = a.hoursLeft <= 0
						? (a.hasBid() ? Lang.t("Leilão encerrado: ", "Auction closed: ")
						: Lang.t("Leilão encerrado sem lances: ", "Auction closed with no bids: "))
						: Lang.t("Faltam 2h para o fim do leilão de ", "2h left in the auction for ");
				var msg = Component.literal("⚖ " + head).withStyle(ChatFormatting.GOLD).append(a.stack.getHoverName());
				if (tail != null) {
					msg = msg.append(Component.literal(tail.get()).withStyle(ChatFormatting.GRAY));
				} else if (a.hoursLeft > 0) {
					msg = msg.append(Component.literal(Lang.t(" (lance atual " + Economy.format(a.bid) + ")",
							" (current bid " + Economy.format(a.bid) + ")")).withStyle(ChatFormatting.GRAY));
				}
				p.sendSystemMessage(msg);
			});
		}
	}

	private static void deliver(ServerPlayer player, ItemStack stack) {
		if (!player.getInventory().add(stack) && !stack.isEmpty()) {
			player.spawnAtLocation(player.level(), stack);
		}
		player.getInventory().setChanged();
	}

	/** Entrega itens ganhos enquanto o jogador estava fora. */
	public static void onJoin(ServerPlayer player) {
		AuctionData data = data(player.level().getServer());
		List<ItemStack> items = data.pending.remove(player.getUUID());
		if (items == null || items.isEmpty()) {
			return;
		}
		for (ItemStack stack : items) {
			deliver(player, stack.copy());
		}
		data.markDirty();
		Lang.run(player, () -> player.sendSystemMessage(Component.literal(Lang.t(
				"⚖ Você venceu um leilão enquanto estava fora: o item foi entregue.",
				"⚖ You won an auction while you were away: the item was delivered.")).withStyle(ChatFormatting.GREEN)));
		Advancements.grant(player, "auction_won");
	}

	// ------------------------------------------------------------------ lances

	public static Result bid(ServerPlayer player, int id) {
		MinecraftServer server = player.level().getServer();
		AuctionData data = data(server);
		AuctionData.Auction a = data.auctions.stream().filter(x -> x.id == id).findFirst().orElse(null);
		if (a == null) {
			return new Result(false, Lang.t("Esse leilão já terminou.", "That auction has ended."));
		}
		if (player.getUUID().equals(a.leader)) {
			return new Result(false, Lang.t("Você já tem o maior lance.", "You already have the highest bid."));
		}
		long amount = nextBid(a);
		if (!Economy.add(server, player.getUUID(), -amount)) {
			return new Result(false, Lang.t("Dinheiro no bolso insuficiente: o lance é " + Economy.format(amount) + ".",
					"Not enough money in your pocket: the bid is " + Economy.format(amount) + "."));
		}
		UUID previous = a.leader;
		long refund = a.bid;
		a.bid = amount;
		a.leader = player.getUUID();
		a.leaderName = player.getName().getString();
		a.rivalLeads = false;
		a.bids++;
		boolean extended = false;
		if (a.hoursLeft <= 1) {
			a.hoursLeft = 2;
			extended = true;
		}
		if (previous != null) {
			BankEngine.credit(server, previous, refund);
			ServerPlayer p = server.getPlayerList().getPlayer(previous);
			if (p != null) {
				Lang.run(p, () -> p.sendSystemMessage(Component.literal(Lang.t(
								"⚖ " + a.leaderName + " cobriu seu lance em ", "⚖ " + a.leaderName + " outbid you on "))
						.withStyle(ChatFormatting.RED).append(a.stack.getHoverName())
						.append(Component.literal(Lang.t(". Seus " + Economy.format(refund) + " voltaram para a conta corrente.",
								". Your " + Economy.format(refund) + " went back to your checking account.")).withStyle(ChatFormatting.GRAY))));
			}
		}
		data.markDirty();
		String name = a.stack.getHoverName().getString();
		return new Result(true, Lang.t("Lance de " + Economy.format(amount) + " em " + name + ". O dinheiro fica retido até o fim."
						+ (extended ? " Leilão estendido em 1h." : ""),
				"Bid of " + Economy.format(amount) + " on " + name + ". The money is held until the end."
						+ (extended ? " Auction extended by 1h." : "")));
	}
}
