package com.cmsj;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.server.level.ServerPlayer;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * Textos em português e inglês. O português é o texto "base" escrito no código; o inglês vem de
 * {@code assets/cmsj_economy/texts_en.json} (texto em português → texto em inglês) ou de
 * {@link #t(String, String)}.
 * <p>
 * Qual idioma usar: no cliente, o idioma escolhido no jogo; no servidor, o idioma do jogador para
 * quem a mensagem vai ({@link #run}/{@link #as}). Qualquer idioma que não comece com "pt" usa inglês.
 */
public final class Lang {
	private static final ThreadLocal<Boolean> CURRENT = new ThreadLocal<>();
	private static final Map<String, String> EN = new HashMap<>();
	/** Idioma do cliente; trocado pelo lado do cliente. No servidor dedicado fica em português. */
	public static volatile BooleanSupplier clientEnglish = () -> false;

	static {
		try (InputStream in = Lang.class.getResourceAsStream("/assets/cmsj_economy/texts_en.json")) {
			if (in != null) {
				JsonObject json = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
				json.entrySet().forEach(e -> EN.put(e.getKey(), e.getValue().getAsString()));
			}
		} catch (Exception e) {
			CMSJ_economy.LOGGER.warn("Não foi possível ler as traduções em inglês", e);
		}
	}

	private Lang() {
	}

	public static boolean isEnglish(String language) {
		return language != null && !language.toLowerCase(java.util.Locale.ROOT).startsWith("pt");
	}

	public static boolean isEnglish(ServerPlayer player) {
		return isEnglish(player.clientInformation().language());
	}

	/** Idioma em uso agora: o do jogador do contexto, ou o do cliente. */
	public static boolean en() {
		Boolean b = CURRENT.get();
		return b != null ? b : clientEnglish.getAsBoolean();
	}

	/** Texto em português traduzido pelo dicionário (ou ele mesmo, se não houver tradução). */
	public static String tr(String pt) {
		if (pt == null || !en()) {
			return pt;
		}
		return EN.getOrDefault(pt, pt);
	}

	/** Escolhe entre os dois textos. */
	public static String t(String pt, String en) {
		return en() ? en : pt;
	}

	/** Manda uma mensagem de chat montada no idioma do jogador. */
	public static void say(ServerPlayer player, Supplier<net.minecraft.network.chat.Component> message) {
		run(player, () -> player.sendSystemMessage(message.get()));
	}

	/** Roda com o idioma do jogador (mensagens, respostas da tela). */
	public static void run(ServerPlayer player, Runnable action) {
		as(player, () -> {
			action.run();
			return null;
		});
	}

	/** Uma ação que pode lançar exceção (ex.: comandos do Brigadier). */
	@FunctionalInterface
	public interface CheckedAction<T, E extends Exception> {
		T get() throws E;
	}

	/** Como {@link #as}, mas deixa a exceção da ação passar (para comandos). */
	public static <T, E extends Exception> T asChecked(ServerPlayer player, CheckedAction<T, E> action) throws E {
		if (player == null) {
			return action.get();
		}
		Boolean previous = CURRENT.get();
		CURRENT.set(isEnglish(player));
		try {
			return action.get();
		} finally {
			if (previous == null) {
				CURRENT.remove();
			} else {
				CURRENT.set(previous);
			}
		}
	}

	public static <T> T as(ServerPlayer player, Supplier<T> action) {
		if (player == null) {
			return action.get();
		}
		Boolean previous = CURRENT.get();
		CURRENT.set(isEnglish(player));
		try {
			return action.get();
		} finally {
			if (previous == null) {
				CURRENT.remove();
			} else {
				CURRENT.set(previous);
			}
		}
	}
}
