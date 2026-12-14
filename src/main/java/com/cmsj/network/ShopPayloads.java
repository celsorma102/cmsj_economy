package com.cmsj.network;

import com.cmsj.CMSJ_economy;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** Pacotes das telas do baú-loja: painel do dono e tela de compra de outros jogadores. */
public final class ShopPayloads {
	private ShopPayloads() {
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Panel.TYPE, Panel.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(BuyView.TYPE, BuyView.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Command.TYPE, Command.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Buy.TYPE, Buy.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Sell.TYPE, Sell.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Candidate.TYPE, Candidate.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Create.TYPE, Create.CODEC);
	}

	/**
	 * Avisa o cliente, antes de abrir um baú comum, que ele pode virar loja: a tela do baú mostra o botão
	 * "Transformar em loja". {@code used}/{@code max}: lojas que o jogador tem e o limite do nível.
	 */
	public record Candidate(BlockPos pos, int used, int max, boolean firm) implements CustomPacketPayload {
		public static final Type<Candidate> TYPE = new Type<>(CMSJ_economy.id("shop_candidate"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Candidate> CODEC =
				CustomPacketPayload.codec(Candidate::write, Candidate::read);

		private void write(RegistryFriendlyByteBuf buf) {
			buf.writeBlockPos(pos);
			buf.writeVarInt(used);
			buf.writeVarInt(max);
			buf.writeBoolean(firm);
		}

		private static Candidate read(RegistryFriendlyByteBuf buf) {
			return new Candidate(buf.readBlockPos(), buf.readVarInt(), buf.readVarInt(), buf.readBoolean());
		}

		@Override
		public Type<Candidate> type() {
			return TYPE;
		}
	}

	/** Transformar o baú em {@code pos} numa loja do tipo {@code category} (ordem de MarketCategory). */
	public record Create(BlockPos pos, int category) implements CustomPacketPayload {
		public static final Type<Create> TYPE = new Type<>(CMSJ_economy.id("shop_create"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Create> CODEC =
				CustomPacketPayload.codec(Create::write, Create::read);

		private void write(RegistryFriendlyByteBuf buf) {
			buf.writeBlockPos(pos);
			buf.writeVarInt(category);
		}

		private static Create read(RegistryFriendlyByteBuf buf) {
			return new Create(buf.readBlockPos(), buf.readVarInt());
		}

		@Override
		public Type<Create> type() {
			return TYPE;
		}
	}

	/** Preço que o cliente paga por um item do catálogo nessa loja, e os preços do mercado para comparar. */
	public record PriceRow(String itemId, double unit, int itemMargin, int cap, double marketBuy, double marketSell) {
		void write(RegistryFriendlyByteBuf buf) {
			buf.writeUtf(itemId, 256);
			buf.writeDouble(unit);
			buf.writeVarInt(itemMargin + 1);
			buf.writeVarInt(cap);
			buf.writeDouble(marketBuy);
			buf.writeDouble(marketSell);
		}

		static PriceRow read(RegistryFriendlyByteBuf buf) {
			return new PriceRow(buf.readUtf(256), buf.readDouble(), buf.readVarInt() - 1, buf.readVarInt(), buf.readDouble(), buf.readDouble());
		}
	}

	/** Oferta do balcão como o dono configurou. */
	public record OfferEdit(String itemId, long price, int left, boolean keep) {
	}

	/**
	 * Melhorias da loja, na ordem de {@link com.cmsj.career.ShopUpgrades.Type}: 0 não tem, 1 ligada, 2 desligada.
	 * {@code storageLink}: 0 nenhum baú escolhido, 1 ligado, 2 o baú sumiu. {@code category}: tipo da loja (-1 sem
	 * tipo), {@code categoryFree}: a troca é grátis. {@code used}/{@code limit}: lojas do grupo (empresa ou próprias).
	 */
	public record Upgrades(byte[] states, int storageLink, BlockPos storage, int style, List<OfferEdit> offers,
			int category, boolean categoryFree, int used, int limit) {
		void write(RegistryFriendlyByteBuf buf) {
			buf.writeByteArray(states);
			buf.writeVarInt(storageLink);
			buf.writeBlockPos(storage);
			buf.writeVarInt(style);
			buf.writeVarInt(offers.size());
			for (OfferEdit o : offers) {
				buf.writeUtf(o.itemId(), 256);
				buf.writeVarLong(o.price());
				buf.writeVarInt(o.left());
				buf.writeBoolean(o.keep());
			}
			buf.writeVarInt(category + 1);
			buf.writeBoolean(categoryFree);
			buf.writeVarInt(used);
			buf.writeVarInt(limit);
		}

		static Upgrades read(RegistryFriendlyByteBuf buf) {
			byte[] states = buf.readByteArray(16);
			int link = buf.readVarInt();
			BlockPos storage = buf.readBlockPos();
			int style = buf.readVarInt();
			int n = buf.readVarInt();
			List<OfferEdit> offers = new ArrayList<>();
			for (int i = 0; i < n; i++) {
				offers.add(new OfferEdit(buf.readUtf(256), buf.readVarLong(), buf.readVarInt(), buf.readBoolean()));
			}
			return new Upgrades(states, link, storage, style, offers, buf.readVarInt() - 1, buf.readBoolean(), buf.readVarInt(),
					buf.readVarInt());
		}
	}

	/**
	 * Painel do dono, enviado ao abrir o baú-loja e depois de cada mudança. {@code status}: 0 aberta,
	 * 1 sem estoque. Os bônus somados dão os clientes por hora (mais 0 ou 1 aleatório).
	 */
	public record Panel(int shopId, int index, int count, String dimension, BlockPos pos, int status,
			long lastRevenue, long today, long total, List<Long> history,
			int base, int levelBonus, int village, int caixa, int loyaltyBonus, int loyalty,
			int margin, boolean sellToPlayers, List<PriceRow> prices,
			int weekRank, int weekCount, long weekRevenue, int weekHoursLeft, List<String> topNames, List<Long> topValues,
			int adBonus, String firmName, String specialty, int firmBonus, String subSpecialty, Upgrades upgrades,
			com.cmsj.career.ShopLand.Bonus land) implements CustomPacketPayload {
		public static final Type<Panel> TYPE = new Type<>(CMSJ_economy.id("shop_panel"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Panel> CODEC =
				CustomPacketPayload.codec(Panel::write, Panel::read);

		public int customers() {
			return base + levelBonus + village + caixa + loyaltyBonus + adBonus + firmBonus + land.total();
		}

		private void write(RegistryFriendlyByteBuf buf) {
			buf.writeVarInt(shopId);
			buf.writeVarInt(index);
			buf.writeVarInt(count);
			buf.writeUtf(dimension, 256);
			buf.writeBlockPos(pos);
			buf.writeVarInt(status);
			buf.writeVarLong(lastRevenue);
			buf.writeVarLong(today);
			buf.writeVarLong(total);
			buf.writeVarInt(history.size());
			history.forEach(buf::writeVarLong);
			buf.writeVarInt(base);
			buf.writeVarInt(levelBonus);
			buf.writeVarInt(village);
			buf.writeVarInt(caixa);
			buf.writeVarInt(loyaltyBonus);
			buf.writeVarInt(loyalty);
			buf.writeVarInt(margin);
			buf.writeBoolean(sellToPlayers);
			buf.writeVarInt(prices.size());
			prices.forEach(p -> p.write(buf));
			buf.writeVarInt(weekRank);
			buf.writeVarInt(weekCount);
			buf.writeVarLong(weekRevenue);
			buf.writeVarInt(weekHoursLeft);
			buf.writeVarInt(topNames.size());
			for (int i = 0; i < topNames.size(); i++) {
				buf.writeUtf(topNames.get(i), 64);
				buf.writeVarLong(topValues.get(i));
			}
			buf.writeVarInt(adBonus);
			buf.writeUtf(firmName, 64);
			buf.writeUtf(specialty, 32);
			buf.writeVarInt(firmBonus);
			buf.writeUtf(subSpecialty, 32);
			upgrades.write(buf);
			buf.writeVarInt(land.state());
			buf.writeVarInt(land.land());
			buf.writeVarInt(land.mall());
			buf.writeVarInt(land.types());
		}

		private static Panel read(RegistryFriendlyByteBuf buf) {
			int shopId = buf.readVarInt();
			int index = buf.readVarInt();
			int count = buf.readVarInt();
			String dimension = buf.readUtf(256);
			BlockPos pos = buf.readBlockPos();
			int status = buf.readVarInt();
			long lastRevenue = buf.readVarLong();
			long today = buf.readVarLong();
			long total = buf.readVarLong();
			int n = buf.readVarInt();
			List<Long> history = new ArrayList<>(n);
			for (int i = 0; i < n; i++) {
				history.add(buf.readVarLong());
			}
			int base = buf.readVarInt();
			int levelBonus = buf.readVarInt();
			int village = buf.readVarInt();
			int caixa = buf.readVarInt();
			int loyaltyBonus = buf.readVarInt();
			int loyalty = buf.readVarInt();
			int margin = buf.readVarInt();
			boolean sellToPlayers = buf.readBoolean();
			int p = buf.readVarInt();
			List<PriceRow> prices = new ArrayList<>(p);
			for (int i = 0; i < p; i++) {
				prices.add(PriceRow.read(buf));
			}
			int weekRank = buf.readVarInt();
			int weekCount = buf.readVarInt();
			long weekRevenue = buf.readVarLong();
			int weekHoursLeft = buf.readVarInt();
			int t = buf.readVarInt();
			List<String> topNames = new ArrayList<>(t);
			List<Long> topValues = new ArrayList<>(t);
			for (int i = 0; i < t; i++) {
				topNames.add(buf.readUtf(64));
				topValues.add(buf.readVarLong());
			}
			return new Panel(shopId, index, count, dimension, pos, status, lastRevenue, today, total, history,
					base, levelBonus, village, caixa, loyaltyBonus, loyalty, margin, sellToPlayers, prices,
					weekRank, weekCount, weekRevenue, weekHoursLeft, topNames, topValues, buf.readVarInt(), buf.readUtf(64),
					buf.readUtf(32), buf.readVarInt(), buf.readUtf(32), Upgrades.read(buf),
					new com.cmsj.career.ShopLand.Bonus(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt()));
		}

		@Override
		public Type<Panel> type() {
			return TYPE;
		}
	}

	/** Um item à venda na loja de outro jogador (somando todos os slots), com o preço por unidade. */
	public record BuyRow(ItemStack stack, int available, double unit, double marketBuy) {
		void write(RegistryFriendlyByteBuf buf) {
			ItemStack.STREAM_CODEC.encode(buf, stack);
			buf.writeVarInt(available);
			buf.writeDouble(unit);
			buf.writeDouble(marketBuy);
		}

		static BuyRow read(RegistryFriendlyByteBuf buf) {
			return new BuyRow(ItemStack.STREAM_CODEC.decode(buf), buf.readVarInt(), buf.readDouble(), buf.readDouble());
		}
	}

	/**
	 * Um item que o balcão compra: {@code wanted} = quantos aceita agora (oferta, espaço e dinheiro da loja),
	 * {@code have} = quantos o jogador tem no inventário.
	 */
	public record OfferRow(ItemStack stack, int wanted, int have, long unit, double marketSell) {
		void write(RegistryFriendlyByteBuf buf) {
			ItemStack.STREAM_CODEC.encode(buf, stack);
			buf.writeVarInt(wanted);
			buf.writeVarInt(have);
			buf.writeVarLong(unit);
			buf.writeDouble(marketSell);
		}

		static OfferRow read(RegistryFriendlyByteBuf buf) {
			return new OfferRow(ItemStack.STREAM_CODEC.decode(buf), buf.readVarInt(), buf.readVarInt(), buf.readVarLong(), buf.readDouble());
		}
	}

	/** Tela de compra. {@code open}: abrir a tela (ou só atualizar a aberta). {@code kind}: 0 nada, 1 ok, 2 erro. */
	public record BuyView(boolean open, String ownerName, BlockPos pos, int marginPercent, long wallet,
			List<BuyRow> rows, String message, int kind, boolean selling, List<OfferRow> offers) implements CustomPacketPayload {
		public static final Type<BuyView> TYPE = new Type<>(CMSJ_economy.id("shop_buy_view"));
		public static final StreamCodec<RegistryFriendlyByteBuf, BuyView> CODEC =
				CustomPacketPayload.codec(BuyView::write, BuyView::read);

		private void write(RegistryFriendlyByteBuf buf) {
			buf.writeBoolean(open);
			buf.writeUtf(ownerName, 64);
			buf.writeBlockPos(pos);
			buf.writeVarInt(marginPercent);
			buf.writeVarLong(wallet);
			buf.writeVarInt(rows.size());
			rows.forEach(r -> r.write(buf));
			buf.writeUtf(message, 512);
			buf.writeVarInt(kind);
			buf.writeBoolean(selling);
			buf.writeVarInt(offers.size());
			offers.forEach(o -> o.write(buf));
		}

		private static BuyView read(RegistryFriendlyByteBuf buf) {
			boolean open = buf.readBoolean();
			String owner = buf.readUtf(64);
			BlockPos pos = buf.readBlockPos();
			int margin = buf.readVarInt();
			long wallet = buf.readVarLong();
			int n = buf.readVarInt();
			List<BuyRow> rows = new ArrayList<>(n);
			for (int i = 0; i < n; i++) {
				rows.add(BuyRow.read(buf));
			}
			String message = buf.readUtf(512);
			int kind = buf.readVarInt();
			boolean selling = buf.readBoolean();
			n = buf.readVarInt();
			List<OfferRow> offers = new ArrayList<>(n);
			for (int i = 0; i < n; i++) {
				offers.add(OfferRow.read(buf));
			}
			return new BuyView(open, owner, pos, margin, wallet, rows, message, kind, selling, offers);
		}

		@Override
		public Type<BuyView> type() {
			return TYPE;
		}
	}

	/** Comandos do painel do dono. */
	public static final int OP_MARGIN = 0;
	public static final int OP_TOGGLE_PLAYERS = 1;
	public static final int OP_CLOSE = 2;
	/** Margem própria de um item: {@code value} = índice da margem, ou -1 para voltar à da loja. */
	public static final int OP_ITEM_MARGIN = 3;
	/** Melhorias: {@code value} = índice em {@link com.cmsj.career.ShopUpgrades.Type}. */
	public static final int OP_UPGRADE_BUY = 4;
	public static final int OP_UPGRADE_TOGGLE = 5;
	/** O próximo baú em que o jogador clicar vira o depósito. */
	public static final int OP_STORAGE_PICK = 6;
	public static final int OP_STYLE = 7;
	/** {@code itemId} = "item|preço em centavos|quantidade|guardar (0 ou 1)". */
	public static final int OP_OFFER_SET = 8;
	public static final int OP_OFFER_REMOVE = 9;
	/** Trocar o tipo de mercadoria: {@code value} = ordem em MarketCategory. */
	public static final int OP_CATEGORY = 10;

	public record Command(int shopId, int op, int value, String itemId) implements CustomPacketPayload {
		public Command(int shopId, int op, int value) {
			this(shopId, op, value, "");
		}

		public static final Type<Command> TYPE = new Type<>(CMSJ_economy.id("shop_command"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Command> CODEC =
				CustomPacketPayload.codec(Command::write, Command::read);

		private void write(RegistryFriendlyByteBuf buf) {
			buf.writeVarInt(shopId);
			buf.writeVarInt(op);
			buf.writeVarInt(value + 1);
			buf.writeUtf(itemId, 256);
		}

		private static Command read(RegistryFriendlyByteBuf buf) {
			return new Command(buf.readVarInt(), buf.readVarInt(), buf.readVarInt() - 1, buf.readUtf(256));
		}

		@Override
		public Type<Command> type() {
			return TYPE;
		}
	}

	/** Vender {@code amount} de um item ao balcão da loja cujo baú está em {@code pos}. */
	public record Sell(BlockPos pos, String itemId, int amount) implements CustomPacketPayload {
		public static final Type<Sell> TYPE = new Type<>(CMSJ_economy.id("shop_sell"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Sell> CODEC =
				CustomPacketPayload.codec(Sell::write, Sell::read);

		private void write(RegistryFriendlyByteBuf buf) {
			buf.writeBlockPos(pos);
			buf.writeUtf(itemId, 256);
			buf.writeVarInt(amount);
		}

		private static Sell read(RegistryFriendlyByteBuf buf) {
			return new Sell(buf.readBlockPos(), buf.readUtf(256), buf.readVarInt());
		}

		@Override
		public Type<Sell> type() {
			return TYPE;
		}
	}

	/** Comprar {@code amount} de um item da loja cujo baú está em {@code pos}. */
	public record Buy(BlockPos pos, String itemId, int amount) implements CustomPacketPayload {
		public static final Type<Buy> TYPE = new Type<>(CMSJ_economy.id("shop_buy"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Buy> CODEC =
				CustomPacketPayload.codec(Buy::write, Buy::read);

		private void write(RegistryFriendlyByteBuf buf) {
			buf.writeBlockPos(pos);
			buf.writeUtf(itemId, 256);
			buf.writeVarInt(amount);
		}

		private static Buy read(RegistryFriendlyByteBuf buf) {
			return new Buy(buf.readBlockPos(), buf.readUtf(256), buf.readVarInt());
		}

		@Override
		public Type<Buy> type() {
			return TYPE;
		}
	}
}
