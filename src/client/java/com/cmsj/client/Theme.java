package com.cmsj.client;

import com.cmsj.CMSJ_economy;
import com.cmsj.Lang;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Cores das telas do mod e preferências do jogador. Ficam só no computador dele
 * ({@code config/cmsj_economy-client.json}) e valem em qualquer mundo ou servidor.
 */
public final class Theme {
	private Theme() {
	}

	/** Cores na ordem dos campos C_* de {@link #apply()}. */
	public enum Palette {
		DARK(false, 0xF00E1117, 0xFF171C24, 0xFF1F2530, 0xFF2A3240, 0xFF343D4C, 0xFFE8B23A, 0xFF4CD07D, 0xFFE5534B, 0xFFB57BFF,
				0xFF5AA9E6, 0xFFE6E9EF, 0xFF8B95A5, 0xFF4A5260, 0xFFF2F4F8, 0xFFFF8A3D, 0xFF2B3340, 0xFF12161C),
		LIGHT(true, 0xFAF4F6F9, 0xFFE7EBF1, 0xFFD9DFE8, 0xFFC7D0DD, 0xFFA3AEBF, 0xFF8A5A00, 0xFF14713A, 0xFFB3261E, 0xFF6F35B5,
				0xFF1A5F9E, 0xFF1A202B, 0xFF4C5767, 0xFF6C7685, 0xFF11161F, 0xFFA84A00, 0xFFCBD3DE, 0xFFA9B2BF),
		VANILLA(true, 0xFFC6C6C6, 0xFFB8B8B8, 0xFFABABAB, 0xFF9A9A9A, 0xFF555555, 0xFF5E3C00, 0xFF0B4D22, 0xFF861410, 0xFF4F1F8A,
				0xFF123F73, 0xFF1E1E1E, 0xFF3A3A3A, 0xFF595959, 0xFF141414, 0xFF7A3200, 0xFF9C9C9C, 0xFF7C7C7C),
		NETHER(false, 0xF0170A0C, 0xFF241014, 0xFF32171B, 0xFF472227, 0xFF5E2D31, 0xFFFFB347, 0xFF6BD08A, 0xFFFF6B5E, 0xFFC98BFF,
				0xFF6FB4E8, 0xFFF7E6E1, 0xFFB4938E, 0xFF6E4A4A, 0xFFFFF3EE, 0xFFFF8A3D, 0xFF3A2024, 0xFF1C0E10),
		OCEAN(false, 0xF0071722, 0xFF0D2433, 0xFF143244, 0xFF1D455C, 0xFF2A5C77, 0xFFF0C457, 0xFF4FDCA0, 0xFFFF7468, 0xFFB79BFF,
				0xFF5CC3F0, 0xFFE3F3FA, 0xFF87A9BA, 0xFF44667A, 0xFFF0FAFF, 0xFFFF9A52, 0xFF1C3F52, 0xFF0A1C28),
		CONTRAST(false, 0xFF000000, 0xFF0A0A0A, 0xFF1C1C1C, 0xFF3A3A3A, 0xFFB0B0B0, 0xFFFFD83D, 0xFF5CFF8F, 0xFFFF7A70, 0xFFD6A8FF,
				0xFF7CCBFF, 0xFFFFFFFF, 0xFFD6D6D6, 0xFF8E8E8E, 0xFFFFFFFF, 0xFFFFA35C, 0xFF303030, 0xFF000000);

		public final boolean light;
		final int[] colors;

		Palette(boolean light, int... colors) {
			this.light = light;
			this.colors = colors;
		}

		public int background() {
			return colors[0] | 0xFF000000;
		}

		public int panel() {
			return colors[2];
		}

		public int border() {
			return colors[4];
		}

		public int text() {
			return colors[10];
		}

		/** Amostras para a prévia: dourado, verde, vermelho e azul. */
		public int[] samples() {
			return new int[] {colors[5], colors[6], colors[7], colors[9]};
		}

