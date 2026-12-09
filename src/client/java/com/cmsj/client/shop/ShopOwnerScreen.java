package com.cmsj.client.shop;

import com.cmsj.Lang;
import com.cmsj.career.CareerLevels;
import com.cmsj.career.ShopService;
import com.cmsj.economy.Economy;
import com.cmsj.network.ShopPayloads;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.resources.Identifier;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.cmsj.client.shop.ShopUi.*;

/**
 * Tela do dono ao clicar no próprio baú-loja: à direita os slots do baú e o inventário (como um baú
 * comum, para repor estoque); à esquerda o painel da loja (vendas, clientes, margem e opções).
 */
public class ShopOwnerScreen extends AbstractContainerScreen<ChestMenu> {
	private static final Identifier CHEST_BG = Identifier.withDefaultNamespace("textures/gui/container/generic_54.png");
	/** Último painel recebido do servidor (chega logo antes da tela abrir e depois de cada mudança). */
	static ShopPayloads.Panel panel;
	private static Map<String, ShopPayloads.PriceRow> prices = Map.of();

	private static final int PW = 184;
	/** Cor de cada margem (0%, +10%, +25%, +50%) na marquinha dos itens. */
	private static final int[] MARGIN_COLORS = {C_BLUE, C_GREEN, C_GOLD, C_PURPLE};
	private static final int PH = 184;
	private static final int GAP = 4;

	private final ShopUi ui;
	private int px;
	private int py;
	private long closeArmedUntil;

	public ShopOwnerScreen(ChestMenu menu, Inventory inventory, Component title) {
		super(menu, inventory, title, 176, 114 + menu.getRowCount() * 18);
		this.inventoryLabelY = imageHeight - 94;
		this.ui = new ShopUi(net.minecraft.client.Minecraft.getInstance().font);
	}

	public static void onPanel(ShopPayloads.Panel payload) {
		panel = payload;
		Map<String, ShopPayloads.PriceRow> map = new HashMap<>();
		payload.prices().forEach(p -> map.put(p.itemId(), p));
		prices = map;
	}

	@Override
	protected void init() {
		super.init();
		leftPos += (PW + GAP) / 2;
		px = leftPos - PW - GAP;
		py = topPos + (imageHeight - PH) / 2;
		updateScreenPositions(); // os slots (widgets no 26.4) acompanham o baú deslocado
	}

	/** Slots com tooltip próprio: preço, margem e aviso de item que o mercado não compra. */
	@Override
	protected void updateSlotWidgets() {
		Minecraft mc = Minecraft.getInstance();
		SlotWidget.TooltipProvider tooltips = new SlotWidget.TooltipProvider.WithDefaultFilledSlot(mc) {
			@Override
			public Tooltip forFilledSlot(Slot slot, ItemStack stack) {
				if (!isShopSlot(slot)) {
					return super.forFilledSlot(slot, stack);
				}
				List<Component> lines = new ArrayList<>(Screen.getTooltipFromItem(mc, stack));
				addShopLines(lines, stack);
				return Tooltip.createForItem(lines, stack);
			}
		};
		List<SlotWidget> widgets = new ArrayList<>();
		for (Slot slot : menu.slots) {
			widgets.add(new SlotWidget(slot, mc, imageWidth, leftPos, topPos, tooltips));
		}
		setSlotWidgets(widgets);
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g) {
		int mx = g.mouseX();
		int my = g.mouseY();
		super.extractBackground(g);
		// Fundo de baú desenhado aqui (o da tela de baú comum fica sempre no centro e não acompanharia o painel).
		int rows = menu.getRowCount();
		g.blit(GuiPipeline.TEXTURED, CHEST_BG, leftPos, topPos, 0, 0, imageWidth, rows * 18 + 17, 256, 256);
		g.blit(GuiPipeline.TEXTURED, CHEST_BG, leftPos, topPos + rows * 18 + 17, 0, 126, imageWidth, 96, 256, 256);
		// Fundo vermelho atrás dos itens que o mercado não compra.
		for (Slot slot : menu.slots) {
			if (isShopSlot(slot) && slot.hasItem() && !ShopService.sellable(slot.getItem())) {
				int sx = leftPos + slot.x;
				int sy = topPos + slot.y;
				g.fill(sx, sy, sx + 16, sy + 16, 0x90E5534B);
			}
		}
		ui.beginFrame();
		drawPanel(g, mx, my);
		ui.endFrame();
	}

