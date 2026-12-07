package com.cmsj.market;

/**
 * Contas de preço usadas tanto pelo servidor (para cobrar) quanto pela tela (para mostrar a estimativa).
 * <p>
 * Cada unidade comprada sobe o preço da próxima por um fator {@code f > 1}; cada unidade vendida
 * baixa por {@code 1/f}. O total de {@code n} unidades é a soma de uma progressão geométrica.
 */
public final class MarketMath {
	/** Limites do quanto o preço pode se afastar do preço base. */
	public static final double MIN_MULTIPLIER = 0.25;
	public static final double MAX_MULTIPLIER = 4.0;

	private MarketMath() {
	}

	/** Custo total, em centavos (arredondado para cima), de comprar {@code n} unidades. */
	public static long buyTotal(double unitPrice, double factor, int n) {
		return (long) Math.ceil(geometricSum(unitPrice, factor, n));
	}

	/** Receita total, em centavos (arredondada para baixo), de vender {@code n} unidades. */
	public static long sellTotal(double unitPrice, double factor, int n) {
		return (long) Math.floor(geometricSum(unitPrice, 1.0 / factor, n));
	}

	/** Quantas unidades cabem em {@code budget} centavos. */
	public static int maxAffordable(double unitPrice, double factor, long budget, int cap) {
		if (unitPrice <= 0) {
			return cap;
		}
		int lo = 0;
		int hi = cap;
		while (lo < hi) {
			int mid = (lo + hi + 1) >>> 1;
			if (buyTotal(unitPrice, factor, mid) <= budget) {
				lo = mid;
			} else {
				hi = mid - 1;
			}
		}
		return lo;
	}

	private static double geometricSum(double first, double ratio, int n) {
		if (n <= 0) {
			return 0;
		}
		if (Math.abs(ratio - 1.0) < 1e-12) {
			return first * n;
		}
		return first * (Math.pow(ratio, n) - 1.0) / (ratio - 1.0);
	}
}
