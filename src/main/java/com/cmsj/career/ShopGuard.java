package com.cmsj.career;

import com.cmsj.Lang;
import com.cmsj.block.ModBlocks;
import com.cmsj.market.MarketCatalog;
import com.cmsj.market.MarketEngine;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Regras do baú-loja no mundo: trancado para quem não é o dono, sem funil embaixo, letreiro
 * flutuante automático e bônus de clientes por localização e fidelidade.
 */
public final class ShopGuard {
	public static final String LABEL_TAG = "cmsj_shop_label";
	/** Sino de vila a até essa distância: +1 cliente por hora. */
	/** Bloco Caixa a até essa distância: +1 cliente por hora. */
	private static final double LABEL_HEIGHT = 1.3;

	private ShopGuard() {
	}

	/** Uma loja achada pela posição do baú. */
	public record Found(UUID owner, CareerData.Profile profile, CareerData.Shop shop) {
	}

	public static void register() {
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (!(level instanceof ServerLevel serverLevel) || !(player instanceof ServerPlayer serverPlayer)) {
				return InteractionResult.PASS;
			}
			ItemStack held = player.getItemInHand(hand);
			// Funil (ou qualquer coisa que puxe itens) logo abaixo de uma loja alheia.
			if (held.is(Items.HOPPER)) {
				BlockPos placeAt = level.getBlockState(hit.getBlockPos()).canBeReplaced()
						? hit.getBlockPos() : hit.getBlockPos().relative(hit.getDirection());
				Found above = find(serverLevel, placeAt.above());
				if (above == null) {
					above = findStorage(serverLevel, placeAt.above());
				}
				if (above != null && !canManage(serverPlayer, above)) {
					Lang.run(serverPlayer, () -> serverPlayer.sendOverlayMessage(Component.literal(
							Lang.t("Não dá para pôr funil embaixo da loja de outro jogador.",
									"You can't place a hopper under another player's shop.")).withStyle(ChatFormatting.RED)));
					return InteractionResult.FAIL;
				}
			}
			Found found = find(serverLevel, hit.getBlockPos());
			// Escolhendo o depósito de uma loja: esse clique aponta o baú.
			if (!(player.isSecondaryUseActive() && !held.isEmpty())) {
				boolean[] linked = {false};
				Lang.run(serverPlayer, () -> linked[0] = ShopUpgrades.tryLink(serverPlayer, serverLevel, hit.getBlockPos()));
				if (linked[0]) {
					return InteractionResult.SUCCESS;
				}
			}
			if (found == null) {
				Found storage = findStorage(serverLevel, hit.getBlockPos());
				if (storage != null) {
					if (canManage(serverPlayer, storage) || (player.isSecondaryUseActive() && !held.isEmpty())) {
						if (!(player.isSecondaryUseActive() && !held.isEmpty()) && storage.shop().company >= 0
								&& ShopService.openStorage(serverPlayer, serverLevel, storage)) {
							return InteractionResult.SUCCESS;
						}
						return InteractionResult.PASS; // abre como um baú comum
					}
					Lang.run(serverPlayer, () -> serverPlayer.sendOverlayMessage(Component.literal(
							Lang.t("Depósito da loja de " + storage.shop().ownerName + ": baú trancado.",
									storage.shop().ownerName + "'s shop storage: chest locked.")).withStyle(ChatFormatting.GOLD)));
					return InteractionResult.FAIL;
				}
				// Baú comum que pode virar loja: a tela dele ganha o botão "Transformar em loja".
				if (!(player.isSecondaryUseActive() && !held.isEmpty())
						&& level.getBlockState(hit.getBlockPos()).is(com.cmsj.data.ModTags.SHOP_CONTAINERS)
						&& CareerEngine.containerAt(level, hit.getBlockPos()) != null) {
					int[] slots = CareerEngine.shopSlots(serverLevel.getServer(), serverPlayer.getUUID());
					net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(serverPlayer,
							new com.cmsj.network.ShopPayloads.Candidate(hit.getBlockPos().immutable(), slots[0], slots[1], slots[2] == 1));
				}
				return InteractionResult.PASS;
			}
			// Agachado com item na mão = colocar bloco ao lado, não abrir.
			if (player.isSecondaryUseActive() && !held.isEmpty()) {
				return InteractionResult.PASS;
			}
			if (canManage(serverPlayer, found)) {
				Lang.run(serverPlayer, () -> ShopService.openOwner(serverPlayer, serverLevel, found));
				return InteractionResult.SUCCESS;
			}
			if (ShopRules.paused(serverLevel.getServer(), found.owner(), found.shop())) {
				Lang.run(serverPlayer, () -> serverPlayer.sendOverlayMessage(Component.literal(
						Lang.t("Loja de " + found.shop().ownerName + ": fechada no momento.",
								found.shop().ownerName + "'s shop: closed right now.")).withStyle(ChatFormatting.GOLD)));
				return InteractionResult.FAIL;
			}
			if (found.shop().sellToPlayers || ShopUpgrades.counterOpen(found.shop())) {
				Lang.run(serverPlayer, () -> ShopService.openBuyer(serverPlayer, serverLevel, found));
				return InteractionResult.SUCCESS;
			}
			Lang.run(serverPlayer, () -> serverPlayer.sendOverlayMessage(Component.literal(
					Lang.t("Loja de " + found.shop().ownerName + ": baú trancado.",
							found.shop().ownerName + "'s shop: chest locked.")).withStyle(ChatFormatting.GOLD)));
			return InteractionResult.FAIL;
		});

		PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) -> {
			if (!(level instanceof ServerLevel serverLevel) || !(player instanceof ServerPlayer serverPlayer)) {
				return true;
			}
			Found found = find(serverLevel, pos);
			if (found == null) {
				Found storage = findStorage(serverLevel, pos);
				if (storage == null) {
					return true;
				}
				if (!canBreak(serverPlayer, storage)) {
					Lang.run(serverPlayer, () -> serverPlayer.sendOverlayMessage(Component.literal(
							Lang.t("Esse baú é o depósito da loja de " + storage.shop().ownerName + ".",
									"This chest is the storage of " + storage.shop().ownerName + "'s shop.")).withStyle(ChatFormatting.RED)));
					return false;
				}
				storage.shop().perks.storage = null;
				CareerEngine.data(serverLevel.getServer()).markDirty();
				Lang.run(serverPlayer, () -> serverPlayer.sendOverlayMessage(Component.literal(
						Lang.t("Depósito desligado da loja. Escolha outro baú no painel dela.",
								"Storage unlinked from the shop. Pick another chest in its panel.")).withStyle(ChatFormatting.GOLD)));
				return true;
			}
			if (!canBreak(serverPlayer, found)) {
				Lang.run(serverPlayer, () -> serverPlayer.sendOverlayMessage(Component.literal(
						Lang.t("Esse baú é a loja de " + found.shop().ownerName + ".",
								"This chest is " + found.shop().ownerName + "'s shop.")).withStyle(ChatFormatting.RED)));
				return false;
			}
			// O dono (ou um operador) quebrou o baú: a loja fecha.
			found.profile().shops.remove(found.shop());
			removeLabel(serverLevel, found.shop());
			ShopUpgrades.onClosed(serverLevel.getServer(), found.owner(), found.shop());
			CareerEngine.data(serverLevel.getServer()).markDirty();
			ServerPlayer owner = serverLevel.getServer().getPlayerList().getPlayer(found.owner());
			if (owner != null) {
				Lang.say(owner, () -> Component.literal(Lang.t("[Loja] Baú quebrado: a loja foi fechada.",
						"[Shop] Chest broken: the shop was closed.")).withStyle(ChatFormatting.GOLD));
			}
			return true;
		});

		// Letreiro órfão (loja fechada com o chunk descarregado) ou repetido: some ao carregar.
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (!(entity instanceof Display.TextDisplay) || !entity.entityTags().contains(LABEL_TAG)) {
				return;
			}
			BlockPos below = BlockPos.containing(entity.getX(), entity.getY() - LABEL_HEIGHT, entity.getZ());
			Found found = find(level, below);
			if (found == null || !entity.getUUID().equals(found.shop().label)) {
				level.getServer().execute(entity::discard);
			}
		});
	}

	/**
	 * Pode abrir o painel, quebrar o baú ou pôr funil embaixo: o dono, ou um operador agachado. Sem o
	 * agachar, operadores são tratados como qualquer jogador (no singleplayer e no LAN com comandos
	 * todo mundo é operador, e as lojas dos outros virariam "suas").
	 */
	public static boolean canManage(ServerPlayer player, Found found) {
		return found.owner().equals(player.getUUID()) || firmRole(player, found) >= 0
				|| (isOperator(player) && player.isShiftKeyDown());
	}

	/** Quebrar a loja ou o depósito: só o dono (ou operador agachado), não os colegas de empresa. */
	private static boolean canBreak(ServerPlayer player, Found found) {
		return found.owner().equals(player.getUUID()) || (isOperator(player) && player.isShiftKeyDown());
	}

	/** Comandos vindos do painel já aberto: o dono, um gerente da empresa da loja ou um operador. */
	public static boolean canCommand(ServerPlayer player, Found found) {
		int role = firmRole(player, found);
		return found.owner().equals(player.getUUID()) || com.cmsj.firm.FirmData.isBoss(role)
				|| isOperator(player);
	}

	/** Cargo do jogador na empresa da loja (-1 se a loja não é de empresa ou ele não é membro). */
	private static int firmRole(ServerPlayer player, Found found) {
		var firm = com.cmsj.firm.FirmEngine.firmOfShop(player.level().getServer(), found.owner(), found.shop());
		return firm == null ? -1 : firm.roleOf(player.getUUID());
	}

	public static boolean isOperator(ServerPlayer player) {
		return Commands.hasPermission(new net.minecraft.server.permissions.PermissionCheck.Require(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER)).test(player.createCommandSourceStack());
	}

	/** Esse bloco é o baú (ou barril) de uma loja, ou o depósito de uma? */
	public static boolean isShopBlock(ServerLevel level, BlockPos pos) {
		return find(level, pos) != null || findStorage(level, pos) != null;
	}

	/** Loja cujo baú (qualquer metade, se duplo) está nessa posição. */
	public static Found find(ServerLevel level, BlockPos pos) {
		if (!(level.getBlockState(pos).getBlock() instanceof ChestBlock) && containerFree(level, pos)) {
			return null;
		}
		BlockPos canonical = CareerEngine.canonicalPos(level, pos);
		String dimension = level.dimension().identifier().toString();
		for (var entry : CareerEngine.data(level.getServer()).profiles.entrySet()) {
			for (CareerData.Shop shop : entry.getValue().shops) {
				if (shop.dimension.equals(dimension) && (shop.pos.equals(canonical)
						// Um baú posto ao lado pode virar a metade "principal": a loja continua sendo a mesma.
						|| (shop.pos.distManhattan(canonical) == 1 && CareerEngine.canonicalPos(level, shop.pos).equals(canonical)))) {
					return new Found(entry.getKey(), entry.getValue(), shop);
				}
			}
		}
		return null;
	}

	/** Loja cujo depósito (qualquer metade, se duplo) está nessa posição. Continua trancado com a melhoria desligada. */
	public static Found findStorage(ServerLevel level, BlockPos pos) {
		String dimension = null;
		for (var entry : CareerEngine.data(level.getServer()).profiles.entrySet()) {
			for (CareerData.Shop shop : entry.getValue().shops) {
				BlockPos storage = shop.perks.storage;
				if (storage == null || storage.distManhattan(pos) > 1) {
					continue;
				}
				if (dimension == null) {
					dimension = level.dimension().identifier().toString();
				}
				if (shop.dimension.equals(dimension) && !containerFree(level, pos)
						&& CareerEngine.canonicalPos(level, storage).equals(CareerEngine.canonicalPos(level, pos))) {
					return new Found(entry.getKey(), entry.getValue(), shop);
				}
			}
		}
		return null;
	}

	/** Só blocos que guardam itens podem ser lojas: o resto nem é procurado. */
	private static boolean containerFree(ServerLevel level, BlockPos pos) {
		return !(level.getBlockEntity(pos) instanceof net.minecraft.world.Container);
	}

	// ------------------------------------------------------------------ clientes

	/** Clientes extras pela localização: sino de vila perto e Caixa perto. */
	public static int villageBonus(ServerLevel level, BlockPos pos) {
		return level.getPoiManager().findClosest(type -> type.is(com.cmsj.data.ModTags.VILLAGE_POI), pos, com.cmsj.data.EconomySettings.shops().villageRadius(),
				PoiManager.Occupancy.ANY).isPresent() ? 1 : 0;
	}

	public static int caixaBonus(ServerLevel level, BlockPos pos) {
		int caixa = com.cmsj.data.EconomySettings.shops().caixaRadius();
		for (BlockPos p : BlockPos.betweenClosed(pos.offset(-caixa, -caixa, -caixa),
				pos.offset(caixa, caixa, caixa))) {
			if (level.getBlockState(p).is(ModBlocks.CAIXA)) {
				return 1;
			}
		}
		return 0;
	}

	/** Fregueses fiéis: +1 cliente com 35% de fidelidade, +2 com 75%. */
	public static int loyaltyBonus(CareerData.Shop shop) {
		return shop.loyalty >= 75 ? 2 : shop.loyalty >= 35 ? 1 : 0;
	}

	/** Atualiza a fidelidade e o histórico depois de uma hora de vendas. */
	public static void afterHour(CareerData.Shop shop) {
		if (shop.status == 1) {
			shop.loyalty -= 8;
		} else if (shop.lastSold > 0) {
			shop.loyalty += 3;
		}
		shop.loyalty = Math.clamp(shop.loyalty, 0, 100);
		shop.history.add(shop.lastRevenue);
		while (shop.history.size() > MarketEngine.HOURS_PER_DAY) {
			shop.history.removeFirst();
		}
	}

	/** Guarda o item mais valioso da loja (para os classificados do jornal). */
	public static void updateShowcase(CareerData.Shop shop, Container container, com.cmsj.market.MarketData market) {
		ItemStack best = ItemStack.EMPTY;
		double bestPrice = 0;
		for (int slot = 0; slot < container.getContainerSize(); slot++) {
			ItemStack stack = container.getItem(slot);
			if (!ShopService.sells(shop, stack)) {
				continue;
			}
			String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
			double unit = MarketEngine.midPrice(market, MarketCatalog.get(id)) * (1.0 + shop.marginFor(id));
			if (unit > bestPrice) {
				bestPrice = unit;
				best = new ItemStack(stack.getItem());
			}
		}
		shop.featured = best;
		shop.featuredPrice = (long) Math.ceil(bestPrice);
	}

	// ------------------------------------------------------------------ letreiro

	/** Cria ou atualiza o letreiro em cima do baú. Só mexe se as entidades do chunk estiverem carregadas. */
	public static void updateLabel(ServerLevel level, CareerData.Shop shop, Container container) {
		if (!level.areEntitiesLoaded(ChunkPos.pack(shop.pos))) {
			return;
		}
		Component text = labelText(level.getServer(), shop, container);
		Entity existing = shop.label == null ? null : level.getEntity(shop.label);
		if (existing instanceof Display.TextDisplay display && !existing.isRemoved()) {
			Vec3 at = labelPos(level, shop.pos);
			if (display.position().distanceToSqr(at) > 0.01) {
				display.setPos(at.x, at.y, at.z);
			}
			display.setText(text);
			display.setBackgroundColor(shop.perks.currentStyle().background());
			return;
		}
		Display.TextDisplay display = new Display.TextDisplay(net.minecraft.world.entity.EntityTypes.TEXT_DISPLAY, level);
		Vec3 at = labelPos(level, shop.pos);
		display.setPos(at.x, at.y, at.z);
		display.setText(text);
		display.setBillboardConstraints(Display.BillboardConstraints.CENTER);
		display.setViewRange(0.35f);
		display.setLineWidth(200);
		display.setBackgroundColor(shop.perks.currentStyle().background());
		display.addTag(LABEL_TAG);
		shop.label = display.getUUID(); // antes de entrar no mundo: o evento de carga confere o UUID
		level.addFreshEntity(display);
	}

	public static void removeLabel(ServerLevel level, CareerData.Shop shop) {
		if (shop.label != null) {
			Entity entity = level.getEntity(shop.label);
			if (entity != null) {
				entity.discard();
			}
			shop.label = null;
		}
	}

	/** Centro do baú (entre as duas metades, se duplo), um pouco acima. */
	private static Vec3 labelPos(Level level, BlockPos pos) {
		double x = pos.getX() + 0.5;
		double z = pos.getZ() + 0.5;
		BlockState state = level.getBlockState(pos);
		if (state.getBlock() instanceof ChestBlock && state.hasProperty(ChestBlock.TYPE)
				&& state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
			BlockPos other = pos.relative(ChestBlock.getConnectedDirection(state));
			x = (pos.getX() + other.getX()) / 2.0 + 0.5;
			z = (pos.getZ() + other.getZ()) / 2.0 + 0.5;
		}
		return new Vec3(x, pos.getY() + LABEL_HEIGHT, z);
	}

	private static Component labelText(net.minecraft.server.MinecraftServer server, CareerData.Shop shop, Container container) {
		var firm = com.cmsj.firm.FirmEngine.get(server, shop.company);
		String title = firm != null ? firm.name : Lang.t("Loja de " + shop.ownerName, shop.ownerName + "'s Shop");
		ShopUpgrades.Style style = shop.perks.currentStyle();
		boolean plain = style == ShopUpgrades.STYLES.getFirst();
		MutableComponent text = Component.empty()
				.append(Component.literal(style.ornament() + " ").withColor(plain ? 0x55FF55 : style.title()))
				.append(Component.literal(title).withStyle(ChatFormatting.BOLD).withColor(style.title()))
				.append(Component.literal(plain ? "" : " " + style.ornament()).withColor(style.title()))
				.append("\n");
		var category = ShopRules.category(shop);
		if (category != null) {
			text.append(Component.literal(category.label()).withStyle(ChatFormatting.YELLOW)).append("\n");
		}
		if (shop.status == ShopRules.PAUSED) {
			return text.append(Component.literal("● " + Lang.t("Fechada", "Closed")).withStyle(ChatFormatting.RED));
		}
		// Os três itens à venda com mais estoque.
		Map<Item, Integer> stock = new LinkedHashMap<>();
		for (int slot = 0; slot < container.getContainerSize(); slot++) {
			ItemStack stack = container.getItem(slot);
			if (ShopService.sells(shop, stack)) {
				stock.merge(stack.getItem(), stack.getCount(), Integer::sum);
			}
		}
		if (stock.isEmpty()) {
			return counterLine(text.append(Component.literal("● " + Lang.t("Sem estoque", "Out of stock")).withStyle(ChatFormatting.GOLD)), shop);
		}
		text.append(shop.sellToPlayers
				? Component.literal("● " + Lang.t("Aberta", "Open")).withStyle(ChatFormatting.GREEN)
				: Component.literal("● " + Lang.t("Só clientes NPC", "NPC customers only")).withStyle(ChatFormatting.GRAY));
		List<Map.Entry<Item, Integer>> top = new ArrayList<>(stock.entrySet());
		top.sort((a, b) -> b.getValue() - a.getValue());
		for (int i = 0; i < Math.min(3, top.size()); i++) {
			text.append(Component.literal(i == 0 ? " • " : ", ").withStyle(ChatFormatting.GRAY))
.append(new ItemStack(top.get(i).getKey()).getHoverName().copy().withStyle(ChatFormatting.WHITE));
		}
		if (top.size() > 3) {
			text.append(Component.literal(" +" + (top.size() - 3)).withStyle(ChatFormatting.GRAY));
		}
		return counterLine(text, shop);
	}

	/** "Compra: ..." com até três itens do balcão, se ele está ligado. */
	private static Component counterLine(MutableComponent text, CareerData.Shop shop) {
		if (!ShopUpgrades.counterOpen(shop)) {
			return text;
		}
		List<ShopUpgrades.Offer> offers = shop.perks.offers.stream()
				.filter(o -> o.left > 0 && MarketCatalog.get(o.itemId) != null).toList();
		text.append("\n").append(Component.literal(Lang.t("Compra: ", "Buying: ")).withStyle(ChatFormatting.AQUA));
		for (int i = 0; i < Math.min(3, offers.size()); i++) {
			text.append(Component.literal(i == 0 ? "" : ", ").withStyle(ChatFormatting.GRAY))
					.append(new ItemStack(MarketCatalog.get(offers.get(i).itemId).item()).getHoverName().copy().withStyle(ChatFormatting.WHITE));
		}
		return offers.size() <= 3 ? text : text.append(Component.literal(" +" + (offers.size() - 3)).withStyle(ChatFormatting.GRAY));
	}
}