	private void drawPanel(GuiGraphicsExtractor g, int mx, int my) {
		g.fill(px - 1, py - 1, px + PW + 1, py + PH + 1, C_BORDER);
		g.fill(px, py, px + PW, py + PH, C_BG);
		ShopPayloads.Panel p = panel;
		if (p == null) {
			g.centeredText(font, Lang.t("Carregando…", "Loading…"), px + PW / 2, py + PH / 2, C_MUTED);
			return;
		}
		int x = px + 6;
		int w = PW - 12;
		int y = py + 6;

		// Título e status.
		String shopTitle = Lang.t("Loja ", "Shop ") + p.index();
		g.text(font, shopTitle, x, y, C_GOLD, false);
		String status = p.status() == 0 ? "● " + Lang.t("Aberta", "Open") : "● " + Lang.t("Sem estoque", "Out of stock");
		g.text(font, status, x + w - font.width(status), y, p.status() == 0 ? C_GREEN : C_GOLD, false);
		if (!p.firmName().isEmpty()) {
			// Loja de empresa: nome dela no título; a renda vai para o caixa.
			int fx = x + font.width(shopTitle) + 6;
			int fw = x + w - font.width(status) - 6 - fx;
			com.cmsj.client.ScrollText.draw(g, font, "⌂ " + p.firmName(), fw, fx, y, C_TEXT, false);
			if (inside(mx, my, fx, y, fw, 9)) {
				com.cmsj.market.MarketCategory spec = firmSpecialty(p.specialty());
				var firmSettings = com.cmsj.data.EconomySettings.firms();
				g.setComponentTooltipForNextFrame(font, List.of(
						Component.literal(p.firmName()).withColor(C_GOLD),
						Component.literal(Lang.t("Loja da empresa: a renda vai para o caixa dela.",
								"Company shop: its income goes to the company cash.")).withColor(C_MUTED),
						Component.literal(Lang.t("Especialidade: ", "Specialty: ") + spec.label() + " +"
								+ Math.round(firmSettings.specialtyBonus() * 100) + "%").withColor(C_GREEN),
						Component.literal(Lang.t("Esses produtos saem 2x mais.", "These products sell 2x as often.")).withColor(C_MUTED),
						Component.literal(p.subSpecialty().isEmpty() ? Lang.t("Sem sub-área.", "No sub-area.")
								: Lang.t("Sub-área: ", "Sub-area: ") + firmSpecialty(p.subSpecialty()).label() + " +"
										+ Math.round(firmSettings.subSpecialtyBonus() * 100) + "%").withColor(C_BLUE)),
						mx, my);
			}
		}
		y += 11;
		String dim = p.dimension().replace("minecraft:", "");
		String where = p.pos().getX() + " " + p.pos().getY() + " " + p.pos().getZ()
				+ (dim.equals("overworld") ? "" : " • " + dim) + " • " + p.index() + "/" + p.count();
		com.cmsj.client.ScrollText.draw(g, font, where, w, x, y, C_DISABLED, false);
		y += 13;

		// Números.
		int tw = (w - 4) / 3;
		tile(g, x, y, tw,Lang.t("Últ. hora", "Last hr"), "+" + Economy.format(p.lastRevenue()));
		tile(g, x + tw + 2, y, tw, Lang.t("Hoje", "Today"), "+" + Economy.format(p.today()));
		tile(g, x + 2 * (tw + 2), y, w - 2 * (tw + 2), Lang.t("Total", "Total"), Economy.format(p.total()));
		y += 23;

		// Gráfico das últimas 24 horas.
		int ch = 24;
		g.fill(x, y, x + w, y + ch, C_PANEL_2);
		g.text(font, Lang.t("Vendas 24h", "Sales 24h"), x + 3, y + 2, C_DISABLED, false);
		if (p.history().stream().noneMatch(v -> v > 0)) {
			String none = Lang.t("sem vendas ainda", "no sales yet");
			g.text(font, none, x + w - 3 - font.width(none), y + 2, C_DISABLED, false);
		}
		List<Long> hist = p.history();
		long max = 1;
		for (long v : hist) {
			max = Math.max(max, v);
		}
		int bars = 24;
		int bw = (w - 4) / bars;
		int bx0 = x + 2 + (w - 4 - bw * bars) / 2;
		for (int i = 0; i < bars; i++) {
			int idx = hist.size() - bars + i;
			long v = idx >= 0 ? hist.get(idx) : 0;
			int bh = v <= 0 ? 1 : Math.max(2, (int) ((ch - 12) * v / max));
			g.fill(bx0 + i * bw, y + ch - 2 - bh, bx0 + i * bw + bw - 1, y + ch - 2, v > 0 ? C_GOLD : C_BORDER);
		}
		if (inside(mx, my, x, y, w, ch) && !hist.isEmpty()) {
			int i = Math.clamp((mx - bx0) / Math.max(1, bw), 0, bars - 1);
			int idx = hist.size() - bars + i;
			long v = idx >= 0 ? hist.get(idx) : 0;
			int ago = bars - i;
			g.setTooltipForNextFrame(font, Component.literal(Lang.t("Há " + ago + "h: ", ago + "h ago: ") + Economy.format(v)), mx, my);
		}
		y += ch + 5;

		// Clientes por hora.
		int customers = p.customers();
		g.text(font, Lang.t("Clientes por hora", "Customers per hour"), x, y, C_MUTED, false);
		String cText = "≈" + customers + " (" + customers + "–" + (customers + 1) + ")";
		g.text(font, cText, x + w - font.width(cText), y, C_TEXT, false);
		y += 11;
		int cx = x;
		List<String[]> chips = new ArrayList<>();
		chips.add(new String[] {Lang.t("Base ", "Base ") + p.base(), "text"});
		chips.add(new String[] {Lang.t("Nível +", "Level +") + p.levelBonus(), p.levelBonus() > 0 ? "blue" : "dis"});
		chips.add(new String[] {Lang.t("Vila +", "Village +") + p.village(), p.village() > 0 ? "green" : "dis"});
		chips.add(new String[] {Lang.t("Caixa +", "ATM +") + p.caixa(), p.caixa() > 0 ? "green" : "dis"});
		chips.add(new String[] {Lang.t("Fregueses +", "Regulars +") + p.loyaltyBonus(), p.loyaltyBonus() > 0 ? "purple" : "dis"});
		if (!p.firmName().isEmpty()) {
			chips.add(new String[] {Lang.t("Empresa +", "Company +") + p.firmBonus(), p.firmBonus() > 0 ? "gold" : "dis"});
		}
		int chipY = y;
		int chipsTop = y;
		for (String[] chip : chips) {
			int cw = font.width(chip[0]) + 6;
			if (cx + cw > x + w) {
				cx = x;
				chipY += 12;
			}
			int color = switch (chip[1]) {
				case "blue" -> C_BLUE;
				case "green" -> C_GREEN;
				case "purple" -> C_PURPLE;
				case "gold" -> C_GOLD;
				case "dis" -> C_DISABLED;
				default -> C_TEXT;
			};
			cx += ui.chip(g, cx, chipY, chip[0], color) + 3;
		}
		if (inside(mx, my, x, chipsTop, w, chipY + 10 - chipsTop)) {
			g.setComponentTooltipForNextFrame(font, List.of(
					Component.literal(Lang.t("De onde vêm os clientes", "Where customers come from")).withColor(C_GOLD),
					Component.literal(Lang.t("Base: 2 por hora, mais 0 ou 1 de sorte.", "Base: 2 per hour, plus 0 or 1 by luck.")).withColor(C_MUTED),
					Component.literal(Lang.t("Nível: cresce com o nível da carreira.", "Level: grows with your career level.")).withColor(C_MUTED),
					Component.literal(Lang.t("Vila: sino de vila a até 48 blocos.", "Village: a village bell within 48 blocks.")).withColor(C_MUTED),
					Component.literal(Lang.t("Caixa: um Caixa a até 8 blocos.", "ATM: a Cash Machine within 8 blocks.")).withColor(C_MUTED),
					Component.literal(Lang.t("Fregueses: +1 com 35% de fidelidade, +2 com 75%.", "Regulars: +1 at 35% loyalty, +2 at 75%.")).withColor(C_MUTED),
					Component.literal(Lang.t("Empresa: loja vinculada a uma empresa.", "Company: shop linked to a company.")).withColor(C_MUTED)),
					mx, my);
		}
		y = chipY + 14;

		// Fidelidade.
		String loyal = Lang.t("Fidelidade ", "Loyalty ") + p.loyalty() + "%";
		g.text(font, loyal, x, y, C_MUTED, false);
		int barX = x + font.width(loyal) + 6;
		g.fill(barX, y + 2, x + w, y + 6, C_PANEL_2);
		g.fill(barX, y + 2, barX + (x + w - barX) * Math.clamp(p.loyalty(), 0, 100) / 100, y + 6, C_PURPLE);
		if (inside(mx, my, x, y, w, 9)) {
			g.setComponentTooltipForNextFrame(font, List.of(
					Component.literal(Lang.t("Fidelidade dos fregueses", "Customer loyalty")).withColor(C_PURPLE),
					Component.literal(Lang.t("+3% a cada hora em que a loja vende,", "+3% each hour the shop sells,")).withColor(C_MUTED),
					Component.literal(Lang.t("-8% a cada hora sem estoque.", "-8% each hour without stock.")).withColor(C_MUTED)), mx, my);
		}
		y += 13;

		// Margem.
		int[] margins = CareerLevels.SHOP_MARGINS;
		int chance = (int) Math.round(Math.exp(-2.5 * margins[Math.clamp(p.margin(), 0, margins.length - 1)] / 100.0) * 100);
		g.text(font, Lang.t("Margem padrão", "Default markup"), x, y, C_MUTED, false);
		String buyers = chance + Lang.t("% compram", "% buy");
		g.text(font, buyers, x + w - font.width(buyers), y, C_DISABLED, false);
		y += 10;
		int sw = w / margins.length;
		for (int i = 0; i < margins.length; i++) {
			final int idx = i;
			ui.segment(g, mx, my, x + i * sw, y, i == margins.length - 1 ? w - i * sw : sw - 1, 12,
					(margins[i] == 0 ? "0" : "+" + margins[i]) + "%", p.margin() == i,
					() -> send(ShopPayloads.OP_MARGIN, idx));
		}
		y += 16;

		// Opções.
		int closeW = Math.max(font.width(Lang.t("Fechar loja", "Close shop")), font.width(Lang.t("Confirmar", "Confirm"))) + 10;
		ui.button(g, mx, my, x, y, w - closeW - 3, 13,
				(p.sellToPlayers() ? "✔ " : "✖ ") + Lang.t("Jogadores", "Players"), true,
				p.sellToPlayers() ? C_GREEN : C_DISABLED, () -> send(ShopPayloads.OP_TOGGLE_PLAYERS, 0));
		if (inside(mx, my, x, y, w - closeW - 3, 13)) {
			g.setComponentTooltipForNextFrame(font, List.of(
					Component.literal(Lang.t("Venda a outros jogadores", "Selling to other players")).withColor(C_GREEN),
					Component.literal(Lang.t("Ligado: quem clica no baú vê seus itens e compra", "On: whoever clicks the chest sees your items")).withColor(C_MUTED),
					Component.literal(Lang.t("pelo mesmo preço dos clientes.", "and buys at the customers' price.")).withColor(C_MUTED),
					Component.literal(Lang.t("Desligado: só clientes NPC.", "Off: NPC customers only.")).withColor(C_MUTED),
					Component.literal(Lang.t("O baú fica trancado: só você abre e quebra.", "The chest stays locked: only you open and break it.")).withColor(C_GREEN)), mx, my);
		}
		boolean armed = System.currentTimeMillis() < closeArmedUntil;
		ui.button(g, mx, my, x + w - closeW, y, closeW, 13, armed ? Lang.t("Confirmar", "Confirm") : Lang.t("Fechar loja", "Close shop"),
				true, C_RED, () -> {
					if (System.currentTimeMillis() < closeArmedUntil) {
						send(ShopPayloads.OP_CLOSE, 0);
					} else {
						closeArmedUntil = System.currentTimeMillis() + 3000;
					}
				});
		y += 17;
		// Ranking semanal de lojistas.
		String rank = p.weekRank() > 0
				? Lang.t("Semana: ", "Week: ") + p.weekRank() + "º/" + p.weekCount() + " • +" + Economy.format(p.weekRevenue())
				: Lang.t("Semana: sem vendas ainda", "Week: no sales yet");
		String left = p.weekHoursLeft() / 24 + "d " + p.weekHoursLeft() % 24 + "h";
		com.cmsj.client.ScrollText.draw(g, font, rank, w - font.width(left) - 4, x, y, p.weekRank() >= 1 && p.weekRank() <= 3 ? C_GOLD : C_TEXT, false);
		g.text(font, left, x + w - font.width(left), y, C_DISABLED, false);
		if (inside(mx, my, x, y - 1, w, 10)) {
			List<Component> lines = new ArrayList<>();
			lines.add(Component.literal(Lang.t("Ranking de lojistas da semana", "Weekly shopkeeper ranking")).withColor(C_GOLD));
			for (int i = 0; i < p.topNames().size(); i++) {
				lines.add(Component.literal((i + 1) + "º " + p.topNames().get(i) + "  " + Economy.format(p.topValues().get(i)))
						.withColor(i + 1 == p.weekRank() ? C_GOLD : C_TEXT));
			}
			if (p.topNames().isEmpty()) {
				lines.add(Component.literal(Lang.t("Ninguém vendeu ainda nesta semana.", "Nobody has sold yet this week.")).withColor(C_MUTED));
			}
			List<Long> prizes = com.cmsj.data.EconomySettings.shops().rankingPrizes();
			StringBuilder prizeText = new StringBuilder(Lang.t("Prêmios:", "Prizes:"));
			for (int i = 0; i < prizes.size(); i++) {
				prizeText.append(i == 0 ? " " : " • ").append(i + 1).append(Lang.t("º ", " ")).append(Economy.format(prizes.get(i)));
			}
			if (!prizes.isEmpty()) {
				lines.add(Component.literal(prizeText.toString()).withColor(C_GREEN));
			}
			lines.add(Component.literal(Lang.t("Fecha em " + left + ". Veja tudo com /lojas", "Ends in " + left + ". See it all with /shops")).withColor(C_MUTED));
			g.setComponentTooltipForNextFrame(font, lines, mx, my);
		}
	}

