package com.cmsj.career;

import com.cmsj.Lang;
import java.util.List;

/**
 * Níveis da Carreira de Comerciante: quanto XP cada nível pede e o que ele libera. Usado pelo
 * servidor (regras) e pela tela (trilha de recompensas), por isso não depende de nada do jogo.
 * <p>
 * A trilha principal vai até o nível {@link #MAIN_MAX}. Depois dele a carreira não acaba: cada
 * nível extra pede o mesmo XP e paga um bônus menor em dinheiro, que sobe devagar.
 */
public final class CareerLevels {
	/** Último nível da trilha principal. */
	public static final int MAIN_MAX = 50;

	/** O que um nível dá. {@code money} em centavos (0 = nenhum). */
	public record Reward(int level, String title, String description, long money) {
		/** Título no idioma atual. */
		@Override
		public String title() {
			return com.cmsj.Lang.tr(title);
		}

		@Override
		public String description() {
			return com.cmsj.Lang.tr(description);
		}
	}

	/** Trilha principal. A última linha (51) só descreve os níveis infinitos para a tela. */
	public static final List<Reward> REWARDS = List.of(
			new Reward(2, "Bônus de iniciante", "Recebe $2,50 para começar.", 250),
			new Reward(3, "Ordens de compra", "Encomende itens: compra sozinho quando chegarem ou baixarem (até 3).", 0),
			new Reward(4, "Loja no baú", "Registre 1 baú: clientes compram dele a cada hora.", 0),
			new Reward(5, "Mais contratos", "+1 contrato ativo ao mesmo tempo.", 0),
			new Reward(6, "Bônus de comerciante", "Recebe $10.", 1000),
			new Reward(7, "Segunda loja", "Até 2 baús de loja.", 0),
			new Reward(8, "Contatos no Nether", "Itens de progressão vendem por +3% no mercado.", 0),
			new Reward(9, "Mais ordens", "Até 6 ordens de compra.", 0),
			new Reward(10, "Caravanas", "Pedidos grandes de caravanas no quadro, com recompensa alta.", 0),
			new Reward(11, "Bônus de atacadista", "Recebe $30.", 3000),
			new Reward(12, "Bom de negócio", "Vendas no mercado rendem +3%.", 0),
			new Reward(13, "Terceira loja", "Até 3 baús e +1 cliente por hora em cada loja.", 0),
			new Reward(14, "Fornecedor de confiança", "Itens de progressão vendem por +5% no mercado.", 0),
			new Reward(15, "Informante", "Veja na vitrine o que chega na próxima troca.", 0),
			new Reward(16, "Bônus de mercador", "Recebe $100.", 10000),
			new Reward(17, "Agenda cheia", "+2 contratos ativos no total.", 0),
			new Reward(18, "Negociador", "Vendas no mercado rendem +6%.", 0),
			new Reward(19, "Bônus de lojista", "Recebe $200.", 20000),
			new Reward(20, "Mercador", "Título de Mercador e $200.", 20000),
			new Reward(21, "Carteira de ordens", "Até 9 ordens de compra.", 0),
			new Reward(22, "Bônus de praça", "Recebe $250.", 25000),
			new Reward(23, "Freguesia fiel", "+2 clientes por hora em cada loja.", 0),
			new Reward(24, "Bônus de feira", "Recebe $300.", 30000),
			new Reward(25, "Lábia", "Vendas no mercado rendem +8%.", 0),
			new Reward(26, "Rotas do Nether", "Itens de progressão vendem por +7% no mercado.", 0),
			new Reward(27, "Bônus de entreposto", "Recebe $400.", 40000),
			new Reward(28, "Escritório", "+3 contratos ativos no total.", 0),
			new Reward(29, "Ordens longas", "Ordens de compra valem 120h em vez de 72h.", 0),
			new Reward(30, "Barão do Comércio", "Título de Barão e $600.", 60000),
			new Reward(31, "Rota das caravanas", "Caravanas aparecem com mais frequência.", 0),
			new Reward(32, "Negociante nato", "Vendas no mercado rendem +10%.", 0),
			new Reward(33, "Bônus de guilda", "Recebe $800.", 80000),
			new Reward(34, "Vitrine famosa", "+3 clientes por hora em cada loja.", 0),
			new Reward(35, "Monopólio do Nether", "Itens de progressão vendem por +9% no mercado.", 0),
			new Reward(36, "Corretora", "Até 12 ordens de compra.", 0),
			new Reward(37, "Bônus de banqueiro", "Recebe $1.000.", 100000),
			new Reward(38, "Bônus de investidor", "Recebe $1.200.", 120000),
			new Reward(39, "Agenda lotada", "+4 contratos ativos no total.", 0),
			new Reward(40, "Grande Mercador", "Título de Grande Mercador, vendas +12% e $1.500.", 150000),
			new Reward(41, "Bônus de exportador", "Recebe $1.800.", 180000),
			new Reward(42, "Clientela da região", "+4 clientes por hora em cada loja.", 0),
			new Reward(43, "Caravanas ricas", "Caravanas pagam 25% a mais.", 0),
			new Reward(44, "Bônus de empresário", "Recebe $2.500.", 250000),
			new Reward(45, "Livre comércio", "Itens de progressão vendem por +12% no mercado.", 0),
			new Reward(46, "Bônus de financista", "Recebe $3.000.", 300000),
			new Reward(47, "Mestre negociador", "Vendas no mercado rendem +13%.", 0),
			new Reward(48, "Bolsa de valores", "Até 15 ordens de compra.", 0),
			new Reward(49, "Bônus de magnata", "Recebe $4.000.", 400000),
			new Reward(50, "Magnata", "Título de Magnata, vendas +15% e $10.000.", 1000000),
			new Reward(51, "Prestígio (infinito)", "Depois do 50 a carreira continua: cada nível dá um bônus "
					+ "em dinheiro, a partir de $100 e subindo devagar (até $500).", 0)
	);

