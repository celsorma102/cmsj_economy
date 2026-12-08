package com.cmsj.client.market;

import com.cmsj.Lang;
import com.cmsj.economy.Economy;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.world.inventory.tooltip.TooltipComponent;

/**
 * Mini gráfico de preço dentro do tooltip de um item do mercado: as últimas 48 horas, com a mínima
 * e a máxima do período. Registrado em {@code ClientTooltipComponentCallback}.
 */
public record PriceChartTooltip(float[] values) implements TooltipComponent {
	private static final int W = 110;
	private static final int H = 30;
	private static final int GREEN = 0xFF4CD07D;
	private static final int RED = 0xFFE5534B;
	private static final int MUTED = 0xFF8B95A5;

	public static final class Client implements ClientTooltipComponent {
		private final float[] v;

		public Client(PriceChartTooltip data) {
			this.v = data.values;
		}

		@Override
		public int getHeight(Font font) {
			return v.length < 2 ? 0 : H + 13;
		}

		@Override
		public int getWidth(Font font) {
			return v.length < 2 ? 0 : W;
		}

		@Override
		public void extractImage(Font font, int x, int y, int w, int h, GuiGraphicsExtractor g) {
			if (v.length < 2) {
				return;
			}
			y += 2;
			float min = Float.MAX_VALUE;
			float max = -Float.MAX_VALUE;
			for (float f : v) {
				min = Math.min(min, f);
				max = Math.max(max, f);
			}
			float lo = min;
			float hi = max;
			float pad = Math.max((max - min) * 0.1f, max * 0.01f);
			min -= pad;
			max += pad;
			float range = Math.max(max - min, 1e-6f);
			int line = v[v.length - 1] >= v[0] ? GREEN : RED;
			int area = (line & 0x00FFFFFF) | 0x30000000;
			g.fill(x, y, x + W, y + H, 0x60000000);
			int prevY = -1;
			for (int px = 0; px < W - 2; px++) {
				double t = (double) px / (W - 3) * (v.length - 1);
				int i = (int) Math.floor(t);
				double frac = t - i;
				double val = i + 1 < v.length ? v[i] * (1 - frac) + v[i + 1] * frac : v[i];
				int py = y + H - 2 - (int) Math.round((val - min) / range * (H - 4));
				int sx = x + 1 + px;
				g.fill(sx, py, sx + 1, y + H - 1, area);
				int a = prevY < 0 ? py : Math.min(prevY, py);
				int b = prevY < 0 ? py : Math.max(prevY, py);
				g.fill(sx, a, sx + 1, b + 1, line);
				prevY = py;
			}
			String range48 = Lang.t("48h: ", "48h: ") + Economy.formatPrice(lo) + " – " + Economy.formatPrice(hi);
			g.text(font, font.plainSubstrByWidth(range48, W), x, y + H + 2, MUTED, false);
		}
	}
}
