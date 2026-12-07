package com.cmsj.contract;

/**
 * Níveis de reputação com os aldeões. Cada nível libera mais contratos ao mesmo tempo,
 * contratos mais difíceis (e que pagam mais) e desconto nas compras do mercado.
 */
public enum ReputationLevel {
	UNKNOWN("Desconhecido", 0, 2, 1, 0),
	KNOWN("Conhecido", 40, 2, 2, 2),
	TRUSTED("Confiável", 120, 3, 3, 4),
	RESPECTED("Respeitado", 300, 3, 4, 6),
	LEGENDARY("Lendário", 650, 4, 5, 8);

	public final String label;
	public final int minPoints;
	/** Quantos contratos podem estar aceitos ao mesmo tempo. */
	public final int slots;
	/** Maior dificuldade de contrato que pode ser aceita. */
	public final int maxTier;
	/** Desconto nas compras do mercado, em %. */
	public final int discountPercent;

	ReputationLevel(String label, int minPoints, int slots, int maxTier, int discountPercent) {
		this.label = label;
		this.minPoints = minPoints;
		this.slots = slots;
		this.maxTier = maxTier;
		this.discountPercent = discountPercent;
	}

	public static ReputationLevel of(int points) {
		ReputationLevel result = UNKNOWN;
		for (ReputationLevel level : values()) {
			if (points >= level.minPoints) {
				result = level;
			}
		}
		return result;
	}

	/** Nível que libera contratos da dificuldade {@code tier}. */
	public static ReputationLevel requiredFor(int tier) {
		for (ReputationLevel level : values()) {
			if (level.maxTier >= tier) {
				return level;
			}
		}
		return LEGENDARY;
	}

	/** Nome no idioma atual. */
	public String label() {
		return com.cmsj.Lang.tr(label);
	}

	public ReputationLevel next() {
		ReputationLevel[] values = values();
		return ordinal() + 1 < values.length ? values[ordinal() + 1] : null;
	}
}
