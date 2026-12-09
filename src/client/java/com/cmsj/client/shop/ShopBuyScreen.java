package com.cmsj.client.shop;

import com.cmsj.Lang;
import com.cmsj.economy.Economy;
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
import net.minecraft.world.item.ItemStack;

import java.util.List;

import static com.cmsj.client.shop.ShopUi.*;

/** Tela de compra ao clicar no baú-loja de outro jogador: itens à venda, quantidade e "Comprar". */
public class ShopBuyScreen extends Screen {
	private static final int W = 300;
	private static final int H = 186;
	private static final int COLS = 7;
	private static final int CELL = 24;
	private static final int ROWS = 5;

	private ShopPayloads.BuyView view;
	private final ShopUi ui;
	private String selectedId;
	private int quantity = 1;
	private int scroll;
	private boolean pending;
	private int left;
	private int top;

	public ShopBuyScreen(ShopPayloads.BuyView view) {
		super(Component.literal(Lang.t("Loja", "Shop")));
		this.ui = new ShopUi(Minecraft.getInstance().font);
		onView(view);
	}

	/** Chegou uma atualização: abre a tela ou atualiza a aberta. */
	public static void receive(ShopPayloads.BuyView payload) {
		Minecraft client = Minecraft.getInstance();
		if (client.gui.screen() instanceof ShopBuyScreen screen) {
			screen.onView(payload);
		} else if (payload.open()) {
			client.gui.setScreen(new ShopBuyScreen(payload));
		}
	}

	private void onView(ShopPayloads.BuyView payload) {
		this.view = payload;
		this.pending = false;
		if (selected() == null && !payload.rows().isEmpty()) {
			selectedId = id(payload.rows().getFirst().stack());
			quantity = 1;
		}
		ShopPayloads.BuyRow row = selected();
		if (row != null) {
			quantity = Math.clamp(quantity, 1, Math.max(1, row.available()));
		}
	}

	private static String id(ItemStack stack) {
		return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
	}

	private ShopPayloads.BuyRow selected() {
		if (selectedId == null) {
			return null;
		}
		for (ShopPayloads.BuyRow row : view.rows()) {
			if (id(row.stack()).equals(selectedId)) {
				return row;
			}
		}
		return null;
	}

	@Override
	protected void init() {
		left = (width - W) / 2;
		top = (height - H) / 2;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) {
		int mx = g.mouseX();
		int my = g.mouseY();
		super.extractRenderState(g);
		ui.beginFrame();
		draw(g, mx, my);
		ui.endFrame();
	}

