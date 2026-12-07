package com.cmsj.market;

/**
 * Categorias do mercado. Cada uma tem o próprio comportamento:
 * <ul>
 *     <li>{@code elasticity}: quanto o preço reage a compras e vendas do jogador;</li>
 *     <li>{@code volatility}: quanto o preço oscila sozinho com o tempo;</li>
 *     <li>{@code spread}: diferença entre o preço de compra e o de venda.</li>
 * </ul>
 */
public enum MarketCategory {
	BLOCKS("Blocos", "minecraft:grass_block", 0.30, 0.6, 0.30),
	ORES("Minérios", "minecraft:diamond", 0.40, 1.6, 0.25),
	TOOLS("Ferramentas", "minecraft:iron_pickaxe", 0.35, 0.8, 0.35),
	COMBAT("Combate", "minecraft:iron_sword", 0.35, 1.0, 0.35),
	REDSTONE("Redstone", "minecraft:redstone", 0.35, 1.0, 0.30),
	FARMING("Agricultura", "minecraft:wheat", 0.30, 1.2, 0.30),
	FOOD("Comida", "minecraft:bread", 0.30, 1.0, 0.30),
	MOB_DROPS("Drops", "minecraft:ender_pearl", 0.40, 1.3, 0.30),
	MISC("Diversos", "minecraft:chest", 0.30, 0.7, 0.35);

	public final String label;
	public final String icon;
	public final double elasticity;
	public final double volatility;
	public final double spread;

	MarketCategory(String label, String icon, double elasticity, double volatility, double spread) {
		this.label = label;
		this.icon = icon;
		this.elasticity = elasticity;
		this.volatility = volatility;
		this.spread = spread;
	}

	/** Nome no idioma atual. */
	public String label() {
		return com.cmsj.Lang.tr(label);
	}

	public static MarketCategory byOrdinal(int ordinal) {
		MarketCategory[] values = values();
		return ordinal >= 0 && ordinal < values.length ? values[ordinal] : MISC;
	}
}
