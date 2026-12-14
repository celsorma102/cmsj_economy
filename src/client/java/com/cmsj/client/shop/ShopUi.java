package com.cmsj.client.shop;

import com.cmsj.client.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;

import java.util.ArrayList;
import java.util.List;

import static com.cmsj.client.Theme.*;

/** Cores e botões desenhados à mão das telas da loja (mesmo visual do mercado). */
public final class ShopUi {

	record Hotspot(int x, int y, int w, int h, Runnable action) {
		boolean contains(double mx, double my) {
			return mx >= x && mx < x + w && my >= y && my < y + h;
		}
	}

	private final Font font;
	/** Áreas clicáveis do quadro sendo desenhado; viram as "valendo" no fim do quadro. */
	private List<Hotspot> building = new ArrayList<>();
	private volatile List<Hotspot> hotspots = List.of();

	public ShopUi(Font font) {
		this.font = font;
	}

	public void beginFrame() {
		building = new ArrayList<>();
	}

	public void endFrame() {
		hotspots = building;
	}

	/** Executa o botão sob o mouse, se houver. */
	public boolean click(double mx, double my) {
		List<Hotspot> current = hotspots;
		for (int i = current.size() - 1; i >= 0; i--) {
			if (current.get(i).contains(mx, my)) {
				Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK));
				current.get(i).action().run();
				return true;
			}
		}
		return false;
	}

	public void button(GuiGraphicsExtractor g, int mx, int my, int x, int y, int w, int h, String label, boolean enabled,
			int accent, Runnable action) {
		boolean hover = enabled && mx >= x && mx < x + w && my >= y && my < y + h;
		g.fill(x, y, x + w, y + h, !enabled ? C_PANEL_2 : shade(accent, hover ? 0.62 : 0.42));
		if (enabled) {
			g.fill(x, y + h - 1, x + w, y + h, accent);
		}
		Theme.centered(g, font, label, x + w / 2, y + (h - 8) / 2, enabled ? C_BUTTON_TEXT : C_DISABLED);
		if (enabled) {
			building.add(new Hotspot(x, y, w, h, action));
		}
	}

	/** Área clicável sem desenho (ex.: células de uma grade). */
	public void area(int x, int y, int w, int h, Runnable action) {
		building.add(new Hotspot(x, y, w, h, action));
	}

	/** Botão de um grupo (ex.: margens): o escolhido fica aceso. */
	public void segment(GuiGraphicsExtractor g, int mx, int my, int x, int y, int w, int h, String label, boolean on,
			Runnable action) {
		boolean hover = mx >= x && mx < x + w && my >= y && my < y + h;
		g.fill(x, y, x + w, y + h, on ? shade(tab(C_BLUE), 0.45) : hover ? C_HOVER : C_PANEL_2);
		g.fill(x, y + h - 1, x + w, y + h, on ? tab(C_BLUE) : C_BORDER);
		Theme.centered(g, font, label, x + w / 2, y + (h - 8) / 2, on ? C_TEXT : C_MUTED);
		if (!on) {
			building.add(new Hotspot(x, y, w, h, action));
		}
	}

	/** Etiqueta pequena com fundo (ex.: "Vila +1"). Devolve a largura. */
	public int chip(GuiGraphicsExtractor g, int x, int y, String label, int color) {
		int w = font.width(label) + 6;
		g.fill(x, y, x + w, y + 10, C_PANEL_2);
		g.text(font, label, x + 3, y + 1, color, false);
		return w;
	}

	public void labelValue(GuiGraphicsExtractor g, int x, int y, int w, String label, String value, int color) {
		g.text(font, label, x, y, C_MUTED, false);
		g.text(font, value, x + w - font.width(value), y, color, false);
	}

	public static boolean inside(double mx, double my, int x, int y, int w, int h) {
		return mx >= x && mx < x + w && my >= y && my < y + h;
	}
}
