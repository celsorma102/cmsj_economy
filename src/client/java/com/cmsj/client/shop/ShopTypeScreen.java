package com.cmsj.client.shop;

import com.cmsj.client.Theme;
import com.cmsj.Lang;
import com.cmsj.market.MarketCategory;
import com.cmsj.network.ShopPayloads;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import java.util.function.Consumer;

import static com.cmsj.client.Theme.*;
import static com.cmsj.client.shop.ShopUi.*;

/** Escolha do tipo de mercadoria ao transformar um baú em loja. */
public class ShopTypeScreen extends Screen {
	private static final int W = 232;
	private static final int H = 158;
	private static final int CELL_H = 34;

	private final ShopPayloads.Candidate candidate;
	private final ShopUi ui;

	public ShopTypeScreen(ShopPayloads.Candidate candidate) {
		super(Component.literal(Lang.t("Tipo da loja", "Shop type")));
		this.candidate = candidate;
		this.ui = new ShopUi(Minecraft.getInstance().font);
	}

	static ItemStack icon(MarketCategory category) {
		return new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(category.icon)));
	}

	/** Grade 3×3 com os tipos. {@code current}: o escolhido agora (aceso), ou null. Devolve a altura. */
	static int grid(ShopUi ui, GuiGraphicsExtractor g, int mx, int my, int x, int y, int w, MarketCategory current,
			Consumer<MarketCategory> pick) {
		var font = Minecraft.getInstance().font;
		int cell = w / 3;
		for (MarketCategory c : MarketCategory.values()) {
			int cx = x + c.ordinal() % 3 * cell;
			int cy = y + c.ordinal() / 3 * CELL_H;
			boolean on = c == current;
			boolean hover = inside(mx, my, cx, cy, cell - 2, CELL_H - 2);
			g.fill(cx, cy, cx + cell - 2, cy + CELL_H - 2, on ? shade(C_BLUE, 0.45) : hover ? C_HOVER : C_PANEL_2);
			g.fill(cx, cy + CELL_H - 3, cx + cell - 2, cy + CELL_H - 2, on ? C_BLUE : C_BORDER);
			g.item(icon(c), cx + (cell - 18) / 2, cy + 3);
			String label = c.label();
			if (font.width(label) <= cell - 4) {
				Theme.centered(g, font, label, cx + (cell - 2) / 2, cy + 21, on || hover ? C_TEXT : C_MUTED);
			} else {
				com.cmsj.client.ScrollText.draw(g, font, label, cell - 6, cx + 2, cy + 21, on || hover ? C_TEXT : C_MUTED, false);
			}
			if (!on) {
				ui.area(cx, cy, cell - 2, CELL_H - 2, () -> pick.accept(c));
			}
		}
		return CELL_H * 3;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) {
		super.extractRenderState(g);
		int left = (width - W) / 2;
		int top = (height - H) / 2;
		ui.beginFrame();
		g.fill(left - 1, top - 1, left + W + 1, top + H + 1, C_BORDER);
		g.fill(left, top, left + W, top + H, C_BG);
		g.text(font, Lang.t("O que esta loja vai vender?", "What will this shop sell?"), left + 8, top + 8, C_ACCENT, false);
		g.text(font, Lang.t("Ela só aceita itens do tipo escolhido.", "It only accepts items of the chosen type."), left + 8, top + 20, C_MUTED, false);
		grid(ui, g, g.mouseX(), g.mouseY(), left + 8, top + 34, W - 14, null, c -> {
			ClientPlayNetworking.send(new ShopPayloads.Create(candidate.pos(), c.ordinal()));
			onClose();
		});
		String foot = candidate.firm() ? Lang.t("Vai ser uma loja da empresa.", "It will be a company shop.")
				: Lang.t("Loja ", "Shop ") + (candidate.used() + 1) + Lang.t(" de ", " of ") + candidate.max();
		g.text(font, foot, left + 8, top + H - 14, C_DISABLED, false);
		ui.endFrame();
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
