package com.cmsj.tax;

import com.cmsj.CMSJ_economy;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Banco Central: pressão dos impostos, inflação medida e o que cada jogador pagou ({@code taxes.dat}). */
public class TaxData extends SavedData {

	private static final Codec<TaxData> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.BOOL.optionalFieldOf("initialized", false).forGetter(d -> d.initialized),
			Codec.DOUBLE.optionalFieldOf("pressure", 0.0).forGetter(d -> d.pressure),
			Codec.DOUBLE.optionalFieldOf("price_index", 1.0).forGetter(d -> d.priceIndex),
			Codec.LONG.optionalFieldOf("per_capita", 0L).forGetter(d -> d.perCapita),
			Codec.FLOAT.listOf().optionalFieldOf("history", List.of()).forGetter(d -> d.history),
			Codec.INT.optionalFieldOf("last_move", 0).forGetter(d -> d.lastMove),
			Codec.LONG.optionalFieldOf("collected_total", 0L).forGetter(d -> d.collectedTotal),
			Codec.LONG.optionalFieldOf("collected_today", 0L).forGetter(d -> d.collectedToday),
			Codec.LONG.optionalFieldOf("collected_yesterday", 0L).forGetter(d -> d.collectedYesterday),
			Codec.unboundedMap(UUIDUtil.STRING_CODEC, Codec.LONG).optionalFieldOf("last_seen", Map.of()).forGetter(d -> d.lastSeen),
			Codec.unboundedMap(UUIDUtil.STRING_CODEC, Codec.LONG).optionalFieldOf("income_today", Map.of()).forGetter(d -> d.incomeToday),
			Codec.unboundedMap(UUIDUtil.STRING_CODEC, Codec.LONG).optionalFieldOf("tax_today", Map.of()).forGetter(d -> d.taxToday),
			Codec.unboundedMap(UUIDUtil.STRING_CODEC, Codec.LONG).optionalFieldOf("tax_total", Map.of()).forGetter(d -> d.taxTotal),
			Codec.unboundedMap(Codec.STRING, Codec.LONG).optionalFieldOf("flows_today", Map.of()).forGetter(d -> d.flowsToday)
	).apply(i, TaxData::new));

	public static final SavedDataType<TaxData> TYPE = new SavedDataType<>(CMSJ_economy.id("taxes"), TaxData::new, CODEC, null);

	/** Falso até a primeira medição (aí a pressão começa em {@code start_pressure}). */
	public boolean initialized;
	/** 0 a 1: quanto as alíquotas estão perto do máximo. */
	public double pressure;
	public double priceIndex;
	/** Dinheiro por jogador ativo na última medição, em centavos. */
	public long perCapita;
	/** Crescimento diário do dinheiro por jogador (mais antigo primeiro, até 14 dias). */
	public final List<Float> history;
	/** Última decisão: -1 baixou, 0 manteve, 1 subiu. */
	public int lastMove;
	public long collectedTotal;
	public long collectedToday;
	public long collectedYesterday;
	/** Último dia do jogo em que o jogador esteve online (para contar quem está ativo). */
	public final Map<UUID, Long> lastSeen;
	/** Renda tributável do dia e imposto pago hoje / no total, por jogador. */
	public final Map<UUID, Long> incomeToday;
	public final Map<UUID, Long> taxToday;
	public final Map<UUID, Long> taxTotal;
	/** Dinheiro criado (+) e destruído (-) hoje, por origem (relatório diário no log). */
	public final Map<String, Long> flowsToday;

	public TaxData() {
		this(false, 0, 1, 0, List.of(), 0, 0, 0, 0, Map.of(), Map.of(), Map.of(), Map.of(), Map.of());
	}

	private TaxData(boolean initialized, double pressure, double priceIndex, long perCapita, List<Float> history, int lastMove,
			long collectedTotal, long collectedToday, long collectedYesterday, Map<UUID, Long> lastSeen,
			Map<UUID, Long> incomeToday, Map<UUID, Long> taxToday, Map<UUID, Long> taxTotal, Map<String, Long> flowsToday) {
		this.flowsToday = new java.util.TreeMap<>(flowsToday);
		this.initialized = initialized;
		this.pressure = pressure;
		this.priceIndex = priceIndex;
		this.perCapita = perCapita;
		this.history = new ArrayList<>(history);
		this.lastMove = lastMove;
		this.collectedTotal = collectedTotal;
		this.collectedToday = collectedToday;
		this.collectedYesterday = collectedYesterday;
		this.lastSeen = new HashMap<>(lastSeen);
		this.incomeToday = new HashMap<>(incomeToday);
		this.taxToday = new HashMap<>(taxToday);
		this.taxTotal = new HashMap<>(taxTotal);
	}

	/** Crescimento do último dia medido, ou 0. */
	public double lastGrowth() {
		return history.isEmpty() ? 0 : history.getLast();
	}

	public void markDirty() {
		setDirty();
	}
}
