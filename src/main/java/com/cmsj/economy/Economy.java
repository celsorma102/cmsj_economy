package com.cmsj.economy;

import com.cmsj.Lang;
import net.minecraft.server.MinecraftServer;

import java.text.NumberFormat;
import java.util.Locale;
import java.util.UUID;

/**
 * Ponto de acesso à economia. Todos os métodos devem ser chamados na thread do servidor.
 * <p>
 * Os valores são guardados em <b>centavos</b> ({@code 100} = $1,00), para o mercado poder
 * ter itens baratos como pedregulho.
 */
public final class Economy {

	private static final Locale PT_BR = Locale.forLanguageTag("pt-BR");

	private Economy() {
	}

	private static EconomyData data(MinecraftServer server) {
		return server.getDataStorage().computeIfAbsent(EconomyData.TYPE);
	}

	/** Cria a conta com o saldo inicial, se o jogador ainda não tiver uma. */
	public static void ensureAccount(MinecraftServer server, UUID player) {
		EconomyData data = data(server);
		if (!data.hasAccount(player)) {
			data.setBalance(player, com.cmsj.data.EconomySettings.bank().startingBalance());
		}
	}

	/** Dinheiro em todos os bolsos (para medir a inflação). */
	public static long totalWallets(MinecraftServer server) {
		return data(server).total();
	}

	public static long getBalance(MinecraftServer server, UUID player) {
		return data(server).getBalance(player);
	}

	public static void setBalance(MinecraftServer server, UUID player, long amount) {
		if (amount < 0) {
			throw new IllegalArgumentException(Lang.tr("O saldo não pode ser negativo: ") + amount);
		}
		data(server).setBalance(player, amount);
	}

	/** Soma {@code amount} (pode ser negativo) ao saldo. Retorna falso se o saldo ficaria negativo. */
	public static boolean add(MinecraftServer server, UUID player, long amount) {
		long balance = getBalance(server, player);
		if (amount < 0 && balance < -amount) {
			return false;
		}
		if (amount > 0 && balance > Long.MAX_VALUE - amount) {
			return false;
		}
		setBalance(server, player, balance + amount);
		return true;
	}

	/**
	 * Transfere {@code amount} centavos de {@code from} para {@code to}.
	 *
	 * @return o resultado; o saldo só muda quando é {@link TransferResult#SUCCESS}
	 */
	public static TransferResult transfer(MinecraftServer server, UUID from, UUID to, long amount) {
		if (amount <= 0) {
			return TransferResult.INVALID_AMOUNT;
		}
		if (from.equals(to)) {
			return TransferResult.SAME_ACCOUNT;
		}
		// Quem nunca entrou no mundo recebe o saldo inicial antes, para não perdê-lo depois.
		ensureAccount(server, to);
		EconomyData data = data(server);
		long fromBalance = data.getBalance(from);
		if (fromBalance < amount) {
			return TransferResult.INSUFFICIENT_FUNDS;
		}
		long toBalance = data.getBalance(to);
		if (toBalance > Long.MAX_VALUE - amount) {
			return TransferResult.OVERFLOW;
		}
		data.setBalance(from, fromBalance - amount);
		data.setBalance(to, toBalance + amount);
		return TransferResult.SUCCESS;
	}

	/** Formata centavos como dinheiro: {@code 123456} vira {@code $1.234,56}. */
	public static String format(long cents) {
		NumberFormat nf = NumberFormat.getNumberInstance(PT_BR);
		nf.setMinimumFractionDigits(2);
		nf.setMaximumFractionDigits(2);
		return "$" + nf.format(cents / 100.0);
	}

	/** Formata um preço unitário que pode ter frações de centavo (ex.: $0,034). */
	public static String formatPrice(double cents) {
		NumberFormat nf = NumberFormat.getNumberInstance(PT_BR);
		if (cents < 10) {
			nf.setMinimumFractionDigits(3);
			nf.setMaximumFractionDigits(3);
		} else {
			nf.setMinimumFractionDigits(2);
			nf.setMaximumFractionDigits(2);
		}
		return "$" + nf.format(cents / 100.0);
	}

	public enum TransferResult {
		SUCCESS,
		INVALID_AMOUNT,
		SAME_ACCOUNT,
		INSUFFICIENT_FUNDS,
		OVERFLOW
	}
}
