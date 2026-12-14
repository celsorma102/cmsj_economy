package com.cmsj.client;

import com.cmsj.Lang;
import com.cmsj.client.market.MarketScreen;
import com.cmsj.client.shop.ShopUi;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import static com.cmsj.client.Theme.*;

/** Personalização das telas. Cada clique já vale e fica salvo. */
public class PersonalizeScreen extends Screen {
	private static final int W = 306;
	private static final int H = 236;
	private static final int PAD = 8;

	/** Tela do mercado que abriu esta; continua recebendo os dados do servidor. */
	public final MarketScreen parent;
	private final ShopUi ui;

	public PersonalizeScreen(MarketScreen parent) {
		super(Component.literal(Lang.t("Personalizar telas", "Customize screens")));
		this.parent = parent;
		this.ui = new ShopUi(Minecraft.getInstance().font);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) {
		super.extractRenderState(g);
		int mx = g.mouseX();
		int my = g.mouseY();
		int x = (width - W) / 2;
		int y = Math.max(0, (height - H) / 2);
		int x0 = x + PAD;
		int w = W - PAD * 2;
		Prefs p = prefs();
		ui.beginFrame();
		g.fill(x - 1, y - 1, x + W + 1, y + H + 1, C_BORDER);
		g.fill(x, y, x + W, y + H, C_BG);
		g.text(font, Lang.t("Personalizar telas", "Customize screens"), x0, y + 8, C_ACCENT, false);
		ui.button(g, mx, my, x + W - PAD - 66, y + 5, 66, 13, Lang.t("Restaurar", "Reset"), true, C_RED, Theme::reset);

		// Temas, cada um desenhado com as próprias cores.
		int cw = (w - 8) / 3;
		for (Palette t : Palette.values()) {
			int cx = x0 + t.ordinal() % 3 * (cw + 4);
			int cy = y + 23 + t.ordinal() / 3 * 34;
			boolean on = p.palette == t;
			boolean hover = ShopUi.inside(mx, my, cx, cy, cw, 30);
			g.fill(cx, cy, cx + cw, cy + 30, on ? C_ACCENT : hover ? C_TEXT : t.border());
			g.fill(cx + 1, cy + 1, cx + cw - 1, cy + 29, t.background());
			g.text(font, (on ? "✔ " : "") + t.label(), cx + 5, cy + 5, t.text(), false);
			g.fill(cx + 5, cy + 17, cx + cw - 5, cy + 25, t.panel());
			int sx = cx + 8;
			for (int color : t.samples()) {
				g.fill(sx, cy + 19, sx + 12, cy + 23, color);
				sx += 15;
			}
			ui.area(cx, cy, cw, 30, () -> {
				p.palette = t;
				changed();
			});
		}

		int ry = y + 95;
		g.text(font, Lang.t("Cor de destaque: ", "Accent color: ") + p.accent.label(), x0, ry, C_MUTED, false);
		ry += 11;
		int aw = (w - 6 * 4) / 7;
		for (Accent a : Accent.values()) {
			int cx = x0 + a.ordinal() * (aw + 4);
			boolean on = p.accent == a;
			boolean hover = ShopUi.inside(mx, my, cx, ry, aw, 13);
			g.fill(cx, ry, cx + aw, ry + 13, on ? C_TEXT : hover ? C_MUTED : C_BORDER);
			g.fill(cx + 1, ry + 1, cx + aw - 1, ry + 12, a == Accent.DEFAULT ? C_PANEL_2 : a.color());
			if (a == Accent.DEFAULT) {
				Theme.centered(g, font, Lang.t("Tema", "Theme"), cx + aw / 2, ry + 3, on ? C_TEXT : C_MUTED);
			}
			ui.area(cx, ry, aw, 13, () -> {
				p.accent = a;
				changed();
			});
		}

		ry += 18;
		g.text(font, Lang.t("Alta e queda", "Up and down"), x0, ry, C_MUTED, false);
		String sample = "▲ 5%  ▼ 5%";
		int upW = font.width("▲ 5%  ");
		int sampleX = x0 + w - font.width(sample);
		g.text(font, "▲ 5%", sampleX, ry, C_GREEN, false);
		g.text(font, "▼ 5%", sampleX + upW, ry, C_RED, false);
		ry += 11;
		options(g, mx, my, x0, ry, w, p.colorblind ? 1 : 0, i -> p.colorblind = i == 1,
				Lang.t("Verde e vermelho", "Green and red"), Lang.t("Azul e laranja (daltônicos)", "Blue and orange (colorblind)"));

		ry += 18;
		g.text(font, Lang.t("Ao abrir o mercado, mostrar", "When opening the market, show"), x0, ry, C_MUTED, false);
		ry += 11;
		options(g, mx, my, x0, ry, w, p.start.ordinal(), i -> p.start = Start.values()[i],
				Lang.t("Mercado", "Market"), Lang.t("Empresa", "Company"), Lang.t("Lojas", "Shops"), Lang.t("Última aba", "Last tab"));

		ry += 18;
		g.text(font, Lang.t("Contratos na tela do jogo", "Contracts on the game screen"), x0, ry, C_MUTED, false);
		ry += 11;
		options(g, mx, my, x0, ry, w, p.hud.ordinal(), i -> p.hud = Hud.values()[i],
				"↑ " + Lang.t("Esq.", "Left"), "↑ " + Lang.t("Dir.", "Right"), "↓ " + Lang.t("Esq.", "Left"),
				"↓ " + Lang.t("Dir.", "Right"), Lang.t("Esconder", "Hide"));

		ui.button(g, mx, my, x0, y + H - 20, w, 14, Lang.t("Voltar ao mercado", "Back to the market"), true, C_GREEN, this::onClose);
		ui.endFrame();
	}

	private void options(GuiGraphicsExtractor g, int mx, int my, int x, int y, int w, int current,
			java.util.function.IntConsumer pick, String... labels) {
		int bw = (w - (labels.length - 1) * 3) / labels.length;
		for (int i = 0; i < labels.length; i++) {
			int index = i;
			ui.segment(g, mx, my, x + i * (bw + 3), y, bw, 13, labels[i], i == current, () -> {
				pick.accept(index);
				changed();
			});
		}
	}

	@Override
	public void onClose() {
		Minecraft.getInstance().gui.setScreen(parent);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		return event.button() == InputConstants.MOUSE_BUTTON_LEFT && ui.click(event.x(), event.y()) || super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (Minecraft.getInstance().options.keyInventory.matches(event)) {
			onClose();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