	private void draw(GuiGraphicsExtractor g, int mx, int my) {
		g.fill(left - 1, top - 1, left + W + 1, top + H + 1, C_BORDER);
		g.fill(left, top, left + W, top + H, C_BG);

		// Cabeçalho.
		g.text(font, Lang.t("Loja de ", "") + view.ownerName() + Lang.t("", "'s Shop"), left + 8, top + 7, C_GOLD, false);
		String wallet = Lang.t("Seu bolso ", "Your cash ") + Economy.format(view.wallet());
		g.text(font, wallet, left + W - 8 - font.width(wallet), top + 7, C_GREEN, false);

		// Grade de itens.
		int gx = left + 8;
		int gy = top + 22;
		int gw = COLS * CELL + 8;
		int gh = ROWS * CELL + 22;
		g.fill(gx, gy, gx + gw, gy + gh, C_PANEL);
		String sub = view.rows().size() + Lang.t(" itens • margem +", " items • markup +") + view.marginPercent() + "%";
		g.text(font, Lang.t("À venda", "For sale"), gx + 4, gy + 4, C_MUTED, false);
		g.text(font, sub, gx + gw - 4 - font.width(sub), gy + 4, C_DISABLED, false);
		List<ShopPayloads.BuyRow> rows = view.rows();
		if (rows.isEmpty()) {
			g.centeredText(font, Lang.t("Nada à venda agora.", "Nothing for sale right now."), gx + gw / 2, gy + gh / 2, C_DISABLED);
		}
		int totalRows = (rows.size() + COLS - 1) / COLS;
		scroll = Math.clamp(scroll, 0, Math.max(0, totalRows - ROWS));
		int cellsX = gx + 4;
		int cellsY = gy + 16;
		for (int i = scroll * COLS; i < rows.size() && i < (scroll + ROWS) * COLS; i++) {
			ShopPayloads.BuyRow row = rows.get(i);
			int idx = i - scroll * COLS;
			int cx = cellsX + (idx % COLS) * CELL;
			int cy = cellsY + (idx / COLS) * CELL;
			boolean sel = id(row.stack()).equals(selectedId);
			boolean hover = inside(mx, my, cx, cy, CELL - 2, CELL - 2);
			g.fill(cx, cy, cx + CELL - 2, cy + CELL - 2, sel ? C_HOVER : hover ? C_HOVER : C_PANEL_2);
			if (sel) {
				g.fill(cx, cy + CELL - 3, cx + CELL - 2, cy + CELL - 2, C_GOLD);
			}
			g.item(row.stack(), cx + 3, cy + 3);
			g.itemDecorations(font, row.stack(), cx + 3, cy + 3, compact(row.available()));
			final String rid = id(row.stack());

			if (hover) {
				g.setComponentTooltipForNextFrame(font, List.of(
						row.stack().getHoverName().copy().withColor(C_TEXT),
						Component.literal(Economy.formatPrice(row.unit()) + Lang.t(" / un.", " each")).withColor(C_GOLD),
						Component.literal(row.available() + Lang.t(" no baú", " in the chest")).withColor(C_MUTED)), mx, my);
			}
			clickArea(cx, cy, CELL - 2, CELL - 2, () -> {
				if (!rid.equals(selectedId)) {
					selectedId = rid;
					quantity = 1;
				}
			});
		}
		if (totalRows > ROWS) {
			int trackX = gx + gw - 3;
			int trackH = ROWS * CELL - 2;
			int thumbH = Math.max(10, trackH * ROWS / totalRows);
			int thumbY = cellsY + (trackH - thumbH) * scroll / (totalRows - ROWS);
			g.fill(trackX, cellsY, trackX + 2, cellsY + trackH, C_PANEL_2);
			g.fill(trackX, thumbY, trackX + 2, thumbY + thumbH, C_BORDER);
		}

		// Detalhe.
		int dx = gx + gw + 6;
		int dw = left + W - 8 - dx;
		g.fill(dx, gy, dx + dw, gy + gh, C_PANEL);
		ShopPayloads.BuyRow row = selected();
		if (row == null) {
			g.centeredText(font, Lang.t("Escolha um item", "Pick an item"), dx + dw / 2, gy + gh / 2, C_DISABLED);
		} else {
			int x = dx + 5;
			int w = dw - 10;
			int y = gy + 5;
			g.item(row.stack(), x, y);
			com.cmsj.client.ScrollText.draw(g, font, row.stack().getHoverName().getString(), w - 20, x + 20, y, C_TEXT, false);
			g.text(font, row.available() + Lang.t(" no baú", " in chest"), x + 20, y + 9, C_MUTED, false);
			y += 24;
			ui.labelValue(g, x, y, w, Lang.t("Preço un.", "Unit price"), Economy.formatPrice(row.unit()), C_GOLD);
			y += 11;
			ui.labelValue(g, x, y, w, Lang.t("No mercado", "At market"), Economy.formatPrice(row.marketBuy()), C_TEXT);
			y += 10;
			if (row.marketBuy() > 0) {
				double diff = row.unit() / row.marketBuy() - 1.0;
				String d = (diff <= 0 ? "-" : "+") + Math.round(Math.abs(diff) * 100) + "%";
				String label = diff <= 0 ? Lang.t("mais barato", "cheaper") : Lang.t("mais caro", "pricier");
				g.text(font, d + " " + label, x + w - font.width(d + " " + label), y, diff <= 0 ? C_GREEN : C_RED, false);
			}
			y += 14;

			// Quantidade.
			g.text(font, Lang.t("Quantidade", "Quantity"), x, y, C_MUTED, false);
			y += 10;
			int maxQ = Math.max(1, row.available());
			ui.button(g, mx, my, x, y, 14, 13, "-", quantity > 1, C_BLUE, () -> quantity = Math.max(1, quantity - step()));
			g.fill(x + 16, y, x + w - 50, y + 13, C_PANEL_2);
			g.centeredText(font, String.valueOf(quantity), (x + 16 + x + w - 50) / 2, y + 3, C_TEXT);
			ui.button(g, mx, my, x + w - 48, y, 14, 13, "+", quantity < maxQ, C_BLUE, () -> quantity = Math.min(maxQ, quantity + step()));
			ui.button(g, mx, my, x + w - 32, y, 32, 13, Lang.t("Máx", "Max"), quantity < maxQ, C_BLUE, () -> quantity = maxQ);
			y += 18;
			long total = (long) Math.ceil(row.unit() * quantity);
			ui.labelValue(g, x, y, w, Lang.t("Total", "Total"), Economy.format(total), total <= view.wallet() ? C_GOLD : C_RED);

			boolean can = !pending && total <= view.wallet();
			String label = total > view.wallet() ? Lang.t("Falta no bolso", "Not enough cash")
					: Lang.t("Comprar ", "Buy ") + quantity + "×";
			ui.button(g, mx, my, x, gy + gh - 21, w, 16, label, can, C_GREEN, () -> {
				pending = true;
				ClientPlayNetworking.send(new ShopPayloads.Buy(view.pos(), selectedId, quantity));
			});
		}

		// Rodapé: mensagem do servidor ou dica.
		String foot = view.message().isEmpty()
				? Lang.t("Shift: de 10 em 10 • Os itens vão para o inventário", "Shift: steps of 10 • Items go to your inventory")
				: view.message();
		int color = view.kind() == 1 ? C_GREEN : view.kind() == 2 ? C_RED : C_DISABLED;
		com.cmsj.client.ScrollText.draw(g, font, foot, W - 16, left + 8, top + H - 13, color, false);
	}

	private int step() {
		return Minecraft.getInstance().hasShiftDown() ? 10 : 1;
	}

	private void clickArea(int x, int y, int w, int h, Runnable action) {
		ui.area(x, y, w, h, action);
	}


	private static String compact(int n) {
		return n >= 10000 ? n / 1000 + "k" : String.valueOf(n);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && ui.click(event.x(), event.y())) {
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double sx, double sy) {
		scroll -= (int) Math.signum(sy);
		return true;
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
