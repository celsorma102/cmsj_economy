package com.cmsj.command;

import com.cmsj.Lang;
import com.cmsj.bank.BankEngine;
import com.cmsj.market.AuctionEngine;
import com.cmsj.market.MarketCatalog;
import com.cmsj.economy.Economy;
import com.cmsj.network.MarketNetworking;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.arguments.LongArgument;
import net.minecraft.commands.arguments.StringArgument;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.GameProfileArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.NameAndId;

import java.util.Collection;

public final class EconomyCommands {
	private static final SimpleCommandExceptionType ERROR_SINGLE_PLAYER =
			new SimpleCommandExceptionType(Component.literal("Escolha apenas um jogador."));

	private EconomyCommands() {
	}

	/** Roda o comando no idioma de quem digitou (console: português). */
	private static com.mojang.brigadier.Command<CommandSourceStack> localized(
			com.mojang.brigadier.Command<CommandSourceStack> command) {
		return ctx -> Lang.asChecked(ctx.getSource().getPlayer(), () -> command.run(ctx));
	}

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("balance")
				.executes(localized(EconomyCommands::balanceSelf))
				.then(Commands.argument("player", GameProfileArgument.gameProfile())
						.executes(localized(EconomyCommands::balanceOther))));

		dispatcher.register(Commands.literal("pay")
				.then(Commands.argument("player", GameProfileArgument.gameProfile())
						.then(Commands.argument("amount", LongArgument.longArg(1, Long.MAX_VALUE / 100))
								.executes(localized(EconomyCommands::pay)))));

		for (String name : new String[]{"mercado", "market"}) {
			dispatcher.register(Commands.literal(name)
					.executes(localized(ctx -> {
						ServerPlayer player = ctx.getSource().getPlayerOrException();
						Lang.run(player, () -> MarketNetworking.sendSnapshot(player, true));
						return 1;
					})));
		}

		// Jornal do dia.
		for (String name : new String[] {"jornal", "news"}) {
			dispatcher.register(Commands.literal(name)
					.executes(localized(ctx -> {
						com.cmsj.news.NewsEngine.open(ctx.getSource().getPlayerOrException());
						return 1;
					}))
					// Admin: fecha a edição agora (começa o evento do boato, se for verdadeiro, e sorteia outro).
					.then(Commands.literal("novaedicao")
							.requires(Commands.hasPermission(new net.minecraft.server.permissions.PermissionCheck.Require(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER)))
							.executes(localized(ctx -> {
								var server = ctx.getSource().getServer();
								com.cmsj.news.NewsEngine.newDay(server, com.cmsj.market.MarketEngine.data(server), true);
								var news = com.cmsj.news.NewsEngine.data(server);
								ctx.getSource().sendSuccess(() -> Component.literal(Lang.t("Nova edição: dia ", "New edition: day ") + news.edition.day()
										+ Lang.t(" • boato: ", " • rumor: ") + (news.rumorEvent.isEmpty() ? Lang.t("nenhum", "none") : news.rumorEvent
										+ (news.rumorTrue ? Lang.t(" (verdadeiro)", " (true)") : Lang.t(" (falso)", " (false)")))), true);
								return 1;
							}))));
		}

		// Ranking semanal de lojistas.
		for (String name : new String[] {"lojas", "shops"}) {
			dispatcher.register(Commands.literal(name).executes(localized(ctx -> {
				ServerPlayer player = ctx.getSource().getPlayer();
				java.util.UUID viewer = player == null ? new java.util.UUID(0, 0) : player.getUUID();
				var lines = com.cmsj.Lang.as(player, () ->
						com.cmsj.career.ShopRanking.describe(ctx.getSource().getServer(), viewer));
				for (Component line : lines) {
					ctx.getSource().sendSuccess(() -> line, false);
				}
				return 1;
			})));
		}

		// Admin: abre um leilão agora (para testar).
		dispatcher.register(Commands.literal("leilao")
				.requires(Commands.hasPermission(new net.minecraft.server.permissions.PermissionCheck.Require(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER)))
				.executes(localized(ctx -> {
					var data = AuctionEngine.data(ctx.getSource().getServer());
					if (data.auctions.size() >= com.cmsj.data.EconomySettings.market().maxAuctions()) {
						ctx.getSource().sendFailure(Component.literal(Lang.t("Já há " + com.cmsj.data.EconomySettings.market().maxAuctions() + " leilões abertos.",
								"There are already " + com.cmsj.data.EconomySettings.market().maxAuctions() + " open auctions.")));
						return 0;
					}
					AuctionEngine.start(ctx.getSource().getServer(), data);
					return 1;
				})));

		// Admin: confere o que os datapacks montaram (catálogo e settings.json).
		dispatcher.register(Commands.literal("economia")
				.requires(Commands.hasPermission(new net.minecraft.server.permissions.PermissionCheck.Require(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER)))
				.then(Commands.literal("item")
						.then(Commands.argument("id", StringArgument.greedyString())
								.executes(localized(ctx -> catalogItem(ctx, StringArgument.getString(ctx, "id"))))))
				.then(Commands.literal("config").executes(localized(ctx -> {
					String json = com.cmsj.data.EconomySettings.Values.CODEC
							.encodeStart(com.mojang.serialization.JsonOps.INSTANCE, com.cmsj.data.EconomySettings.get())
							.result().map(Object::toString).orElse("?");
					ctx.getSource().sendSuccess(() -> Component.literal(Lang.t("settings.json (só o que difere do padrão): ",
							"settings.json (only what differs from default): ")).append(Component.literal(json).withStyle(ChatFormatting.GRAY)), false);
					return 1;
				})))
				.then(Commands.literal("catalogo").executes(localized(ctx -> {
					int total = MarketCatalog.all().size();
					ctx.getSource().sendSuccess(() -> Component.literal(Lang.t("Catálogo: " + total + " itens negociáveis.",
							"Catalog: " + total + " tradeable items.")), false);
					return total;
				})))
				.then(Commands.literal("eventos").executes(localized(EconomyCommands::seasonal))));
	}

	/** Lista os eventos sazonais dos datapacks e quando cada um acontece. */
	private static int seasonal(CommandContext<CommandSourceStack> ctx) {
		var defs = com.cmsj.data.SeasonalEvents.all();
		long hours = com.cmsj.market.MarketEngine.data(ctx.getSource().getServer()).totalHours;
		long day = hours / com.cmsj.market.MarketEngine.HOURS_PER_DAY + 1;
		ctx.getSource().sendSuccess(() -> Component.literal(Lang.t(defs.size() + " evento(s) sazonal(is) • hoje é o dia " + day,
				defs.size() + " seasonal event(s) • today is day " + day)), false);
		for (var def : defs) {
			boolean active = def.active(hours);
			int left = def.hoursLeft(hours);
			String when = active ? Lang.t("ATIVO, acaba em " + left + "h", "ACTIVE, ends in " + left + "h")
					: Lang.t("começa em " + left + "h", "starts in " + left + "h");
			ctx.getSource().sendSuccess(() -> Component.literal(" • " + def.title() + " (" + def.id() + "): " + when
					+ Lang.t(" • a cada ", " • every ") + def.periodDays() + Lang.t(" dias", " days")), false);
		}
		return defs.size();
	}

	private static int catalogItem(CommandContext<CommandSourceStack> ctx, String raw) {
		String id = raw.contains(":") ? raw.trim() : "minecraft:" + raw.trim();
		MarketCatalog.Entry entry = MarketCatalog.get(id);
		if (entry == null) {
			ctx.getSource().sendFailure(Component.literal(Lang.t(id + " não está no catálogo.", id + " is not in the catalog.")));
			return 0;
		}
		ctx.getSource().sendSuccess(() -> Component.literal(id + ": " + entry.category().name().toLowerCase(java.util.Locale.ROOT)
				+ Lang.t(" • base ", " • base ") + Economy.format(entry.basePrice())
				+ (entry.buyPremium() != 1.0 ? " • buy_premium " + entry.buyPremium() : "")
				+ (entry.sellOnly() ? " • sell_only" : "")), false);
		return 1;
	}

	private static int balanceSelf(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
		ServerPlayer player = ctx.getSource().getPlayerOrException();
		long balance = Economy.getBalance(ctx.getSource().getServer(), player.getUUID());
		long account = BankEngine.account(ctx.getSource().getServer(), player.getUUID());
		ctx.getSource().sendSuccess(() -> Component.literal(Lang.tr("No bolso: "))
				.append(money(balance))
				.append(Component.literal(Lang.tr(" • Conta corrente: ")))
				.append(money(account)), false);
		return (int) Math.min(balance / 100, Integer.MAX_VALUE);
	}

	private static int balanceOther(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
		NameAndId target = singleProfile(ctx);
		long balance = Economy.getBalance(ctx.getSource().getServer(), target.id());
		ctx.getSource().sendSuccess(() -> Component.literal(Lang.tr("Saldo de ") + target.name() + ": ")
				.append(money(balance)), false);
		return (int) Math.min(balance / 100, Integer.MAX_VALUE);
	}

	private static int pay(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
		CommandSourceStack source = ctx.getSource();
		ServerPlayer sender = source.getPlayerOrException();
		NameAndId target = singleProfile(ctx);
		// O comando recebe dólares inteiros; a economia guarda centavos.
		long amount = LongArgument.getLong(ctx, "amount") * 100;
		MinecraftServer server = source.getServer();

		Economy.TransferResult result = Economy.transfer(server, sender.getUUID(), target.id(), amount);
		switch (result) {
			case SUCCESS -> {
				source.sendSuccess(() -> Component.literal(Lang.tr("Você enviou "))
						.append(money(amount))
						.append(Lang.tr(" para ") + target.name() + Lang.tr(". Saldo atual: "))
						.append(money(Economy.getBalance(server, sender.getUUID()))), false);

				ServerPlayer receiver = server.getPlayerList().getPlayer(target.id());
				if (receiver != null) {
					receiver.sendSystemMessage(Component.literal(Lang.tr("Você recebeu "))
							.append(money(amount))
							.append(Lang.tr(" de ") + sender.getGameProfile().name() + "."));
				}
				return 1;
			}
			case SAME_ACCOUNT -> source.sendFailure(Component.literal(Lang.tr("Você não pode pagar a si mesmo.")));
			case INSUFFICIENT_FUNDS -> source.sendFailure(Component.literal(Lang.tr("Saldo insuficiente. Você tem "))
					.append(Economy.format(Economy.getBalance(server, sender.getUUID())))
					.append("."));
			case OVERFLOW -> source.sendFailure(Component.literal(target.name() + Lang.tr(" não pode receber esse valor.")));
			case INVALID_AMOUNT -> source.sendFailure(Component.literal(Lang.tr("Valor inválido.")));
		}
		return 0;
	}

	private static NameAndId singleProfile(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
		Collection<NameAndId> profiles = GameProfileArgument.getGameProfiles(ctx, "player");
		if (profiles.size() != 1) {
			throw ERROR_SINGLE_PLAYER.create();
		}
		return profiles.iterator().next();
	}

	private static Component money(long amount) {
		return Component.literal(Economy.format(amount)).withStyle(ChatFormatting.GOLD);
	}
}