		public String label() {
			return switch (this) {
				case DARK -> Lang.t("Escuro", "Dark");
				case LIGHT -> Lang.t("Claro", "Light");
				case VANILLA -> "Vanilla";
				case NETHER -> "Nether";
				case OCEAN -> Lang.t("Oceano", "Ocean");
				case CONTRAST -> Lang.t("Contraste", "Contrast");
			};
		}
	}

	/** Cor de destaque: tom para fundo escuro e para fundo claro. DEFAULT usa as cores do tema. */
	public enum Accent {
		DEFAULT(0, 0), GOLD(0xFFE8B23A, 0xFF7A4E00), BLUE(0xFF5AA9E6, 0xFF164F86), GREEN(0xFF4CD07D, 0xFF0E5A2B),
		PURPLE(0xFFB57BFF, 0xFF5A2899), RED(0xFFF0685F, 0xFF96201A), PINK(0xFFFF8AC6, 0xFF97215F);

		final int onDark;
		final int onLight;

		Accent(int onDark, int onLight) {
			this.onDark = onDark;
			this.onLight = onLight;
		}

		public int color() {
			return this == DEFAULT ? C_GOLD : isLight() ? onLight : onDark;
		}

		public String label() {
			return switch (this) {
				case DEFAULT -> Lang.t("Do tema", "From the theme");
				case GOLD -> Lang.t("Dourado", "Gold");
				case BLUE -> Lang.t("Azul", "Blue");
				case GREEN -> Lang.t("Verde", "Green");
				case PURPLE -> Lang.t("Roxo", "Purple");
				case RED -> Lang.t("Vermelho", "Red");
				case PINK -> Lang.t("Rosa", "Pink");
			};
		}
	}

	public enum Start {
		MARKET, COMPANY, SHOPS, LAST
	}

	public enum Hud {
		TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT, HIDDEN
	}

	/** O que é salvo. Campos ausentes ou desconhecidos no arquivo voltam ao padrão. */
	public static final class Prefs {
		public Palette palette = Palette.DARK;
		public Accent accent = Accent.DEFAULT;
		public boolean colorblind;
		public Start start = Start.MARKET;
		/** Nome da última aba usada, para {@link Start#LAST}. */
		public String lastTab = "";
		public Hud hud = Hud.TOP_LEFT;
	}

	public static int C_BG, C_PANEL, C_PANEL_2, C_HOVER, C_BORDER, C_GOLD, C_GREEN, C_RED, C_PURPLE, C_BLUE, C_TEXT, C_MUTED,
			C_DISABLED, C_BUTTON_TEXT, C_ORANGE, C_LAND_FREE, C_LAND_UNKNOWN;
	/** Títulos e destaques. */
	public static int C_ACCENT;
	public static int C_LAND_MINE, C_LAND_FRIEND, C_LAND_OTHER;
	public static final int C_LAND_BLOCKED = 0xFF5B3F86;
	public static int C_LAND_FIRM;

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static Prefs prefs = new Prefs();

	static {
		apply();
	}

	public static Prefs prefs() {
		return prefs;
	}

	public static boolean isLight() {
		return prefs.palette.light;
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("cmsj_economy-client.json");
	}

	public static void load() {
		Path file = file();
		if (Files.exists(file)) {
			try {
				Prefs read = GSON.fromJson(Files.readString(file), Prefs.class);
				if (read != null) {
					prefs = read;
				}
			} catch (Exception e) {
				CMSJ_economy.LOGGER.warn("Preferências das telas ilegíveis, usando o padrão", e);
			}
		}
		Prefs base = new Prefs();
		if (prefs.palette == null) prefs.palette = base.palette;
		if (prefs.accent == null) prefs.accent = base.accent;
		if (prefs.start == null) prefs.start = base.start;
		if (prefs.lastTab == null) prefs.lastTab = base.lastTab;
		if (prefs.hud == null) prefs.hud = base.hud;
		apply();
	}

	public static void save() {
		try {
			Files.createDirectories(file().getParent());
			Files.writeString(file(), GSON.toJson(prefs));
		} catch (Exception e) {
			CMSJ_economy.LOGGER.warn("Não deu para salvar as preferências das telas", e);
		}
	}