	private void tile(GuiGraphicsExtractor g, int x, int y, int w, String label, String value) {
		g.fill(x, y, x + w, y + 20, C_PANEL_2);
		com.cmsj.client.ScrollText.draw(g, font, label, w - 4, x + 3, y + 2, C_DISABLED, false);
		com.cmsj.client.ScrollText.draw(g, font, value, w - 4, x + 3, y + 11, C_GOLD, false);
	}

	private void send(int op, int value) {
		if (panel != null) {
			ClientPlayNetworking.send(new ShopPayloads.Command(panel.shopId(), op, value));
		}
	}

	private boolean isShopSlot(Slot slot) {
		return slot.index < menu.getRowCount() * 9;
	}

	/** Marquinha no canto dos itens com margem própria (a cor diz qual). */
	@Override
	protected void extractSlots(GuiGraphicsExtractor g) {
		super.extractSlots(g);
		for (Slot slot : menu.slots) {
			if (!isShopSlot(slot) || !slot.hasItem()) {
				continue;
			}
			ShopPayloads.PriceRow row = prices.get(BuiltInRegistries.ITEM.getKey(slot.getItem().getItem()).toString());
			if (row != null && row.itemMargin() >= 0) {
				int sx = leftPos + slot.x;
				int sy = topPos + slot.y;
				int color = MARGIN_COLORS[Math.clamp(row.itemMargin(), 0, MARGIN_COLORS.length - 1)];
				g.fill(sx - 1, sy - 1, sx + 4, sy + 4, 0xFF000000);
				g.fill(sx, sy, sx + 3, sy + 3, color);
			}
		}
	}

