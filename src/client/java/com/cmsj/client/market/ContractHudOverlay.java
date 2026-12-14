package com.cmsj.client.market;

import com.cmsj.Lang;
import com.cmsj.client.Theme;
import com.cmsj.market.MarketEngine;
import com.cmsj.network.MarketPayloads.ContractRow;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * Lista dos contratos ativos no canto superior esquerdo da tela, com o progresso contando o que já
 * foi entregue e o que está no inventário.
 */
public final class ContractHudOverlay {
	private static final int MAX_ROWS = 4;
	private static final int ROW_H = 18;
	private static final int WIDTH = 150;

	/** Contratos ativos, atualizados pelo servidor. */
	private static volatile List<ContractRow> active = List.of();

	private ContractHudOverlay() {
	}

	public static void update(List<ContractRow> rows) {
		active = List.copyOf(rows);
	}

	public static List<ContractRow> active() {
		return active;
	}

	public static void extract(GuiGraphicsExtractor g) {
		Minecraft mc = Minecraft.getInstance();
		List<ContractRow> rows = active;
		if (rows.isEmpty() || mc.player == null || mc.gui.screen() instanceof MarketScreen
				|| mc.gui.screen() instanceof com.cmsj.client.PersonalizeScreen || Theme.prefs().hud == Theme.Hud.HIDDEN) {
			return;
		}
		Font font = mc.font;
		int shown = Math.min(rows.size(), MAX_ROWS);
		Theme.Hud hud = Theme.prefs().hud;
		boolean right = hud == Theme.Hud.TOP_RIGHT || hud == Theme.Hud.BOTTOM_RIGHT;
		boolean bottom = hud == Theme.Hud.BOTTOM_LEFT || hud == Theme.Hud.BOTTOM_RIGHT;
		int x = right ? g.guiWidth() - WIDTH - 2 : 4;
		int y = bottom ? g.guiHeight() - 14 - shown * ROW_H - (rows.size() > MAX_ROWS ? 11 : 0) : 4;
		if (right && !bottom && !mc.player.getActiveEffects().isEmpty()) {
			y += 52; // embaixo das duas fileiras de ícones de poção
		}
		g.fill(x - 2, y - 2, x + WIDTH, y + 10 + shown * ROW_H, 0x90000000);
		g.text(font, Lang.tr("Contratos"), x + 2, y, Theme.tip(Theme.C_ACCENT), true);

		for (int i = 0; i < shown; i++) {
			ContractRow row = rows.get(i);
			int ry = y + 11 + i * ROW_H;
			ItemStack stack = stackOf(row.itemId());
			g.item(stack, x, ry);

			int owned = MarketEngine.countSellable(mc.player.getInventory(), stack.getItem());
			int remaining = Math.max(0, row.quantity() - row.delivered());
			boolean ready = owned >= remaining;
			String progress = row.delivered() + "/" + row.quantity();
			String name = font.plainSubstrByWidth(stack.getHoverName().getString(), WIDTH - 60);
			g.text(font, name, x + 19, ry, Theme.tip(Theme.C_TEXT), true);

			String hours = row.hoursLeft() + "h";
			int hoursColor = row.hoursLeft() <= 6 ? Theme.tip(Theme.C_RED) : Theme.tip(Theme.C_MUTED);
			g.text(font, hours, x + WIDTH - 4 - font.width(hours), ry, hoursColor, true);

			String detail = ready ? progress + Lang.tr("  ✔ pronto para entregar") : progress + "  (+" + owned + Lang.tr(" no inventário)");
			com.cmsj.client.ScrollText.draw(g, font, detail, WIDTH - 22, x + 19, ry + 9, ready ? Theme.tip(Theme.C_GREEN) : Theme.tip(Theme.C_MUTED), true);
		}
		if (rows.size() > MAX_ROWS) {
			g.text(font, "+" + (rows.size() - MAX_ROWS) + Lang.tr(" contratos"), x + 2, y + 11 + shown * ROW_H, Theme.tip(Theme.C_MUTED), true);
		}
	}

	static ItemStack stackOf(String id) {
		Identifier key = Identifier.tryParse(id);
		return key == null ? ItemStack.EMPTY : new ItemStack(BuiltInRegistries.ITEM.getValue(key));
	}
}