	/** Volta tudo ao padrão (menos a última aba usada). */
	public static void reset() {
		String last = prefs.lastTab;
		prefs = new Prefs();
		prefs.lastTab = last;
		changed();
	}

	/** Aplica e salva depois de mexer em {@link #prefs()}. */
	public static void changed() {
		apply();
		save();
	}

	private static void apply() {
		int[] c = prefs.palette.colors;
		boolean light = prefs.palette.light;
		C_BG = c[0];
		C_PANEL = c[1];
		C_PANEL_2 = c[2];
		C_HOVER = c[3];
		C_BORDER = c[4];
		C_GOLD = c[5];
		C_GREEN = prefs.colorblind ? light ? 0xFF00528A : 0xFF56B4E9 : c[6];
		C_RED = prefs.colorblind ? light ? 0xFF963A00 : 0xFFFF7F2A : c[7];
		C_PURPLE = c[8];
		C_BLUE = c[9];
		C_TEXT = c[10];
		C_MUTED = c[11];
		C_DISABLED = c[12];
		C_BUTTON_TEXT = c[13];
		C_ORANGE = c[14];
		C_LAND_FREE = c[15];
		C_LAND_UNKNOWN = c[16];
		C_LAND_MINE = prefs.colorblind ? 0xFF1F6FB0 : 0xFF2F7D4A;
		C_LAND_FRIEND = prefs.colorblind ? 0xFF8CC8EC : 0xFF2D5F8A;
		C_LAND_OTHER = prefs.colorblind ? 0xFFC45A12 : 0xFF8A3B36;
		C_LAND_FIRM = prefs.colorblind ? 0xFFE8D25A : 0xFF9A7A1E;
		C_ACCENT = prefs.accent.color();
	}

	/** Cor de uma aba ativa: a de destaque, se o jogador escolheu uma; senão a própria. */
	public static int tab(int own) {
		return prefs.accent == Accent.DEFAULT ? own : C_ACCENT;
	}

	/** Fundo de botão: escurece a cor nos temas escuros e clareia nos claros (o texto é C_BUTTON_TEXT). */
	public static int shade(int color, double factor) {
		if (!isLight()) {
			return scale(color, factor);
		}
		double k = Math.clamp(factor * 0.75, 0, 1);
		int r = (int) ((color >> 16 & 0xFF) * k + 255 * (1 - k));
		int g = (int) ((color >> 8 & 0xFF) * k + 255 * (1 - k));
		int b = (int) ((color & 0xFF) * k + 255 * (1 - k));
		return 0xFF000000 | r << 16 | g << 8 | b;
	}

	/** Multiplica a cor, sem olhar o tema. */
	public static int scale(int color, double factor) {
		int r = Math.min(255, (int) ((color >> 16 & 0xFF) * factor));
		int g = Math.min(255, (int) ((color >> 8 & 0xFF) * factor));
		int b = Math.min(255, (int) ((color & 0xFF) * factor));
		return 0xFF000000 | r << 16 | g << 8 | b;
	}

	/** Texto centralizado; sem a sombra do jogo nos temas claros, onde ela borra as letras. */
	public static void centered(GuiGraphicsExtractor g, Font font, String text, int x, int y, int color) {
		g.text(font, text, x - font.width(text) / 2, y, color, !isLight());
	}

	/** A mesma cor com outra transparência. */
	public static int alpha(int color, int alpha) {
		return color & 0x00FFFFFF | alpha << 24;
	}

	/**
	 * Cor para fundos sempre escuros (dicas do jogo e painel de contratos): troca a cor do tema claro pela
	 * equivalente do tema escuro.
	 */
	public static int tip(int color) {
		if (!isLight()) {
			return color;
		}
		if (color == C_GREEN) return prefs.colorblind ? 0xFF56B4E9 : Palette.DARK.colors[6];
		if (color == C_RED) return prefs.colorblind ? 0xFFFF7F2A : Palette.DARK.colors[7];
		int[] c = prefs.palette.colors;
		for (int i = 5; i < 15; i++) {
			if (c[i] == color) {
				return Palette.DARK.colors[i];
			}
		}
		return color == C_ACCENT ? prefs.accent.onDark : color;
	}
}