	private void addShopLines(List<Component> lines, ItemStack stack) {
		if (!ShopService.sellable(stack)) {
			lines.add(Component.literal(Lang.t("Não vende: o mercado não compra esse item", "Won't sell: the market doesn't buy this"))
					.withColor(C_RED));
			return;
		}
		ShopPayloads.PriceRow row = prices.get(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
		if (row != null) {
			lines.add(Component.literal(Lang.t("Cliente paga ", "Customers pay ") + Economy.formatPrice(row.unit())
					+ Lang.t(" / un.", " each")).withColor(C_GOLD));
			lines.add(Component.literal(Lang.t("Mercado: compra ", "Market: buy ") + Economy.formatPrice(row.marketBuy())
					+ Lang.t(" • venda ", " • sell ") + Economy.formatPrice(row.marketSell())).withColor(C_MUTED));
			var rules = com.cmsj.data.EconomySettings.shops();
			double budget = rules.customerBudget();
			if (row.unit() > budget) {
				long every = Math.max(2, Math.round(row.unit() / budget));
				lines.add(Component.literal(Lang.t("Item caro: ~1 cliente em " + every + " leva 1",
						"Pricey item: ~1 customer in " + every + " buys 1")).withColor(C_MUTED));
			} else {
				int typical = (int) Math.clamp(Math.floor(budget / Math.max(row.unit(), 0.01)), 1, row.cap());
				lines.add(Component.literal(Lang.t("Cliente leva ~" + typical + " (até " + row.cap() + ")",
						"Customers take ~" + typical + " (up to " + row.cap() + ")")).withColor(C_MUTED));
			}
			lines.add(Component.literal(Lang.t("Loja vende até " + rules.maxItemsPerHour() + " itens/h",
					"Shop sells up to " + rules.maxItemsPerHour() + " items/h")).withColor(C_DISABLED));
			int[] margins = CareerLevels.SHOP_MARGINS;
			String m = row.itemMargin() >= 0
					? Lang.t("Margem deste item: +", "This item's markup: +") + margins[row.itemMargin()] + "%"
					: Lang.t("Margem: padrão da loja (+", "Markup: shop default (+")
							+ (panel == null ? 0 : margins[Math.clamp(panel.margin(), 0, margins.length - 1)]) + "%)";
			lines.add(Component.literal(m).withColor(row.itemMargin() >= 0 ? C_BLUE : C_MUTED));
			lines.add(Component.literal(Lang.t("Role o mouse aqui para mudar", "Scroll here to change it")).withColor(C_DISABLED));
		}
	}

	/** Rolar sobre um item do baú troca a margem dele: padrão → 0% → +10% → +25% → +50%. */
	@Override
	public boolean mouseScrolled(double mx, double my, double sx, double sy) {
		SlotWidget hoveredWidget = getHoveredSlot();
		Slot hoveredSlot = hoveredWidget == null ? null : hoveredWidget.slot();
		if (hoveredSlot != null && isShopSlot(hoveredSlot) && hoveredSlot.hasItem() && panel != null
				&& ShopService.sellable(hoveredSlot.getItem()) && sy != 0) {
			String id = BuiltInRegistries.ITEM.getKey(hoveredSlot.getItem().getItem()).toString();
			ShopPayloads.PriceRow row = prices.get(id);
			int current = row == null ? -1 : row.itemMargin();
			int next = Math.clamp(current + (sy > 0 ? 1 : -1), -1, CareerLevels.SHOP_MARGINS.length - 1);
			if (next != current) {
				ClientPlayNetworking.send(new ShopPayloads.Command(panel.shopId(), ShopPayloads.OP_ITEM_MARGIN, next, id));
			}
			return true;
		}
		return super.mouseScrolled(mx, my, sx, sy);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && ui.click(event.x(), event.y())) {
			return true;
		}
		if (inside(event.x(), event.y(), px, py, PW, PH)) {
			return true; // clicar no painel não solta o item segurado
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	protected boolean hasClickedOutside(double mx, double my) {
		return !inside(mx, my, px, py, PW, PH) && super.hasClickedOutside(mx, my);
	}

	private static com.cmsj.market.MarketCategory firmSpecialty(String name) {
		try {
			return com.cmsj.market.MarketCategory.valueOf(name);
		} catch (IllegalArgumentException e) {
			return com.cmsj.market.MarketCategory.MISC;
		}
	}
}
