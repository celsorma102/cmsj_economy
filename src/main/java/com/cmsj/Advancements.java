package com.cmsj;

import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.server.level.ServerPlayer;

/**
 * Conquistas do mod ({@code data/cmsj_economy/advancement/}). Todas usam o gatilho
 * {@code minecraft:impossible} com o critério "done" e são dadas pelo código.
 */
public final class Advancements {
	private Advancements() {
	}

	public static void grant(ServerPlayer player, String name) {
		if (player == null) {
			return;
		}
		var server = player.level().getServer();
		AdvancementHolder holder = server.getAdvancements().get(CMSJ_economy.id(name));
		if (holder != null && !player.getAdvancements().getOrStartProgress(holder).isDone()) {
			player.getAdvancements().award(holder, "done");
		}
	}

	/** Conquistas de patrimônio (bolso + conta + carteira), em centavos. */
	public static void checkNetWorth(ServerPlayer player, long netWorth) {
		if (netWorth >= 1_000_00L) {
			grant(player, "worth_1k");
		}
		if (netWorth >= 10_000_00L) {
			grant(player, "worth_10k");
		}
		if (netWorth >= 100_000_00L) {
			grant(player, "worth_100k");
		}
	}
}
