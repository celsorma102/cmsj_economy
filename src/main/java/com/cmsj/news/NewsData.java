package com.cmsj.news;

import com.cmsj.CMSJ_economy;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Jornal diário, salvo em {@code <mundo>/data/cmsj_economy/news.dat}. */
public class NewsData extends SavedData {

	/** Variação de preço de um item (ou ação) em 24 horas: 0,12 = +12%. */
	public record Mover(String id, double change) {
		static final Codec<Mover> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.fieldOf("id").forGetter(Mover::id),
				Codec.DOUBLE.fieldOf("change").forGetter(Mover::change)
		).apply(i, Mover::new));
	}

	/** A parte "fechada" da edição: números de ontem, calculados na virada do dia. */
	public record Edition(long day, List<Mover> gainers, List<Mover> losers, String mostSold, int mostSoldAmount,
			String sector, double sectorChange, String stock, double stockChange, String dividend, double dividendYield,
			String watch) {
		static final Codec<Edition> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.LONG.fieldOf("day").forGetter(Edition::day),
				Mover.CODEC.listOf().fieldOf("gainers").forGetter(Edition::gainers),
				Mover.CODEC.listOf().fieldOf("losers").forGetter(Edition::losers),
				Codec.STRING.fieldOf("most_sold").forGetter(Edition::mostSold),
				Codec.INT.fieldOf("most_sold_amount").forGetter(Edition::mostSoldAmount),
				Codec.STRING.fieldOf("sector").forGetter(Edition::sector),
				Codec.DOUBLE.fieldOf("sector_change").forGetter(Edition::sectorChange),
				Codec.STRING.fieldOf("stock").forGetter(Edition::stock),
				Codec.DOUBLE.fieldOf("stock_change").forGetter(Edition::stockChange),
				Codec.STRING.fieldOf("dividend").forGetter(Edition::dividend),
				Codec.DOUBLE.fieldOf("dividend_yield").forGetter(Edition::dividendYield),
				Codec.STRING.fieldOf("watch").forGetter(Edition::watch)
		).apply(i, Edition::new));

		static final Edition EMPTY = new Edition(0, List.of(), List.of(), "", 0, "", 0, "", 0, "", 0, "");
	}

	private static final Codec<NewsData> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.optionalFieldOf("rumor_event", "").forGetter(d -> d.rumorEvent),
			Codec.INT.optionalFieldOf("rumor_source", 0).forGetter(d -> d.rumorSource),
			Codec.BOOL.optionalFieldOf("rumor_true", false).forGetter(d -> d.rumorTrue),
			Edition.CODEC.optionalFieldOf("edition", Edition.EMPTY).forGetter(d -> d.edition),
			UUIDUtil.STRING_CODEC.listOf().optionalFieldOf("paid", List.of()).forGetter(d -> List.copyOf(d.paid)),
			Codec.unboundedMap(Codec.STRING, Codec.LONG).optionalFieldOf("ads", Map.of()).forGetter(d -> d.ads)
	).apply(i, NewsData::new));

	public static final SavedDataType<NewsData> TYPE = new SavedDataType<>(
			CMSJ_economy.id("news"),
			NewsData::new,
			CODEC,
			null
	);

	public static final int SOURCE_RELIABLE = 0;
	public static final int SOURCE_TAVERN = 1;

	/** Evento do boato de hoje (nome do enum), ou vazio num dia calmo. */
	public String rumorEvent;
	public int rumorSource;
	/** O boato é verdadeiro: o evento começa na próxima virada do dia. */
	public boolean rumorTrue;
	public Edition edition;
	/** Quem comprou a edição completa de hoje. */
	public final Set<UUID> paid;
	/** Anúncios nos classificados: id da loja → hora do mercado em que o anúncio acaba. */
	public final Map<String, Long> ads;

	public NewsData() {
		this("", 0, false, Edition.EMPTY, List.of(), Map.of());
	}

	private NewsData(String rumorEvent, int rumorSource, boolean rumorTrue, Edition edition, List<UUID> paid,
			Map<String, Long> ads) {
		this.rumorEvent = rumorEvent;
		this.rumorSource = rumorSource;
		this.rumorTrue = rumorTrue;
		this.edition = edition;
		this.paid = new HashSet<>(paid);
		this.ads = new HashMap<>(ads);
	}

	public void markDirty() {
		setDirty();
	}

	static List<Mover> copy(List<Mover> list) {
		return new ArrayList<>(list);
	}
}
