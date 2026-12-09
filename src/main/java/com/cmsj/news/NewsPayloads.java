package com.cmsj.news;

import com.cmsj.CMSJ_economy;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** Pacotes da tela do jornal. */
public final class NewsPayloads {
	private NewsPayloads() {
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(View.TYPE, View.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Action.TYPE, Action.CODEC);
	}

	/** Um item à venda (vitrine, leilão ou oferta) com preço e horas restantes (-1 = sem prazo). */
	public record Listing(ItemStack stack, long price, int hoursLeft) {
		void write(RegistryFriendlyByteBuf buf) {
			ItemStack.STREAM_CODEC.encode(buf, stack);
			buf.writeVarLong(price);
			buf.writeVarInt(hoursLeft + 1);
		}

		static Listing read(RegistryFriendlyByteBuf buf) {
			return new Listing(ItemStack.STREAM_CODEC.decode(buf), buf.readVarLong(), buf.readVarInt() - 1);
		}
	}

	/** Um anúncio nos classificados: o item mais valioso de uma loja que vende a jogadores. */
	public record Ad(String owner, ItemStack stack, long price, BlockPos pos, boolean featured) {
		void write(RegistryFriendlyByteBuf buf) {
			buf.writeUtf(owner, 64);
			ItemStack.STREAM_CODEC.encode(buf, stack);
			buf.writeVarLong(price);
			buf.writeBlockPos(pos);
			buf.writeBoolean(featured);
		}

		static Ad read(RegistryFriendlyByteBuf buf) {
			return new Ad(buf.readUtf(64), ItemStack.STREAM_CODEC.decode(buf), buf.readVarLong(), buf.readBlockPos(),
					buf.readBoolean());
		}
	}

	/** Uma loja do leitor, para anunciar. {@code adHoursLeft}: 0 = sem anúncio. */
	public record MyShop(int id, int index, int adHoursLeft) {
		void write(RegistryFriendlyByteBuf buf) {
			buf.writeVarInt(id);
			buf.writeVarInt(index);
			buf.writeVarInt(adHoursLeft);
		}

		static MyShop read(RegistryFriendlyByteBuf buf) {
			return new MyShop(buf.readVarInt(), buf.readVarInt(), buf.readVarInt());
		}
	}

	/** Uma linha de nome + valor (ranking, campeões). */
	public record Named(String name, long value) {
		void write(RegistryFriendlyByteBuf buf) {
			buf.writeUtf(name, 64);
			buf.writeVarLong(value);
		}

		static Named read(RegistryFriendlyByteBuf buf) {
			return new Named(buf.readUtf(64), buf.readVarLong());
		}
	}

