package com.cmsj.client.shop;

import com.cmsj.client.Theme;
import com.cmsj.Lang;
import com.cmsj.career.CareerLevels;
import com.cmsj.career.ShopService;
import com.cmsj.career.ShopUpgrades;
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

import static com.cmsj.client.Theme.*;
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
	private static int[] marginColors() {
		return new int[] {C_BLUE, C_GREEN, C_GOLD, C_PURPLE};
	}
	private static final int PH = 212;
	private static final int GAP = 4;

	private final ShopUi ui;
	private int px;
	private int py;
	private long closeArmedUntil;
	/** Aba "Melhorias"; e, dentro dela, o balcão aberto. Ficam como estavam ao reabrir a loja. */
	private static boolean upgradesTab;
	private boolean counterOpen;
	/** Escolhendo outro tipo de mercadoria; e o tipo que espera a confirmação do preço. */
	private boolean typeOpen;
	private com.cmsj.market.MarketCategory typePick;
	/** Item da oferta sendo editada, ou null (mostrando a busca). */
	private String offerItem;
	private boolean offerKeep;
	private int pickScroll;
	private net.minecraft.client.gui.components.EditBox searchBox;
	private net.minecraft.client.gui.components.EditBox priceBox;
	private net.minecraft.client.gui.components.EditBox quantityBox;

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
		int category = payload.upgrades().category();
		com.cmsj.career.ShopMenu.clientCategory = category < 0 ? null : com.cmsj.market.MarketCategory.byOrdinal(category);
	}

	@Override
	protected void init() {
		super.init();
		leftPos += (PW + GAP) / 2;
		px = leftPos - PW - GAP;
		py = topPos + (imageHeight - PH) / 2;
		searchBox = box(searchBox, 40, Lang.t("buscar item", "search item"));
		priceBox = box(priceBox, 14, Lang.t("ex.: 1,50", "e.g. 1.50"));
		quantityBox = box(quantityBox, 4, "64");
		updateScreenPositions(); // os slots (widgets no 26.4) acompanham o baú deslocado
	}

	private net.minecraft.client.gui.components.EditBox box(net.minecraft.client.gui.components.EditBox old, int max, String hint) {
		var box = new net.minecraft.client.gui.components.EditBox(font, px, py, 80, 13, Component.literal(hint));
		box.setHint(Component.literal(hint));
		box.setMaxLength(max);
		box.setValue(old == null ? "" : old.getValue());
		box.setVisible(false);
		addRenderableWidget(box);
		return box;
	}

	private net.minecraft.client.gui.components.EditBox focusedBox() {
		for (var box : List.of(searchBox, priceBox, quantityBox)) {
			if (box.isVisible() && box.isFocused()) {
				return box;
			}
		}
		return null;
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
			if (isShopSlot(slot) && slot.hasItem() && !sellable(slot.getItem())) {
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
			Theme.centered(g, font, Lang.t("Carregando…", "Loading…"), px + PW / 2, py + PH / 2, C_MUTED);
			return;
		}
		int x = px + 6;
		int w = PW - 12;
		int y = py + 5;
		ui.segment(g, mx, my, x, y, w / 2 - 1, 12, Lang.t("Loja", "Shop"), !upgradesTab, () -> upgradesTab = false);
		ui.segment(g, mx, my, x + w / 2 + 1, y, w - w / 2 - 1, 12, Lang.t("Melhorias", "Upgrades"), upgradesTab, () -> {
			upgradesTab = true;
			counterOpen = false;
			typeOpen = false;
		});
		y += 17;
		searchBox.setVisible(upgradesTab && counterOpen && offerItem == null);
		priceBox.setVisible(upgradesTab && counterOpen && offerItem != null);
		quantityBox.setVisible(upgradesTab && counterOpen && offerItem != null);
		if (upgradesTab) {
			if (counterOpen && p.upgrades().states()[ShopUpgrades.Type.COUNTER.ordinal()] != 0) {
				drawCounter(g, mx, my, p, x, y, w);
			} else {
				counterOpen = false;
				drawUpgrades(g, mx, my, p, x, y, w);
			}
			return;
		}
		if (typeOpen || p.upgrades().category() < 0) {
			drawTypes(g, mx, my, p, x, y, w);
			return;
		}

		// Título e status.
		String shopTitle = Lang.t("Loja ", "Shop ") + p.index();
		g.text(font, shopTitle, x, y, C_GOLD, false);
		String status = p.status() == 0 ? "● " + Lang.t("Aberta", "Open") : p.status() == com.cmsj.career.ShopRules.PAUSED
				? "● " + Lang.t("Parada", "Paused") : "● " + Lang.t("Sem estoque", "Out of stock");
		g.text(font, status, x + w - font.width(status), y, p.status() == 0 ? C_GREEN : p.status() == 1 ? C_GOLD : C_RED, false);
		if (p.status() == com.cmsj.career.ShopRules.PAUSED && inside(mx, my, x + w - font.width(status), y, font.width(status), 9)) {
			g.setComponentTooltipForNextFrame(font, List.of(
					Component.literal(Lang.t("Acima do limite: ", "Over the limit: ") + p.upgrades().used() + "/" + p.upgrades().limit()).withColor(tip(C_RED)),
					Component.literal(Lang.t("As lojas mais novas não vendem. Feche uma,", "The newest shops don't sell. Close one,")).withColor(tip(C_MUTED)),
					Component.literal(Lang.t("vincule a uma empresa ou suba o nível dela.", "link it to a company or level that company up.")).withColor(tip(C_MUTED))), mx, my);
		}
		if (!p.firmName().isEmpty()) {
			// Loja de empresa: nome dela no título; a renda vai para o caixa.
			int fx = x + font.width(shopTitle) + 6;
			int fw = x + w - font.width(status) - 6 - fx;
			com.cmsj.client.ScrollText.draw(g, font, "⌂ " + p.firmName(), fw, fx, y, C_TEXT, false);
			if (inside(mx, my, fx, y, fw, 9)) {
				com.cmsj.market.MarketCategory spec = firmSpecialty(p.specialty());
				var firmSettings = com.cmsj.data.EconomySettings.firms();
				g.setComponentTooltipForNextFrame(font, List.of(
						Component.literal(p.firmName()).withColor(tip(C_GOLD)),
						Component.literal(Lang.t("Loja da empresa: a renda vai para o caixa dela.",
								"Company shop: its income goes to the company cash.")).withColor(tip(C_MUTED)),
						Component.literal(Lang.t("Especialidade: ", "Specialty: ") + spec.label() + " +"
								+ Math.round(firmSettings.specialtyBonus() * 100) + "%").withColor(tip(C_GREEN)),
						Component.literal(Lang.t("Esses produtos saem 2x mais.", "These products sell 2x as often.")).withColor(tip(C_MUTED)),
						Component.literal(p.subSpecialty().isEmpty() ? Lang.t("Sem sub-área.", "No sub-area.")
								: Lang.t("Sub-área: ", "Sub-area: ") + firmSpecialty(p.subSpecialty()).label() + " +"
										+ Math.round(firmSettings.subSpecialtyBonus() * 100) + "%").withColor(tip(C_BLUE))),
						mx, my);
			}
		}
		y += 11;
		String dim = p.dimension().replace("minecraft:", "");
		String where = p.pos().getX() + " " + p.pos().getY() + " " + p.pos().getZ()
				+ (dim.equals("overworld") ? "" : " • " + dim) + " • " + p.upgrades().used() + "/" + p.upgrades().limit();
		var type = com.cmsj.market.MarketCategory.byOrdinal(p.upgrades().category());
		int typeW = font.width(type.label()) + 10;
		com.cmsj.client.ScrollText.draw(g, font, where, w - typeW - 4, x, y, C_DISABLED, false);
		ui.button(g, mx, my, x + w - typeW, y - 1, typeW, 11, type.label(), true, C_BLUE, () -> typeOpen = true);
		if (inside(mx, my, x + w - typeW, y - 1, typeW, 11)) {
			g.setComponentTooltipForNextFrame(font, List.of(
					Component.literal(Lang.t("Tipo de mercadoria", "Goods type")).withColor(tip(C_GOLD)),
					Component.literal(Lang.t("A loja só aceita e vende esse tipo.", "The shop only takes and sells this type.")).withColor(tip(C_MUTED)),
					Component.literal(Lang.t("Clique para trocar.", "Click to change it.")).withColor(tip(C_DISABLED))), mx, my);
		}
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
			chips.add(new String[] {Lang.t("Terreno +", "Land +") + p.land().total(), p.land().total() > 0 ? "green" : "dis"});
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
			List<Component> lines = new ArrayList<>(List.of(
					Component.literal(Lang.t("De onde vêm os clientes", "Where customers come from")).withColor(tip(C_GOLD)),
					Component.literal(Lang.t("Base: 2 por hora, mais 0 ou 1 de sorte.", "Base: 2 per hour, plus 0 or 1 by luck.")).withColor(tip(C_MUTED)),
					Component.literal(Lang.t("Nível: cresce com o nível da carreira.", "Level: grows with your career level.")).withColor(tip(C_MUTED)),
					Component.literal(Lang.t("Vila: sino de vila a até 48 blocos.", "Village: a village bell within 48 blocks.")).withColor(tip(C_MUTED)),
					Component.literal(Lang.t("Caixa: um Caixa a até 8 blocos.", "ATM: a Cash Machine within 8 blocks.")).withColor(tip(C_MUTED)),
					Component.literal(Lang.t("Fregueses: +1 com 35% de fidelidade, +2 com 75%.", "Regulars: +1 at 35% loyalty, +2 at 75%.")).withColor(tip(C_MUTED)),
					Component.literal(Lang.t("Empresa: loja vinculada a uma empresa.", "Company: shop linked to a company.")).withColor(tip(C_MUTED))));
			if (!p.firmName().isEmpty()) {
				landLines(p.land(), lines);
			}
			g.setComponentTooltipForNextFrame(font, lines, mx, my);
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
					Component.literal(Lang.t("Fidelidade dos fregueses", "Customer loyalty")).withColor(tip(C_PURPLE)),
					Component.literal(Lang.t("+3% a cada hora em que a loja vende,", "+3% each hour the shop sells,")).withColor(tip(C_MUTED)),
					Component.literal(Lang.t("-8% a cada hora sem estoque.", "-8% each hour without stock.")).withColor(tip(C_MUTED))), mx, my);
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
					Component.literal(Lang.t("Venda a outros jogadores", "Selling to other players")).withColor(tip(C_GREEN)),
					Component.literal(Lang.t("Ligado: quem clica no baú vê seus itens e compra", "On: whoever clicks the chest sees your items")).withColor(tip(C_MUTED)),
					Component.literal(Lang.t("pelo mesmo preço dos clientes.", "and buys at the customers' price.")).withColor(tip(C_MUTED)),
					Component.literal(Lang.t("Desligado: só clientes NPC.", "Off: NPC customers only.")).withColor(tip(C_MUTED)),
					Component.literal(Lang.t("O baú fica trancado: só você abre e quebra.", "The chest stays locked: only you open and break it.")).withColor(tip(C_GREEN))), mx, my);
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
			lines.add(Component.literal(Lang.t("Ranking de lojistas da semana", "Weekly shopkeeper ranking")).withColor(tip(C_GOLD)));
			for (int i = 0; i < p.topNames().size(); i++) {
				lines.add(Component.literal((i + 1) + "º " + p.topNames().get(i) + "  " + Economy.format(p.topValues().get(i)))
						.withColor(tip(i + 1 == p.weekRank() ? C_GOLD : C_TEXT)));
			}
			if (p.topNames().isEmpty()) {
				lines.add(Component.literal(Lang.t("Ninguém vendeu ainda nesta semana.", "Nobody has sold yet this week.")).withColor(tip(C_MUTED)));
			}
			List<Long> prizes = com.cmsj.data.EconomySettings.shops().rankingPrizes();
			StringBuilder prizeText = new StringBuilder(Lang.t("Prêmios:", "Prizes:"));
			for (int i = 0; i < prizes.size(); i++) {
				prizeText.append(i == 0 ? " " : " • ").append(i + 1).append(Lang.t("º ", " ")).append(Economy.format(prizes.get(i)));
			}
			if (!prizes.isEmpty()) {
				lines.add(Component.literal(prizeText.toString()).withColor(tip(C_GREEN)));
			}
			lines.add(Component.literal(Lang.t("Fecha em " + left + ". Veja tudo com /lojas", "Ends in " + left + ". See it all with /shops")).withColor(tip(C_MUTED)));
			g.setComponentTooltipForNextFrame(font, lines, mx, my);
		}
	}

	// ---------------------------------------------------------------- melhorias

	private void drawUpgrades(GuiGraphicsExtractor g, int mx, int my, ShopPayloads.Panel p, int x, int y, int w) {
		ShopPayloads.Upgrades up = p.upgrades();
		for (ShopUpgrades.Type type : ShopUpgrades.Type.values()) {
			int state = up.states()[type.ordinal()];
			int h = 52;
			g.fill(x, y, x + w, y + h, C_PANEL);
			g.fill(x, y, x + 2, y + h, state == 1 ? C_GREEN : state == 2 ? C_RED : C_BORDER);
			g.text(font, type.label(), x + 6, y + 5, C_GOLD, false);
			int bw = 66;
			int bx = x + w - bw - 3;
			if (state == 0) {
				ui.button(g, mx, my, bx, y + 3, bw, 12, Economy.format(type.cost()), true, C_GREEN,
						() -> send(ShopPayloads.OP_UPGRADE_BUY, type.ordinal()));
			} else {
				ui.button(g, mx, my, bx, y + 3, bw, 12, state == 1 ? Lang.t("✔ Ligado", "✔ On") : Lang.t("✖ Desligado", "✖ Off"), true,
						state == 1 ? C_GREEN : C_RED, () -> send(ShopPayloads.OP_UPGRADE_TOGGLE, type.ordinal()));
			}
			String description = switch (type) {
				case STORAGE -> Lang.t("Outro baú repõe a loja.", "Another chest restocks it.");
				case FACADE -> Lang.t("Cores e enfeites no letreiro.", "Colors and ornaments on the sign.");
				case COUNTER -> Lang.t("Compre itens de jogadores.", "Buy items from players.");
			};
			com.cmsj.client.ScrollText.draw(g, font, description, w - 12, x + 6, y + 20, C_MUTED, false);
			int ly = y + 35;
			if (state != 0) {
				switch (type) {
					case STORAGE -> {
						var s = up.storage();
						String where = up.storageLink() == 0 ? Lang.t("Nenhum baú", "No chest")
								: up.storageLink() == 2 ? Lang.t("O baú sumiu", "Chest is gone") : s.getX() + " " + s.getY() + " " + s.getZ();
						com.cmsj.client.ScrollText.draw(g, font, where, w - bw - 14, x + 6, ly + 2, up.storageLink() == 1 ? C_GREEN : C_RED, false);
						ui.button(g, mx, my, bx, ly, bw, 12, Lang.t("Escolher", "Pick"), true, C_BLUE,
								() -> send(ShopPayloads.OP_STORAGE_PICK, 0));
					}
					case FACADE -> {
						ShopUpgrades.Style style = ShopUpgrades.STYLES.get(Math.clamp(up.style(), 0, ShopUpgrades.STYLES.size() - 1));
						int count = ShopUpgrades.STYLES.size();
						ui.button(g, mx, my, x + 6, ly, 14, 12, "<", true, C_BLUE, () -> send(ShopPayloads.OP_STYLE, (up.style() + count - 1) % count));
						g.fill(x + 22, ly, x + w - 21, ly + 12, 0xFF000000 | style.background());
						Theme.centered(g, font, style.ornament() + " " + style.label() + " " + style.ornament(), x + w / 2, ly + 2, 0xFF000000 | style.title());
						ui.button(g, mx, my, x + w - 19, ly, 14, 12, ">", true, C_BLUE, () -> send(ShopPayloads.OP_STYLE, (up.style() + 1) % count));
					}
					case COUNTER -> {
						g.text(font, up.offers().size() + "/" + com.cmsj.data.EconomySettings.upgrades().counterOffers()
								+ Lang.t(" ofertas", " offers"), x + 6, ly + 2, up.offers().isEmpty() ? C_RED : C_GREEN, false);
						ui.button(g, mx, my, bx, ly, bw, 12, Lang.t("Editar", "Edit"), true, C_BLUE, () -> {
							counterOpen = true;
							offerItem = null;
						});
					}
				}
			}
			y += h + 3;
		}
		com.cmsj.client.ScrollText.draw(g, font, Lang.t("Fechar a loja devolve ", "Closing the shop refunds ")
				+ Math.round(com.cmsj.data.EconomySettings.land().refund() * 100) + "%.", w, x, y + 1, C_DISABLED, false);
	}

	/** Vende nesta loja: aceito pelo mercado e do tipo dela. */
	private static boolean sellable(ItemStack stack) {
		return ShopService.sellable(stack) && com.cmsj.career.ShopMenu.clientAccepts(stack);
	}

	private void drawTypes(GuiGraphicsExtractor g, int mx, int my, ShopPayloads.Panel p, int x, int y, int w) {
		var up = p.upgrades();
		var current = up.category() < 0 ? null : com.cmsj.market.MarketCategory.byOrdinal(up.category());
		if (current != null) {
			ui.button(g, mx, my, x, y, 44, 12, Lang.t("‹ Voltar", "‹ Back"), true, C_BORDER, () -> {
				typeOpen = false;
				typePick = null;
			});
		}
		String title = Lang.t("Tipo da loja", "Shop type");
		g.text(font, title, x + w - font.width(title), y + 2, C_GOLD, false);
		y += 16;
		y += ShopTypeScreen.grid(ui, g, mx, my, x, y, w + 2, typePick != null ? typePick : current, c -> typePick = c == current ? null : c) + 4;
		long price = up.categoryFree() || current == null ? 0 : com.cmsj.career.ShopRules.changePrice();
		if (typePick == null || typePick == current) {
			g.text(font, Lang.t("Só aceita e vende esse tipo.", "Only takes and sells this type."), x, y, C_MUTED, false);
			g.text(font, Lang.t("Troca: ", "Change: ") + (price > 0 ? Economy.format(price) : Lang.t("grátis desta vez", "free this time")), x, y + 11,
					price > 0 ? C_DISABLED : C_GREEN, false);
			return;
		}
		g.text(font, Lang.t("O que não for desse tipo", "Anything of another type"), x, y, C_MUTED, false);
		g.text(font, Lang.t("fica no baú, sem vender.", "stays in the chest, unsold."), x, y + 10, C_MUTED, false);
		var pick = typePick;
		ui.button(g, mx, my, x, y + 24, w, 14, Lang.t("Trocar ", "Change ") + (price > 0 ? Economy.format(price) : Lang.t("(grátis)", "(free)")), true, C_GREEN, () -> {
			send(ShopPayloads.OP_CATEGORY, pick.ordinal());
			typePick = null;
			typeOpen = false;
		});
	}

	/** Bônus do terreno da empresa e do centro comercial, e o que falta para o próximo. */
	private static void landLines(com.cmsj.career.ShopLand.Bonus land, List<Component> lines) {
		var s = com.cmsj.data.EconomySettings.firms().land();
		if (land.state() == com.cmsj.career.ShopLand.OUTSIDE) {
			lines.add(Component.literal(Lang.t("Terreno: +" + s.customers() + " se a loja ficar em terreno da empresa.",
					"Land: +" + s.customers() + " if the shop is on company land.")).withColor(tip(C_DISABLED)));
			return;
		}
		if (land.state() == com.cmsj.career.ShopLand.OVERDUE) {
			lines.add(Component.literal(Lang.t("Terreno: sem bônus até a empresa pagar o IPTU.",
					"Land: no bonus until the company pays its land tax.")).withColor(tip(C_RED)));
			return;
		}
		lines.add(Component.literal(Lang.t("Terreno da empresa: +", "Company land: +") + land.land() + ".").withColor(tip(C_GREEN)));
		lines.add(Component.literal(Lang.t("Centro comercial: +", "Shopping center: +") + land.mall() + Lang.t(" (tipos de loja aqui: ", " (shop types here: ")
				+ land.types() + ").").withColor(tip(land.mall() > 0 ? C_GREEN : C_MUTED)));
		int next = land.types() < s.mallTypes1() ? s.mallTypes1() : land.types() < s.mallTypes2() ? s.mallTypes2() : 0;
		if (next > 0) {
			lines.add(Component.literal(Lang.t("Com " + next + " tipos abertos e com estoque, ganha mais +" + s.mallCustomers() + ".",
					"With " + next + " types open and stocked, get +" + s.mallCustomers() + " more.")).withColor(tip(C_DISABLED)));
		}
	}

	private static ItemStack stackOf(String id) {
		Identifier key = Identifier.tryParse(id);
		return key == null ? ItemStack.EMPTY : new ItemStack(BuiltInRegistries.ITEM.getValue(key));
	}

	private void edit(String id, ShopPayloads.OfferEdit offer) {
		offerItem = id;
		offerKeep = offer != null && offer.keep();
		ShopPayloads.PriceRow row = prices.get(id);
		long price = offer != null ? offer.price() : row == null ? 1 : Math.max(1, Math.round(row.marketSell()));
		priceBox.setValue(String.format(java.util.Locale.ROOT, "%d.%02d", price / 100, price % 100));
		quantityBox.setValue(String.valueOf(offer != null ? offer.left() : 64));
	}

	/** Centavos digitados ("1,50" ou "1.50"), ou 0 se não é um preço. */
	private static long cents(String text) {
		try {
			String s = text.replace("$", "").replace(" ", "");
			double v = Double.parseDouble(s.contains(",") ? s.replace(".", "").replace(',', '.') : s);
			return v > 0 && v <= 1_000_000 ? Math.round(v * 100) : 0;
		} catch (NumberFormatException e) {
			return 0;
		}
	}

	private static int count(String text) {
		try {
			return Math.clamp(Integer.parseInt(text.strip()), 0, ShopUpgrades.OFFER_MAX);
		} catch (NumberFormatException e) {
			return -1;
		}
	}

	private void drawCounter(GuiGraphicsExtractor g, int mx, int my, ShopPayloads.Panel p, int x, int y, int w) {
		List<ShopPayloads.OfferEdit> offers = p.upgrades().offers();
		int max = com.cmsj.data.EconomySettings.upgrades().counterOffers();
		ui.button(g, mx, my, x, y, 44, 12, Lang.t("‹ Voltar", "‹ Back"), true, C_BORDER, () -> {
			if (offerItem != null) {
				offerItem = null;
			} else {
				counterOpen = false;
			}
		});
		String title = Lang.t("O balcão compra ", "Counter buys ") + offers.size() + "/" + max;
		g.text(font, title, x + w - font.width(title), y + 2, C_GOLD, false);
		y += 16;
		// Ofertas atuais: clicar edita.
		int cell = w / Math.max(6, max);
		for (int i = 0; i < Math.max(max, offers.size()); i++) {
			int cx = x + i * cell;
			ShopPayloads.OfferEdit offer = i < offers.size() ? offers.get(i) : null;
			boolean hover = inside(mx, my, cx, y, cell - 2, 22);
			boolean on = offer != null && offer.itemId().equals(offerItem);
			g.fill(cx, y, cx + cell - 2, y + 22, on || (hover && offer != null) ? C_HOVER : C_PANEL_2);
			if (offer == null) {
				continue;
			}
			g.fill(cx, y + 21, cx + cell - 2, y + 22, offer.left() > 0 ? offer.keep() ? C_BLUE : C_GREEN : C_RED);
			ItemStack stack = stackOf(offer.itemId());
			g.item(stack, cx + (cell - 18) / 2, y + 2);
			g.itemDecorations(font, stack, cx + (cell - 18) / 2, y + 2, offer.left() > 999 ? offer.left() / 1000 + "k" : String.valueOf(offer.left()));
			if (hover) {
				g.setComponentTooltipForNextFrame(font, List.of(stack.getHoverName().copy().withColor(tip(C_TEXT)),
						Component.literal(Economy.formatPrice(offer.price()) + Lang.t(" / un.", " each")).withColor(tip(C_GOLD)),
						Component.literal(offer.left() > 0 ? Lang.t("Faltam ", "") + offer.left() + Lang.t("", " to go")
								: Lang.t("Completa: aumente a quantidade", "Filled: raise the quantity")).withColor(tip(offer.left() > 0 ? C_MUTED : C_RED)),
						Component.literal(offer.keep() ? Lang.t("A loja guarda (não revende)", "The shop keeps it (no resale)")
								: Lang.t("A loja revende", "The shop resells it")).withColor(tip(C_MUTED))), mx, my);
			}
			ui.area(cx, y, cell - 2, 22, () -> edit(offer.itemId(), offer));
		}
		y += 27;
		if (offerItem == null) {
			drawPicker(g, mx, my, offers.size() < max, x, y, w);
			return;
		}

		// Editor da oferta.
		ItemStack stack = stackOf(offerItem);
		ShopPayloads.PriceRow row = prices.get(offerItem);
		g.item(stack, x, y);
		com.cmsj.client.ScrollText.draw(g, font, stack.getHoverName().getString(), w - 22, x + 20, y, C_TEXT, false);
		if (row != null) {
			com.cmsj.client.ScrollText.draw(g, font, Lang.t("Mercado paga ", "Market pays ") + Economy.formatPrice(row.marketSell())
					+ Lang.t(" • cliente paga ", " • customers pay ") + Economy.formatPrice(row.unit()), w - 22, x + 20, y + 10, C_MUTED, false);
		}
		y += 24;
		g.text(font, Lang.t("Pago por un.", "Pay each"), x, y + 3, C_MUTED, false);
		place(priceBox, x + w - 80, y, 80);
		y += 18;
		g.text(font, Lang.t("Quantidade", "Quantity"), x, y + 3, C_MUTED, false);
		place(quantityBox, x + w - 80, y, 80);
		y += 18;
		ui.segment(g, mx, my, x, y, w / 2 - 1, 12, Lang.t("Revender", "Resell"), !offerKeep, () -> offerKeep = false);
		ui.segment(g, mx, my, x + w / 2 + 1, y, w - w / 2 - 1, 12, Lang.t("Guardar", "Keep"), offerKeep, () -> offerKeep = true);
		y += 15;
		com.cmsj.client.ScrollText.draw(g, font, offerKeep ? Lang.t("A loja não vende este item.", "The shop won't sell this item.")
				: Lang.t("Vai para a venda na loja.", "Goes up for sale in the shop."), w, x, y, C_DISABLED, false);
		y += 13;
		long price = cents(priceBox.getValue());
		int amount = count(quantityBox.getValue());
		if (price > 0 && amount > 0) {
			ui.labelValue(g, x, y, w, Lang.t("Gasto máximo", "Max spend"), Economy.format(price * amount), C_GOLD);
		}
		y += 13;
		com.cmsj.client.ScrollText.draw(g, font, p.firmName().isEmpty() ? Lang.t("Sai da sua conta corrente.", "Paid from your checking account.")
				: Lang.t("Sai do caixa da empresa (teto: 3x o preço justo).", "Comes from the company cash (cap: 3x the fair price)."), w, x, y, C_DISABLED, false);
		y += 14;
		boolean exists = offers.stream().anyMatch(o -> o.itemId().equals(offerItem));
		int half = exists ? w / 2 - 1 : w;
		ui.button(g, mx, my, x, y, half, 14, Lang.t("Salvar", "Save"), price > 0 && amount >= 0, C_GREEN, () -> {
			sendItem(ShopPayloads.OP_OFFER_SET, offerItem + "|" + price + "|" + amount + "|" + (offerKeep ? 1 : 0));
			offerItem = null;
		});
		if (exists) {
			ui.button(g, mx, my, x + w / 2 + 1, y, w - w / 2 - 1, 14, Lang.t("Remover", "Remove"), true, C_RED, () -> {
				sendItem(ShopPayloads.OP_OFFER_REMOVE, offerItem);
				offerItem = null;
			});
		}
	}

	/** Busca de um item do mercado para uma oferta nova. */
	private void drawPicker(GuiGraphicsExtractor g, int mx, int my, boolean free, int x, int y, int w) {
		if (!free) {
			searchBox.setVisible(false);
			g.text(font, Lang.t("Todas as ofertas em uso.", "All offer slots in use."), x, y + 2, C_MUTED, false);
			g.text(font, Lang.t("Clique numa para editar.", "Click one to edit it."), x, y + 13, C_DISABLED, false);
			return;
		}
		g.text(font, Lang.t("Nova oferta", "New offer"), x, y + 3, C_MUTED, false);
		int boxX = x + 8 + font.width(Lang.t("Nova oferta", "New offer"));
		place(searchBox, boxX, y, x + w - boxX);
		y += 18;
		String query = searchBox.getValue().strip().toLowerCase(java.util.Locale.ROOT);
		List<String> found = new ArrayList<>();
		for (ShopPayloads.PriceRow row : panel.prices()) {
			if (!com.cmsj.career.ShopMenu.clientAccepts(stackOf(row.itemId()))) {
				continue; // o balcão só compra o tipo da loja
			}
			if (query.isEmpty() || row.itemId().contains(query)
					|| stackOf(row.itemId()).getHoverName().getString().toLowerCase(java.util.Locale.ROOT).contains(query)) {
				found.add(row.itemId());
			}
		}
		int cols = w / 19;
		int rows = (py + PH - 5 - y) / 19;
		pickScroll = Math.clamp(pickScroll, 0, Math.max(0, (found.size() + cols - 1) / cols - rows));
		if (found.isEmpty()) {
			g.text(font, Lang.t("Nada encontrado.", "Nothing found."), x, y + 4, C_DISABLED, false);
		}
		for (int i = 0; i < cols * rows && i + pickScroll * cols < found.size(); i++) {
			String id = found.get(i + pickScroll * cols);
			int cx = x + i % cols * 19;
			int cy = y + i / cols * 19;
			boolean hover = inside(mx, my, cx, cy, 18, 18);
			g.fill(cx, cy, cx + 18, cy + 18, hover ? C_HOVER : C_PANEL_2);
			ItemStack stack = stackOf(id);
			g.item(stack, cx + 1, cy + 1);
			if (hover) {
				g.setComponentTooltipForNextFrame(font, List.of(stack.getHoverName().copy().withColor(tip(C_TEXT))), mx, my);
			}
			ui.area(cx, cy, 18, 18, () -> edit(id, panel.upgrades().offers().stream().filter(o -> o.itemId().equals(id)).findFirst().orElse(null)));
		}
	}

	private static void place(net.minecraft.client.gui.components.EditBox box, int x, int y, int w) {
		box.setX(x);
		box.setY(y);
		box.setWidth(w);
	}

	private void sendItem(int op, String text) {
		if (panel != null) {
			ClientPlayNetworking.send(new ShopPayloads.Command(panel.shopId(), op, 0, text));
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
				int color = marginColors()[Math.clamp(row.itemMargin(), 0, marginColors().length - 1)];
				g.fill(sx - 1, sy - 1, sx + 4, sy + 4, 0xFF000000);
				g.fill(sx, sy, sx + 3, sy + 3, color);
			}
		}
	}

	private void addShopLines(List<Component> lines, ItemStack stack) {
		if (ShopService.sellable(stack) && !sellable(stack)) {
			lines.add(Component.literal(Lang.t("Não vende: não é do tipo desta loja", "Won't sell: not this shop's type")).withColor(tip(C_RED)));
			return;
		}
		if (!sellable(stack)) {
			lines.add(Component.literal(Lang.t("Não vende: o mercado não compra esse item", "Won't sell: the market doesn't buy this"))
					.withColor(tip(C_RED)));
			return;
		}
		ShopPayloads.PriceRow row = prices.get(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
		if (row != null) {
			lines.add(Component.literal(Lang.t("Cliente paga ", "Customers pay ") + Economy.formatPrice(row.unit())
					+ Lang.t(" / un.", " each")).withColor(tip(C_GOLD)));
			if (panel != null && panel.upgrades().offers().stream().anyMatch(o -> o.keep() && o.itemId().equals(row.itemId()))) {
				lines.add(Component.literal(Lang.t("Guardado: a loja não vende (balcão)", "Kept: the shop won't sell it (counter)")).withColor(tip(C_BLUE)));
			}
			lines.add(Component.literal(Lang.t("Mercado: compra ", "Market: buy ")
					+ (row.marketBuy() > 0 ? Economy.formatPrice(row.marketBuy()) : "—") + Lang.t(" • venda ", " • sell ") + Economy.formatPrice(row.marketSell())).withColor(tip(C_MUTED)));
			var rules = com.cmsj.data.EconomySettings.shops();
			double budget = rules.customerBudget();
			if (row.unit() > budget) {
				long every = Math.max(2, Math.round(row.unit() / budget));
				lines.add(Component.literal(Lang.t("Item caro: ~1 cliente em " + every + " leva 1",
						"Pricey item: ~1 customer in " + every + " buys 1")).withColor(tip(C_MUTED)));
			} else {
				int typical = (int) Math.clamp(Math.floor(budget / Math.max(row.unit(), 0.01)), 1, row.cap());
				lines.add(Component.literal(Lang.t("Cliente leva ~" + typical + " (até " + row.cap() + ")",
						"Customers take ~" + typical + " (up to " + row.cap() + ")")).withColor(tip(C_MUTED)));
			}
			lines.add(Component.literal(Lang.t("Loja vende até " + rules.maxItemsPerHour() + " itens/h",
					"Shop sells up to " + rules.maxItemsPerHour() + " items/h")).withColor(tip(C_DISABLED)));
			int[] margins = CareerLevels.SHOP_MARGINS;
			String m = row.itemMargin() >= 0
					? Lang.t("Margem deste item: +", "This item's markup: +") + margins[row.itemMargin()] + "%"
					: Lang.t("Margem: padrão da loja (+", "Markup: shop default (+")
							+ (panel == null ? 0 : margins[Math.clamp(panel.margin(), 0, margins.length - 1)]) + "%)";
			lines.add(Component.literal(m).withColor(tip(row.itemMargin() >= 0 ? C_BLUE : C_MUTED)));
			lines.add(Component.literal(Lang.t("Role o mouse aqui para mudar", "Scroll here to change it")).withColor(tip(C_DISABLED)));
		}
	}

	/** Rolar sobre um item do baú troca a margem dele: padrão → 0% → +10% → +25% → +50%. */
	@Override
	public boolean mouseScrolled(double mx, double my, double sx, double sy) {
		SlotWidget hoveredWidget = getHoveredSlot();
		Slot hoveredSlot = hoveredWidget == null ? null : hoveredWidget.slot();
		if (hoveredSlot != null && isShopSlot(hoveredSlot) && hoveredSlot.hasItem() && panel != null
				&& sellable(hoveredSlot.getItem()) && sy != 0) {
			String id = BuiltInRegistries.ITEM.getKey(hoveredSlot.getItem().getItem()).toString();
			ShopPayloads.PriceRow row = prices.get(id);
			int current = row == null ? -1 : row.itemMargin();
			int next = Math.clamp(current + (sy > 0 ? 1 : -1), -1, CareerLevels.SHOP_MARGINS.length - 1);
			if (next != current) {
				ClientPlayNetworking.send(new ShopPayloads.Command(panel.shopId(), ShopPayloads.OP_ITEM_MARGIN, next, id));
			}
			return true;
		}
		if (searchBox.isVisible() && inside(mx, my, px, py, PW, PH)) {
			pickScroll -= (int) Math.signum(sy);
			return true;
		}
		return super.mouseScrolled(mx, my, sx, sy);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		for (var box : List.of(searchBox, priceBox, quantityBox)) {
			if (box.isVisible() && box.isMouseOver(event.x(), event.y())) {
				return super.mouseClicked(event, doubleClick);
			}
			box.setFocused(false);
		}
		setFocused(null);
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && ui.click(event.x(), event.y())) {
			return true;
		}
		if (inside(event.x(), event.y(), px, py, PW, PH)) {
			return true; // clicar no painel não solta o item segurado
		}
		return super.mouseClicked(event, doubleClick);
	}

	/** Digitando numa caixa, as teclas (E, números, Q) não mexem no inventário. */
	@Override
	public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
		var box = focusedBox();
		if (box != null && event.key() != InputConstants.KEY_ESCAPE) {
			box.keyPressed(event);
			return true;
		}
		return super.keyPressed(event);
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
