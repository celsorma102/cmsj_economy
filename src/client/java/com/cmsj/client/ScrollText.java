package com.cmsj.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Texto de uma linha que não cabe no espaço: em vez de cortar, ele para um instante, desliza para a
 * esquerda até mostrar o fim, para de novo e volta ao começo. Quem cabe é desenhado normalmente.
 */
public final class ScrollText {
	/** Pixels por segundo. */
	private static final double SPEED = 28.0;
	/** Pausa no começo e no fim, em milissegundos. */
	private static final long PAUSE = 1500;

	private ScrollText() {
	}

	public static void draw(GuiGraphicsExtractor g, Font font, String text, int maxW, int x, int y, int color, boolean shadow) {
		if (text == null || text.isEmpty() || maxW <= 0) {
			return;
		}
		int width = font.width(text);
		if (width <= maxW) {
			g.text(font, text, x, y, color, shadow);
			return;
		}
		int overflow = width - maxW;
		long scrollMs = (long) (overflow / SPEED * 1000);
		long cycle = PAUSE + scrollMs + PAUSE;
		long t = System.currentTimeMillis() % cycle;
		int offset;
		if (t < PAUSE) {
			offset = 0;
		} else if (t < PAUSE + scrollMs) {
			offset = (int) ((t - PAUSE) / 1000.0 * SPEED);
		} else {
			offset = overflow;
		}
		g.enableScissor(x, y - 1, x + maxW, y + font.lineHeight + 1);
		g.text(font, text, x - Math.min(offset, overflow), y, color, shadow);
		g.disableScissor();
	}
}