	/**
	 * Edição do jornal. Sem a edição completa ({@code paid} falso), as seções pagas vêm vazias.
	 * {@code rumorEvent}: nome do {@code MarketEvent} do boato, ou vazio. {@code kind}: 0 nada, 1 ok, 2 erro.
	 */
	public record View(boolean open, long day, boolean paid, long price, long wallet,
			String rumorEvent, int rumorSource,
			List<NewsData.Mover> gainers, List<NewsData.Mover> losers, String mostSold, int mostSoldAmount,
			String sector, double sectorChange, String stock, double stockChange, String dividend, double dividendYield,
			String watch, List<Listing> rare, List<Listing> auctions, List<Listing> offers,
			List<Ad> ads, List<MyShop> myShops, long adPrice,
			List<Named> ranking, Named lastWeek, Named auctionChamp,
			String message, int kind, Central central) implements CustomPacketPayload {
		public static final Type<View> TYPE = new Type<>(CMSJ_economy.id("news_view"));
		public static final StreamCodec<RegistryFriendlyByteBuf, View> CODEC =
				CustomPacketPayload.codec(View::write, View::read);

		private void write(RegistryFriendlyByteBuf buf) {
			buf.writeBoolean(open);
			buf.writeVarLong(day);
			buf.writeBoolean(paid);
			buf.writeVarLong(price);
			buf.writeVarLong(wallet);
			buf.writeUtf(rumorEvent, 64);
			buf.writeVarInt(rumorSource);
			writeMovers(buf, gainers);
			writeMovers(buf, losers);
			buf.writeUtf(mostSold, 256);
			buf.writeVarInt(mostSoldAmount);
			buf.writeUtf(sector, 64);
			buf.writeDouble(sectorChange);
			buf.writeUtf(stock, 64);
			buf.writeDouble(stockChange);
			buf.writeUtf(dividend, 64);
			buf.writeDouble(dividendYield);
			buf.writeUtf(watch, 64);
			writeList(buf, rare, Listing::write);
			writeList(buf, auctions, Listing::write);
			writeList(buf, offers, Listing::write);
			writeList(buf, ads, Ad::write);
			writeList(buf, myShops, MyShop::write);
			buf.writeVarLong(adPrice);
			writeList(buf, ranking, Named::write);
			lastWeek.write(buf);
			auctionChamp.write(buf);
			buf.writeUtf(message, 512);
			buf.writeVarInt(kind);
			central.write(buf);
		}

		private static View read(RegistryFriendlyByteBuf buf) {
			return new View(buf.readBoolean(), buf.readVarLong(), buf.readBoolean(), buf.readVarLong(), buf.readVarLong(),
					buf.readUtf(64), buf.readVarInt(),
					readMovers(buf), readMovers(buf), buf.readUtf(256), buf.readVarInt(),
					buf.readUtf(64), buf.readDouble(), buf.readUtf(64), buf.readDouble(), buf.readUtf(64), buf.readDouble(),
					buf.readUtf(64),
					readList(buf, Listing::read), readList(buf, Listing::read), readList(buf, Listing::read),
					readList(buf, Ad::read), readList(buf, MyShop::read), buf.readVarLong(),
					readList(buf, Named::read), Named.read(buf), Named.read(buf),
					buf.readUtf(512), buf.readVarInt(), Central.read(buf));
		}

		private static void writeMovers(RegistryFriendlyByteBuf buf, List<NewsData.Mover> movers) {
			buf.writeVarInt(movers.size());
			for (NewsData.Mover m : movers) {
				buf.writeUtf(m.id(), 256);
				buf.writeDouble(m.change());
			}
		}

		private static List<NewsData.Mover> readMovers(RegistryFriendlyByteBuf buf) {
			int n = buf.readVarInt();
			List<NewsData.Mover> list = new ArrayList<>(n);
			for (int i = 0; i < n; i++) {
				list.add(new NewsData.Mover(buf.readUtf(256), buf.readDouble()));
			}
			return list;
		}

		private interface Writer<T> {
			void write(T value, RegistryFriendlyByteBuf buf);
		}

		private static <T> void writeList(RegistryFriendlyByteBuf buf, List<T> list, Writer<T> writer) {
			buf.writeVarInt(list.size());
			for (T value : list) {
				writer.write(value, buf);
			}
		}

		private static <T> List<T> readList(RegistryFriendlyByteBuf buf, Function<RegistryFriendlyByteBuf, T> reader) {
			int n = buf.readVarInt();
			List<T> list = new ArrayList<>(n);
			for (int i = 0; i < n; i++) {
				list.add(reader.apply(buf));
			}
			return list;
		}

		@Override
		public Type<View> type() {
			return TYPE;
		}
	}

	/**
	 * Coluna do Banco Central: inflação de ontem ({@code measured} falso antes da 1ª medição), decisão
	 * (-1 baixou, 0 manteve, 1 subiu) e as principais alíquotas.
	 */
	public record Central(boolean enabled, boolean measured, double inflation, double target, int move, double salesTax,
			double incomeRate) {
		void write(RegistryFriendlyByteBuf buf) {
			buf.writeBoolean(enabled);
			buf.writeBoolean(measured);
			buf.writeDouble(inflation);
			buf.writeDouble(target);
			buf.writeVarInt(move + 1);
			buf.writeDouble(salesTax);
			buf.writeDouble(incomeRate);
		}

		static Central read(RegistryFriendlyByteBuf buf) {
			return new Central(buf.readBoolean(), buf.readBoolean(), buf.readDouble(), buf.readDouble(), buf.readVarInt() - 1,
					buf.readDouble(), buf.readDouble());
		}
	}

	public static final int OP_REFRESH = 0;
	public static final int OP_BUY_EDITION = 1;
	public static final int OP_BUY_AD = 2;
	/** Abrir a tela (botão do mercado). */
	public static final int OP_OPEN = 3;

	/** Pedido da tela: atualizar, comprar a edição completa ou anunciar a loja {@code value}. */
	public record Action(int op, int value) implements CustomPacketPayload {
		public static final Type<Action> TYPE = new Type<>(CMSJ_economy.id("news_action"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Action> CODEC =
				CustomPacketPayload.codec(Action::write, Action::read);

		private void write(RegistryFriendlyByteBuf buf) {
			buf.writeVarInt(op);
			buf.writeVarInt(value);
		}

		private static Action read(RegistryFriendlyByteBuf buf) {
			return new Action(buf.readVarInt(), buf.readVarInt());
		}

		@Override
		public Type<Action> type() {
			return TYPE;
		}
	}
}
