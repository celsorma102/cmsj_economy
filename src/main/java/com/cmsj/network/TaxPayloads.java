package com.cmsj.network;

import com.cmsj.tax.TaxData;
import com.cmsj.tax.TaxEngine;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** O que a aba Finanças › Impostos mostra (vai no snapshot do mercado). */
public final class TaxPayloads {
	private TaxPayloads() {
	}

	/**
	 * {@code pressure} e {@code priceIndex} bastam para o cliente recalcular as alíquotas
	 * ({@link com.cmsj.tax.TaxState#apply}); o resto é para a tela.
	 */
	public record TaxView(double pressure, double priceIndex, int lastMove, List<Float> history, long perCapita,
			int activePlayers, long collectedToday, long collectedYesterday, long collectedTotal, long myIncomeToday,
			long myTaxToday, long myTaxTotal) {

		public static final TaxView EMPTY = new TaxView(0, 1, 0, List.of(), 0, 1, 0, 0, 0, 0, 0, 0);

		void write(RegistryFriendlyByteBuf buf) {
			buf.writeDouble(pressure);
			buf.writeDouble(priceIndex);
			buf.writeVarInt(lastMove + 1);
			buf.writeVarInt(history.size());
			history.forEach(buf::writeFloat);
			buf.writeVarLong(perCapita);
			buf.writeVarInt(activePlayers);
			buf.writeVarLong(collectedToday);
			buf.writeVarLong(collectedYesterday);
			buf.writeVarLong(collectedTotal);
			buf.writeVarLong(myIncomeToday);
			buf.writeVarLong(myTaxToday);
			buf.writeVarLong(myTaxTotal);
		}

		static TaxView read(RegistryFriendlyByteBuf buf) {
			double pressure = buf.readDouble();
			double index = buf.readDouble();
			int move = buf.readVarInt() - 1;
			int n = Math.min(buf.readVarInt(), 64);
			List<Float> history = new ArrayList<>(n);
			for (int i = 0; i < n; i++) {
				history.add(buf.readFloat());
			}
			return new TaxView(pressure, index, move, history, buf.readVarLong(), buf.readVarInt(), buf.readVarLong(),
					buf.readVarLong(), buf.readVarLong(), buf.readVarLong(), buf.readVarLong(), buf.readVarLong());
		}

		/** Crescimento do último dia medido. */
		public double lastGrowth() {
			return history.isEmpty() ? 0 : history.getLast();
		}
	}

	static TaxView view(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		TaxData data = TaxEngine.data(server);
		UUID me = player.getUUID();
		return new TaxView(data.pressure, data.priceIndex, data.lastMove, List.copyOf(data.history), data.perCapita,
				TaxEngine.activePlayers(server), data.collectedToday, data.collectedYesterday, data.collectedTotal,
				data.incomeToday.getOrDefault(me, 0L), data.taxToday.getOrDefault(me, 0L), data.taxTotal.getOrDefault(me, 0L));
	}
}
