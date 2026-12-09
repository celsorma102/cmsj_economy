package com.cmsj.economy;

import com.cmsj.CMSJ_economy;
import com.mojang.serialization.Codec;
import net.minecraft.core.UUIDUtil;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Saldo de todos os jogadores, em centavos, salvo junto com o mundo em
 * {@code <mundo>/data/cmsj_economy/wallet.dat}.
 * <p>
 * O arquivo antigo ({@code balances.dat}) guardava dólares inteiros; ele é ignorado e cada
 * jogador recebe o novo saldo inicial.
 */
public class EconomyData extends SavedData {
	private static final Codec<EconomyData> CODEC = Codec.unboundedMap(UUIDUtil.STRING_CODEC, Codec.LONG)
			.xmap(EconomyData::new, data -> data.balances);

	public static final SavedDataType<EconomyData> TYPE = new SavedDataType<>(
			CMSJ_economy.id("wallet"),
			EconomyData::new,
			CODEC,
			null // sem DataFixer: o formato é nosso
	);

	private final Map<UUID, Long> balances;

	public EconomyData() {
		this.balances = new HashMap<>();
	}

	private EconomyData(Map<UUID, Long> balances) {
		this.balances = new HashMap<>(balances);
	}

	public boolean hasAccount(UUID player) {
		return balances.containsKey(player);
	}

	/** Soma dos bolsos de todos os jogadores. */
	public long total() {
		long sum = 0;
		for (long v : balances.values()) {
			sum += v;
		}
		return sum;
	}

	public long getBalance(UUID player) {
		return balances.getOrDefault(player, 0L);
	}

	public void setBalance(UUID player, long amount) {
		balances.put(player, amount);
		setDirty();
	}
}
