package com.cmsj.client.market;

import com.cmsj.Lang;
import com.cmsj.market.MarketEngine;
import com.cmsj.network.MarketPayloads.ContractRow;
import net.minecraft.client.DeltaTracker;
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

	public static void extract(GuiGraphicsExtractor g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		List<ContractRow> rows = active;
		if (rows.isEmpty() || mc.player == null || mc.gui.screen() instanceof MarketScreen) {
			return;
		}
		Font font = mc.font;
		int x = 4;
		int y = 4;
		int shown = Math.min(rows.size(), MAX_ROWS);
		g.fill(x - 2, y - 2, x + WIDTH, y + 10 + shown * ROW_H, 0x90000000);
		g.text(font, Lang.tr("Contratos"), x + 2, y, 0xFFE8B23A, true);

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
			g.text(font, name, x + 19, ry, 0xFFE6E9EF, true);

			String hours = row.hoursLeft() + "h";
			int hoursColor = row.hoursLeft() <= 6 ? 0xFFE5534B : 0xFF8B95A5;
			g.text(font, hours, x + WIDTH - 4 - font.width(hours), ry, hoursColor, true);

			String detail = ready ? progress + Lang.tr("  ✔ pronto para entregar") : progress + "  (+" + owned + Lang.tr(" no inventário)");
			com.cmsj.client.ScrollText.draw(g, font, detail, WIDTH - 22, x + 19, ry + 9, ready ? 0xFF4CD07D : 0xFF8B95A5, true);
		}
		if (rows.size() > MAX_ROWS) {
			g.text(font, "+" + (rows.size() - MAX_ROWS) + Lang.tr(" contratos"), x + 2, y + 11 + shown * ROW_H, 0xFF8B95A5, true);
		}
	}

	static ItemStack stackOf(String id) {
		Identifier key = Identifier.tryParse(id);
		return key == null ? ItemStack.EMPTY : new ItemStack(BuiltInRegistries.ITEM.getValue(key));
	}
}
