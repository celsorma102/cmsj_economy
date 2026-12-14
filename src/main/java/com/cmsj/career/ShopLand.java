package com.cmsj.career;

import com.cmsj.data.EconomySettings;
import com.cmsj.firm.FirmData;
import com.cmsj.land.LandData;
import com.cmsj.land.LandEngine;
import com.cmsj.market.MarketCategory;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;

import java.util.ArrayDeque;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Bônus de clientes das lojas de empresa em terreno da empresa, e do centro comercial: lojas de tipos
 * diferentes, abertas e com estoque, no mesmo conjunto de terrenos vizinhos da empresa.
 */
public final class ShopLand {
	private ShopLand() {
	}

	/** Fora de terreno da empresa; em terreno dela; em terreno dela, mas com o IPTU atrasado (sem bônus). */
	public static final int OUTSIDE = 0;
	public static final int ACTIVE = 1;
	public static final int OVERDUE = 2;

	/** {@code land} e {@code mall}: clientes a mais por hora; {@code types}: tipos de loja contados no lugar. */
	public record Bonus(int state, int land, int mall, int types) {
		static final Bonus NONE = new Bonus(OUTSIDE, 0, 0, 0);

		public int total() {
			return land + mall;
		}
	}

	private static LandData.Plot plotOf(LandData land, FirmData.Firm firm, String dimension, int x, int z) {
		LandData.Plot plot = land.at(dimension, x, z);
		return plot != null && plot.company == firm.id && firm.members.containsKey(plot.owner) ? plot : null;
	}

	public static Bonus bonus(MinecraftServer server, FirmData.Firm firm, CareerData.Shop shop) {
		if (firm == null) {
			return Bonus.NONE;
		}
		LandData land = LandEngine.data(server);
		LandData.Plot start = plotOf(land, firm, shop.dimension, shop.pos.getX() >> 4, shop.pos.getZ() >> 4);
		if (start == null) {
			return Bonus.NONE;
		}
		// Terrenos vizinhos da empresa, mesmo que de membros diferentes.
		Set<String> estate = new HashSet<>();
		ArrayDeque<LandData.Plot> queue = new ArrayDeque<>();
		estate.add(start.key());
		queue.add(start);
		int[][] sides = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
		while (!queue.isEmpty()) {
			LandData.Plot p = queue.poll();
			for (int[] d : sides) {
				LandData.Plot next = plotOf(land, firm, p.dimension, p.x + d[0], p.z + d[1]);
				if (next != null && estate.add(next.key())) {
					queue.add(next);
				}
			}
		}
		Set<MarketCategory> types = EnumSet.noneOf(MarketCategory.class);
		for (UUID member : firm.members.keySet()) {
			for (CareerData.Shop other : CareerEngine.profile(server, member).shops) {
				MarketCategory type = ShopRules.category(other);
				if (type == null || types.contains(type) || other.company != firm.id || !other.dimension.equals(shop.dimension)) {
					continue;
				}
				LandData.Plot at = land.at(other.dimension, other.pos.getX() >> 4, other.pos.getZ() >> 4);
				if (at != null && estate.contains(at.key()) && !ShopRules.paused(server, member, other) && stocked(server, other)) {
					types.add(type);
				}
			}
		}
		if (firm.landOwed > 0) {
			return new Bonus(OVERDUE, 0, 0, types.size());
		}
		var s = EconomySettings.firms().land();
		int mall = types.size() >= s.mallTypes2() ? 2 : types.size() >= s.mallTypes1() ? 1 : 0;
		return new Bonus(ACTIVE, s.customers(), mall * s.mallCustomers(), types.size());
	}

	/** Tem algo à venda. Com o chunk descarregado, vale a situação da última hora. */
	private static boolean stocked(MinecraftServer server, CareerData.Shop shop) {
		ServerLevel level = null;
		for (ServerLevel l : server.getAllLevels()) {
			if (l.dimension().identifier().toString().equals(shop.dimension)) {
				level = l;
			}
		}
		if (level == null) {
			return false;
		}
		if (!level.isLoaded(shop.pos)) {
			return shop.status == 0 && shop.soldTotal > 0;
		}
		Container container = CareerEngine.containerAt(level, shop.pos);
		return container != null && ShopService.hasStock(shop, container);
	}
}