	private CareerLevels() {
	}

	// ---------------------------------------------------------------- XP

	/** XP para ir do nível {@code level} ao seguinte. Depois do 50, fica fixo. */
	public static long xpToNext(int level) {
		long k = Math.min(level, MAIN_MAX) - 1L;
		return 80 + 30 * k + Math.round(2.5 * k * k);
	}

	/** XP total necessário para chegar ao nível. */
	public static long xpAt(int level) {
		long total = 0;
		int main = Math.min(level, MAIN_MAX);
		for (int l = 1; l < main; l++) {
			total += xpToNext(l);
		}
		if (level > MAIN_MAX) {
			total += (long) (level - MAIN_MAX) * xpToNext(MAIN_MAX);
		}
		return total;
	}

	/** Nível para um total de XP (sem limite). */
	public static int levelFor(long xp) {
		long atMain = xpAt(MAIN_MAX);
		if (xp >= atMain) {
			long extra = (xp - atMain) / xpToNext(MAIN_MAX);
			return (int) Math.min(Integer.MAX_VALUE, MAIN_MAX + extra);
		}
		int level = 1;
		while (xp >= xpToNext(level)) {
			xp -= xpToNext(level);
			level++;
		}
		return level;
	}

	/** Bônus de cada nível depois do 50: $100 no 51, +$5 por nível, até $500. */
	public static long prestigeMoney(int level) {
		return Math.min(500_00L, 100_00L + 5_00L * (level - MAIN_MAX - 1));
	}

	/** Recompensa daquele nível, ou null. Depois do 50, sempre o bônus de prestígio. */
	public static Reward rewardAt(int level) {
		if (level > MAIN_MAX) {
			long money = prestigeMoney(level);
			return new Reward(level, Lang.tr("Prestígio ") + (level - MAIN_MAX), Lang.tr("Recebe ") + dollars(money) + ".", money);
		}
		for (Reward r : REWARDS) {
			if (r.level() == level) {
				return r;
			}
		}
		return null;
	}

	private static String dollars(long cents) {
		return "$" + String.format(java.util.Locale.forLanguageTag("pt-BR"), "%,d", cents / 100);
	}

	public static String title(int level) {
		if (level > MAIN_MAX) {
			return Lang.tr("Magnata +") + (level - MAIN_MAX);
		} else if (level >= 50) {
			return Lang.tr("Magnata");
		} else if (level >= 40) {
			return Lang.tr("Grande Mercador");
		} else if (level >= 30) {
			return Lang.tr("Barão do Comércio");
		} else if (level >= 20) {
			return Lang.tr("Mercador");
		} else if (level >= 10) {
			return Lang.tr("Atacadista");
		} else if (level >= 5) {
			return Lang.tr("Comerciante");
		}
		return Lang.tr("Aprendiz");
	}

	// ---------------------------------------------------------------- vantagens

	public static int maxOrders(int level) {
		return level >= 48 ? 15 : level >= 36 ? 12 : level >= 21 ? 9 : level >= 9 ? 6 : level >= 3 ? 3 : 0;
	}

	public static int orderHours(int level) {
		return level >= 29 ? 120 : 72;
	}

	/** Lojas próprias, sem empresa (no máximo 3). As de empresa têm o limite de {@link com.cmsj.firm.FirmLevels#shopLimit}. */
	public static int maxShops(int level) {
		return level >= 13 ? 3 : level >= 7 ? 2 : level >= 4 ? 1 : 0;
	}

	public static int extraContractSlots(int level) {
		return level >= 39 ? 4 : level >= 28 ? 3 : level >= 17 ? 2 : level >= 5 ? 1 : 0;
	}

	/** Bônus a mais ao vender itens de progressão no mercado (0.03 = +3%). */
	public static double progressionBonus(int level) {
		return level >= 45 ? 0.12 : level >= 35 ? 0.09 : level >= 26 ? 0.07 : level >= 14 ? 0.05 : level >= 8 ? 0.03 : 0.0;
	}

	/** Bônus nas vendas do mercado (0.03 = +3%). */
	public static double sellBonus(int level) {
		return level >= 50 ? 0.15 : level >= 47 ? 0.13 : level >= 40 ? 0.12 : level >= 32 ? 0.10 : level >= 25 ? 0.08
				: level >= 18 ? 0.06 : level >= 12 ? 0.03 : 0.0;
	}

	public static boolean caravans(int level) {
		return level >= 10;
	}

	/** Chance por hora de surgir uma caravana. */
	public static double caravanChance(int level) {
		return level >= 31 ? 0.10 : 0.06;
	}

	/** Multiplicador da recompensa das caravanas. */
	public static double caravanReward(int level) {
		return level >= 43 ? 1.25 : 1.0;
	}

	public static boolean preview(int level) {
		return level >= 15;
	}

	public static int extraCustomers(int level) {
		return level >= 42 ? 4 : level >= 34 ? 3 : level >= 23 ? 2 : level >= 13 ? 1 : 0;
	}

	/** Margens que o dono pode pôr na loja, sobre o preço justo do mercado. */
	public static final int[] SHOP_MARGINS = {0, 10, 25, 50};
}
