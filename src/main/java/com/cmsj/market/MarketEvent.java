package com.cmsj.market;

import java.util.function.Predicate;

/**
 * Acontecimentos que mexem nos preços por alguns dias. O efeito entra aos poucos nas primeiras
 * horas e sai aos poucos nas últimas, para o gráfico mostrar uma curva e não um degrau.
 */
public enum MarketEvent {
	CONSTRUCTION_BOOM("Boom da construção", "Vilas em expansão pagam mais por blocos.",
			1.35, e -> e.category() == MarketCategory.BLOCKS),
	TIMBER_SHORTAGE("Escassez de madeira", "Um incêndio florestal derrubou a oferta de troncos.",
			1.60, e -> e.id().endsWith("_log") || e.id().endsWith("_planks")),
	GOLD_RUSH("Corrida do ouro", "Ouro inundou o mercado e os preços despencaram.",
			0.70, e -> e.id().contains("gold")),
	MINING_STRIKE("Greve dos mineiros", "Minas paradas: minérios ficaram escassos.",
			1.40, e -> e.category() == MarketCategory.ORES),
	WAR_RUMORS("Rumores de guerra", "Os vilarejos estão se armando. Armas e armaduras em alta.",
			1.45, e -> e.category() == MarketCategory.COMBAT),
	TOOL_SURPLUS("Excesso de ferramentas", "Ferreiros produziram demais; ferramentas em liquidação.",
			0.75, e -> e.category() == MarketCategory.TOOLS),
	INDUSTRIAL_REVOLUTION("Revolução industrial", "Engenhocas viraram moda. Redstone valorizada.",
			1.40, e -> e.category() == MarketCategory.REDSTONE),
	RECORD_HARVEST("Safra recorde", "Colheita farta derrubou o preço dos cultivos.",
			0.70, e -> e.category() == MarketCategory.FARMING),
	CROP_BLIGHT("Praga nas plantações", "Comida pronta ficou cara com a praga.",
			1.50, e -> e.category() == MarketCategory.FOOD),
	RESTLESS_NIGHTS("Noites agitadas", "Monstros por toda parte: drops sobrando no mercado.",
			0.70, e -> e.category() == MarketCategory.MOB_DROPS),
	DIAMOND_FEVER("Febre do diamante", "Colecionadores disputam cada diamante.",
			1.55, e -> e.id().contains("diamond"));

	/** Horas para o efeito chegar ao máximo e para sumir. */
	private static final double RAMP_HOURS = 4.0;

	public final String title;
	public final String description;
	public final double multiplier;
	private final Predicate<MarketCatalog.Entry> target;

	MarketEvent(String title, String description, double multiplier, Predicate<MarketCatalog.Entry> target) {
		this.title = title;
		this.description = description;
		this.multiplier = multiplier;
		this.target = target;
	}

	/** Título no idioma atual. */
	public String title() {
		return com.cmsj.Lang.tr(title);
	}

	public String description() {
		return com.cmsj.Lang.tr(description);
	}

	public boolean affects(MarketCatalog.Entry entry) {
		return target.test(entry);
	}

	public boolean isPriceUp() {
		return multiplier > 1.0;
	}

	/** Multiplicador efetivo depois de {@code elapsed} horas de um evento de {@code duration} horas. */
	public double effectAt(int elapsed, int duration) {
		double ramp = Math.min(1.0, Math.min(elapsed, duration - elapsed) / RAMP_HOURS);
		ramp = Math.max(0.0, ramp);
		return Math.exp(Math.log(multiplier) * ramp);
	}

	public static MarketEvent byName(String name) {
		try {
			return valueOf(name);
		} catch (IllegalArgumentException e) {
			return null;
		}
	}
}
