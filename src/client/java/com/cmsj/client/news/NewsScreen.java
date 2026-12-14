package com.cmsj.client.news;

import com.cmsj.Lang;
import com.cmsj.client.Theme;
import com.cmsj.client.shop.ShopUi;
import com.cmsj.economy.Economy;
import com.cmsj.market.MarketCategory;
import com.cmsj.market.MarketEvent;
import com.cmsj.news.NewsData;
import com.cmsj.news.NewsPayloads;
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

import java.util.List;

/**
 * Gazeta do Mercado: tela de jornal com papel envelhecido, manchete do boato e duas páginas.
 * Página 1: manchete, mercado de ontem e Bolsa. Página 2: vitrine e leilões, classificados e social.
 */
public class NewsScreen extends Screen {
	private static final int W = 400;
	private static final int H = 244;

	// Cores de papel e tinta.
	private static final int PAPER = 0xFFEFE6CF;
	private static final int PAPER_DARK = 0xFFE3D6B6;
	private static final int EDGE = 0xFF6E5C3E;
	private static final int INK = 0xFF2A241A;
	private static final int INK_SOFT = 0xFF6B5E48;
	private static final int INK_FAINT = 0xFF9C8E72;
	private static final int RED = 0xFF8E2A1E;
	private static final int GREEN = 0xFF2F6B2A;
	private static final int GOLD = 0xFF9A6B12;

	private NewsPayloads.View view;
	private final ShopUi ui;
	private int page;
	/** Primeira linha visível da vitrine e a área dela (para a roda do mouse). */
	private int showcaseScroll;
	private int[] showcaseArea;
	private int adShop;
	private boolean pending;
	private int left;
	private int top;

	public NewsScreen(NewsPayloads.View view) {
		super(Component.literal("Gazeta"));
		this.ui = new ShopUi(Minecraft.getInstance().font);
		this.view = view;
	}

	public static void receive(NewsPayloads.View payload) {
		Minecraft client = Minecraft.getInstance();
		if (client.gui.screen() instanceof NewsScreen screen) {
			screen.view = payload;
			screen.pending = false;
		} else if (payload.open()) {
			client.gui.setScreen(new NewsScreen(payload));
		}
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

	// ------------------------------------------------------------------ desenho

	private void draw(GuiGraphicsExtractor g, int mx, int my) {
		// Papel com borda e sombra.
		g.fill(left + 3, top + 3, left + W + 3, top + H + 3, 0x66000000);
		g.fill(left - 1, top - 1, left + W + 1, top + H + 1, EDGE);
		g.fill(left, top, left + W, top + H, PAPER);
		g.fill(left, top + H - 16, left + W, top + H, PAPER_DARK);

		// Cabeçalho.
		String name = Lang.t("GAZETA DO MERCADO", "THE MARKET GAZETTE");
		g.pose().pushMatrix();
		g.pose().translate(left + W / 2f, top + 7);
		g.pose().scale(2f, 2f);
		g.text(font, name, -font.width(name) / 2, 0, INK, false);
		g.pose().popMatrix();
		int ly = top + 27;
		g.fill(left + 8, ly, left + W - 8, ly + 1, INK);
		g.fill(left + 8, ly + 2, left + W - 8, ly + 3, INK);
		String dayText = Lang.t("Dia ", "Day ") + view.day();
		String edition = view.paid() ? Lang.t("Edição completa", "Full edition") : Lang.t("Edição gratuita", "Free edition");
		String wallet = Lang.t("Bolso ", "Cash ") + Economy.format(view.wallet());
		g.text(font, dayText, left + 10, ly + 6, INK_SOFT, false);
		centered(g, edition, left + W / 2, ly + 6, view.paid() ? GREEN : INK_SOFT);
		g.text(font, wallet, left + W - 10 - font.width(wallet), ly + 6, INK_SOFT, false);
		g.fill(left + 8, ly + 16, left + W - 8, ly + 17, INK_FAINT);

		int bodyTop = ly + 21;
		int bodyBottom = top + H - 20;
		if (page == 0) {
			drawFront(g, mx, my, bodyTop, bodyBottom);
		} else {
			drawBack(g, mx, my, bodyTop, bodyBottom);
		}

		// Rodapé: páginas e mensagem.
		if (page != 1) {
			showcaseArea = null;
		}
		int fy = top + H - 14;
		paperButton(g, mx, my, left + 8, fy, 14, 11, "◀", page > 0, EDGE, () -> page = 0);
		String pageText = Lang.t("Página ", "Page ") + (page + 1) + "/2";
		g.text(font, pageText, left + 26, fy + 2, INK, false);
		paperButton(g, mx, my, left + 30 + font.width(pageText), fy, 14, 11, "▶", page < 1, EDGE, () -> page = 1);
		String foot = view.message().isEmpty()
				? (page == 0 ? Lang.t("Vire a página: vitrine, classificados e coluna social", "Turn the page: showcase, classifieds and social")
						: Lang.t("Novas edições a cada dia de mercado", "A new edition every market day"))
				: view.message();
		int color = view.kind() == 1 ? GREEN : view.kind() == 2 ? RED : INK_SOFT;
		int fx = left + 52 + font.width(pageText);
		com.cmsj.client.ScrollText.draw(g, font, foot, left + W - 10 - fx, fx, fy + 2, color, false);
	}

	/** Página 1: manchete do boato, mercado de ontem e Bolsa. */
	private void drawFront(GuiGraphicsExtractor g, int mx, int my, int y0, int y1) {
		int x0 = left + 10;
		int w = W - 20;

		// Manchete.
		MarketEvent event = parseEvent(view.rumorEvent());
		int hy = y0;
		NewsPayloads.Central central = view.central();
		if (event == null && central.enabled() && central.move() != 0) {
			// Sem boato, a decisão do Banco Central vira a manchete.
			boolean up = central.move() > 0;
			g.text(font, Lang.t("BANCO CENTRAL", "CENTRAL BANK"), x0, hy, up ? RED : GREEN, false);
			bigText(g, up ? Lang.t("Impostos sobem para frear a inflação", "Taxes rise to curb inflation")
					: Lang.t("Inflação controlada: impostos caem", "Inflation under control: taxes fall"), x0, hy + 11, INK);
			com.cmsj.client.ScrollText.draw(g, font, Lang.t("Inflação de ontem: " + pct(central.inflation()) + " (meta " + pct(central.target()) + "). Vendas "
							+ pct(central.salesTax()) + ", IR " + pct(central.incomeRate()) + ".",
					"Yesterday's inflation: " + pct(central.inflation()) + " (target " + pct(central.target()) + "). Sales "
							+ pct(central.salesTax()) + ", income " + pct(central.incomeRate()) + "."), w, x0, hy + 31, INK_SOFT, false);
		} else if (event == null) {
			g.text(font, Lang.t("CALMARIA", "ALL QUIET"), x0, hy, INK_SOFT, false);
			bigText(g, Lang.t("Dia tranquilo no mercado", "A quiet day at the market"), x0, hy + 11, INK);
			g.text(font, Lang.t("Nenhum boato circula hoje. Bom dia para planejar e repor estoque.",
					"No rumors today. A good day to plan and restock."), x0, hy + 31, INK_SOFT, false);
		} else {
			boolean reliable = view.rumorSource() == NewsData.SOURCE_RELIABLE;
			g.text(font, Lang.t("BOATO PARA AMANHÃ", "RUMOR FOR TOMORROW"), x0, hy, RED, false);
			String badge = reliable ? Lang.t("Fonte confiável", "Reliable source") : Lang.t("Boato de taverna", "Tavern gossip");
			int bw = font.width(badge) + 8;
			g.fill(x0 + w - bw, hy - 2, x0 + w, hy + 9, reliable ? GREEN : RED);
			g.text(font, badge, x0 + w - bw + 4, hy, PAPER, false);
			bigText(g, event.title(), x0, hy + 11, INK);
			String dir = event.isPriceUp() ? Lang.t("Preços devem SUBIR ▲", "Prices expected to RISE ▲")
					: Lang.t("Preços devem CAIR ▼", "Prices expected to FALL ▼");
			g.text(font, dir, x0, hy + 31, event.isPriceUp() ? GREEN : RED, false);
			com.cmsj.client.ScrollText.draw(g, font, "— " + event.description(), w - font.width(dir) - 8, x0 + font.width(dir) + 6, hy + 31, INK_SOFT, false);
			if (ShopUi.inside(mx, my, x0, hy - 2, w, 42)) {
				g.setComponentTooltipForNextFrame(font, List.of(
						Component.literal(Lang.t("Como ler o boato", "Reading the rumor")).withColor(0xFFE8B23A),
						Component.literal(Lang.t("Se for verdade, o evento começa na virada do dia.",
								"If true, the event starts at the turn of the day.")).withColor(0xFFB8B8B8),
						Component.literal(Lang.t("Fonte confiável: acerta ~85% das vezes.", "Reliable source: right ~85% of the time.")).withColor(0xFFB8B8B8),
						Component.literal(Lang.t("Boato de taverna: acerta ~55% das vezes.", "Tavern gossip: right ~55% of the time.")).withColor(0xFFB8B8B8),
						Component.literal(Lang.t("Compre antes da alta, venda antes da queda.", "Buy before a rise, sell before a fall.")).withColor(0xFFB8B8B8)),
						mx, my);
			}
		}
		int cy = y0 + 46;
		g.fill(x0, cy - 4, x0 + w, cy - 3, INK_FAINT);

		int colW = (w - 10) / 2;
		int c1 = x0;
		int c2 = x0 + colW + 10;
		if (view.paid()) {
			g.fill(c2 - 5, cy, c2 - 4, y1, INK_FAINT);
		}
		sectionTitle(g, Lang.t("MERCADO DE ONTEM", "YESTERDAY'S MARKET"), c1, cy);
		sectionTitle(g, Lang.t("BOLSA", "STOCKS"), c2, cy);
		if (!view.paid()) {
			paywall(g, mx, my, c1, cy + 12, w, y1 - cy - 12);
			return;
		}

		int y = cy + 13;
		for (NewsData.Mover m : view.gainers()) {
			moverLine(g, c1, y, colW, m);
			y += 10;
		}
		for (NewsData.Mover m : view.losers()) {
			moverLine(g, c1, y, colW, m);
			y += 10;
		}
		if (view.gainers().isEmpty() && view.losers().isEmpty()) {
			g.text(font, Lang.t("Preços estáveis ontem.", "Prices were flat yesterday."), c1, y, INK_SOFT, false);
			y += 10;
		}
		y += 3;
		if (!view.mostSold().isEmpty()) {
			pair(g, c1, y, colW, Lang.t("Mais negociado", "Most traded"),
					itemName(view.mostSold()) + " (" + view.mostSoldAmount() + ")", INK);
			y += 10;
		}
		if (!view.sector().isEmpty()) {
			pair(g, c1, y, colW, Lang.t("Setor do dia", "Sector of the day"),
					categoryLabel(view.sector()) + " " + pct(view.sectorChange()), view.sectorChange() >= 0 ? GREEN : RED);
		}

		int sy = cy + 13;
		if (!view.stock().isEmpty()) {
			g.text(font, Lang.t("Maior alta", "Top gainer"), c2, sy, INK_SOFT, false);
			sy += 10;
			pair(g, c2, sy, colW, view.stock(), pct(view.stockChange()), view.stockChange() >= 0 ? GREEN : RED);
			sy += 14;
		}
		if (!view.dividend().isEmpty()) {
			g.text(font, Lang.t("Maior dividendo", "Top dividend"), c2, sy, INK_SOFT, false);
			sy += 10;
			pair(g, c2, sy, colW, view.dividend(), pct2(view.dividendYield()) + Lang.t("/dia", "/day"), GOLD);
			sy += 14;
		}
		if (!view.watch().isEmpty()) {
			g.text(font, Lang.t("Para observar", "One to watch"), c2, sy, INK_SOFT, false);
			sy += 10;
			com.cmsj.client.ScrollText.draw(g, font, view.watch(), colW, c2, sy, INK, false);
			sy += 10;
			com.cmsj.client.ScrollText.draw(g, font, Lang.t("Analistas acham que está barata.", "Analysts think it's cheap."), colW, c2, sy, INK_FAINT, false);
			sy += 14;
		}
		if (central.enabled() && sy + 20 <= y1) {
			g.text(font, Lang.t("Banco Central", "Central Bank"), c2, sy, INK_SOFT, false);
			sy += 10;
			pair(g, c2, sy, colW, Lang.t("Inflação", "Inflation"), central.measured() ? pct(central.inflation()) : "—",
					central.inflation() > central.target() ? RED : GREEN);
			sy += 10;
			if (sy + 10 <= y1) {
				pair(g, c2, sy, colW, Lang.t("Imposto vendas / IR", "Sales tax / income"),
						pct(central.salesTax()) + " / " + pct(central.incomeRate()), INK);
			}
		}
	}

	/** Página 2: vitrine e leilões (paga), classificados e coluna social (grátis). */
	private void drawBack(GuiGraphicsExtractor g, int mx, int my, int y0, int y1) {
		int x0 = left + 10;
		int w = W - 20;
		int colW = (w - 20) / 3;
		int c1 = x0;
		int c2 = x0 + colW + 10;
		int c3 = c2 + colW + 10;
		g.fill(c2 - 5, y0, c2 - 4, y1, INK_FAINT);
		g.fill(c3 - 5, y0, c3 - 4, y1, INK_FAINT);
		sectionTitle(g, Lang.t("VITRINE E LEILÕES", "SHOWCASE & AUCTIONS"), c1, y0);
		sectionTitle(g, Lang.t("CLASSIFICADOS", "CLASSIFIEDS"), c2, y0);
		sectionTitle(g, Lang.t("SOCIAL", "SOCIAL"), c3, y0);

		// Vitrine (paga).
		int y = y0 + 13;
		if (!view.paid()) {
			paywall(g, mx, my, c1, y, colW, y1 - y);
		} else {
			record Row(NewsPayloads.Listing listing, String tag, int color) {
			}
			List<Row> rows = new java.util.ArrayList<>();
			for (NewsPayloads.Listing l : view.rare()) {
				rows.add(new Row(l, Lang.t("à venda", "for sale"), INK));
			}
			for (NewsPayloads.Listing l : view.auctions()) {
				rows.add(new Row(l, Lang.t("leilão • ", "auction • ") + l.hoursLeft() + "h", RED));
			}
			for (NewsPayloads.Listing l : view.offers()) {
				rows.add(new Row(l, Lang.t("oferta • ", "offer • ") + l.hoursLeft() + "h", GOLD));
			}
			if (rows.isEmpty()) {
				g.text(font, Lang.t("Nada raro hoje.", "Nothing rare today."), c1, y, INK_SOFT, false);
			}
			// Cabem só algumas linhas: o resto rola com a roda do mouse sobre a coluna.
			int visible = Math.max(1, (y1 - y) / 20);
			showcaseScroll = Math.clamp(showcaseScroll, 0, Math.max(0, rows.size() - visible));
			showcaseArea = new int[]{c1, y0, colW, y1 - y0};
			for (int i = showcaseScroll; i < rows.size() && i < showcaseScroll + visible; i++) {
				Row r = rows.get(i);
				y = listing(g, mx, my, c1, y, colW - 4, r.listing(), r.tag(), r.color());
			}
			if (rows.size() > visible) {
				int trackY = y0 + 13;
				int trackH = visible * 20 - 2;
				int thumbH = Math.max(8, trackH * visible / rows.size());
				int thumbY = trackY + (trackH - thumbH) * showcaseScroll / Math.max(1, rows.size() - visible);
				g.fill(c1 + colW - 2, trackY, c1 + colW, trackY + trackH, PAPER_DARK);
				g.fill(c1 + colW - 2, thumbY, c1 + colW, thumbY + thumbH, INK_FAINT);
			}
		}

		// Classificados (grátis).
		y = y0 + 13;
		if (view.ads().isEmpty()) {
			g.text(font, Lang.t("Nenhuma loja anunciando.", "No shops listed."), c2, y, INK_SOFT, false);
		}
		for (NewsPayloads.Ad ad : view.ads()) {
			if (y > y1 - 46) {
				break;
			}
			if (ad.featured()) {
				g.fill(c2 - 2, y - 1, c2 + colW, y + 18, 0x30C79A2B);
			}
			g.item(ad.stack(), c2, y);
			String who = (ad.featured() ? "★ " : "") + Lang.t("Loja de ", "") + ad.owner() + Lang.t("", "'s shop");
			com.cmsj.client.ScrollText.draw(g, font, who, colW - 18, c2 + 18, y, ad.featured() ? GOLD : INK, false);
			String line = Economy.format(ad.price()) + " • " + ad.pos().getX() + " " + ad.pos().getZ();
			com.cmsj.client.ScrollText.draw(g, font, line, colW - 18, c2 + 18, y + 9, INK_SOFT, false);
			if (ShopUi.inside(mx, my, c2, y, colW, 18)) {
				g.setComponentTooltipForNextFrame(font, List.of(
						ad.stack().getHoverName().copy().withColor(0xFFFFFFFF),
						Component.literal(Economy.format(ad.price()) + Lang.t(" / un.", " each")).withColor(0xFFE8B23A),
						Component.literal(Lang.t("Baú em ", "Chest at ") + ad.pos().getX() + " " + ad.pos().getY() + " "
								+ ad.pos().getZ()).withColor(0xFFB8B8B8),
						Component.literal(Lang.t("Clique no baú para comprar.", "Click the chest to buy.")).withColor(0xFFB8B8B8)),
						mx, my);
			}
			y += 21;
		}
		// Anunciar a própria loja.
		int ay = y1 - 26;
		g.fill(c2, ay - 3, c2 + colW, ay - 2, INK_FAINT);
		List<NewsPayloads.MyShop> mine = view.myShops();
		if (mine.isEmpty()) {
			com.cmsj.client.ScrollText.draw(g, font, Lang.t("Tenha uma loja para anunciar.", "Own a shop to advertise."), colW, c2, ay + 4, INK_FAINT, false);
		} else {
			adShop = Math.floorMod(adShop, mine.size());
			NewsPayloads.MyShop shop = mine.get(adShop);
			String label = Lang.t("Loja ", "Shop ") + shop.index() + (shop.adHoursLeft() > 0 ? " ★" : "");
			int sw = font.width(Lang.t("Loja 9 ★", "Shop 9 ★")) + 8;
			paperButton(g, mx, my, c2, ay, sw, 12, label, mine.size() > 1, EDGE,
					() -> adShop = (adShop + 1) % mine.size());
			paperButton(g, mx, my, c2 + sw + 2, ay, colW - sw - 2, 12,
					Lang.t("Anunciar ", "Advertise ") + Economy.format(view.adPrice()), !pending, GOLD, () -> {
						pending = true;
						ClientPlayNetworking.send(new NewsPayloads.Action(NewsPayloads.OP_BUY_AD, shop.id()));
					});
			String hint = shop.adHoursLeft() > 0
					? Lang.t("Anúncio ativo: mais " + shop.adHoursLeft() + "h", "Ad running: " + shop.adHoursLeft() + "h left")
					: Lang.t("24h de destaque e +1 cliente/h", "24h featured, +1 customer/h");
			com.cmsj.client.ScrollText.draw(g, font, hint, colW, c2, ay + 15, shop.adHoursLeft() > 0 ? GOLD : INK_FAINT, false);
		}

		// Social (grátis).
		y = y0 + 13;
		g.text(font, Lang.t("Lojistas da semana", "Shopkeepers of the week"), c3, y, INK_SOFT, false);
		y += 10;
		if (view.ranking().isEmpty()) {
			com.cmsj.client.ScrollText.draw(g, font, Lang.t("Ninguém vendeu ainda.", "No sales yet."), colW, c3, y, INK_FAINT, false);
			y += 10;
		}
		for (int i = 0; i < view.ranking().size(); i++) {
			NewsPayloads.Named r = view.ranking().get(i);
			pair(g, c3, y, colW, (i + 1) + "º " + r.name(), Economy.format(r.value()), i == 0 ? GOLD : INK);
			y += 10;
		}
		y += 6;
		if (!view.lastWeek().name().isEmpty()) {
			g.text(font, Lang.t("Campeão da semana passada", "Last week's champion"), c3, y, INK_SOFT, false);
			y += 10;
			pair(g, c3, y, colW, view.lastWeek().name(), Economy.format(view.lastWeek().value()), GOLD);
			y += 16;
		}
		if (!view.auctionChamp().name().isEmpty()) {
			g.text(font, Lang.t("Rei dos leilões", "Auction king"), c3, y, INK_SOFT, false);
			y += 10;
			pair(g, c3, y, colW, view.auctionChamp().name(),
					view.auctionChamp().value() + Lang.t(" vitórias", " wins"), INK);
		}
	}

	// ------------------------------------------------------------------ peças

	private void bigText(GuiGraphicsExtractor g, String text, int x, int y, int color) {
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(1.75f, 1.75f);
		g.text(font, text, 0, 0, color, false);
		g.pose().popMatrix();
	}

	/** Texto centralizado sem sombra (a sombra padrão borra a tinta escura no papel). */
	private void centered(GuiGraphicsExtractor g, String text, int cx, int y, int color) {
		g.text(font, text, cx - font.width(text) / 2, y, color, false);
	}

	/** Botão com cara de papel: carimbo na cor de destaque; desativado, só o contorno apagado. */
	private void paperButton(GuiGraphicsExtractor g, int mx, int my, int x, int y, int w, int h, String label,
			boolean enabled, int accent, Runnable action) {
		boolean hover = enabled && ShopUi.inside(mx, my, x, y, w, h);
		if (enabled) {
			g.fill(x, y, x + w, y + h, hover ? Theme.scale(accent, 1.25) | 0xFF000000 : accent);
			buttonLabel(g, label, x, y, w, h, PAPER);
			ui.area(x, y, w, h, action);
		} else {
			g.fill(x, y, x + w, y + h, INK_FAINT);
			g.fill(x + 1, y + 1, x + w - 1, y + h - 1, PAPER_DARK);
			buttonLabel(g, label, x, y, w, h, INK_FAINT);
		}
	}

	/** Texto do botão centralizado; se não couber, desliza dentro do botão. */
	private void buttonLabel(GuiGraphicsExtractor g, String label, int x, int y, int w, int h, int color) {
		int ty = y + (h - 8) / 2 + 1;
		if (font.width(label) <= w - 4) {
			centered(g, label, x + w / 2, ty, color);
		} else {
			com.cmsj.client.ScrollText.draw(g, font, label, w - 4, x + 2, ty, color, false);
		}
	}

	private void sectionTitle(GuiGraphicsExtractor g, String text, int x, int y) {
		g.text(font, text, x, y, RED, false);
		g.fill(x, y + 9, x + font.width(text), y + 10, RED);
	}

	private void paywall(GuiGraphicsExtractor g, int mx, int my, int x, int y, int w, int h) {
		// "Texto borrado" e o botão para comprar.
		for (int i = 0; i < h - 34 && i < 60; i += 7) {
			int lw = (int) (w * (0.55 + 0.4 * ((i * 37) % 10) / 10.0));
			g.fill(x, y + i, x + lw, y + i + 3, 0x22000000);
		}
		int by = y + Math.min(h, 66) - 30;
		centered(g, Lang.t("Só na edição completa", "Full edition only"), x + w / 2, by, INK);
		int bw = Math.min(w - 10, 150);
		boolean can = !pending && view.wallet() >= view.price();
		paperButton(g, mx, my, x + (w - bw) / 2, by + 12, bw, 14,
				can ? Lang.t("Comprar edição — ", "Buy edition — ") + Economy.format(view.price())
						: Lang.t("Falta no bolso", "Not enough cash"), can, GREEN, () -> {
					pending = true;
					ClientPlayNetworking.send(new NewsPayloads.Action(NewsPayloads.OP_BUY_EDITION, 0));
				});
	}

	private void moverLine(GuiGraphicsExtractor g, int x, int y, int w, NewsData.Mover m) {
		boolean up = m.change() >= 0;
		pair(g, x, y, w, (up ? "▲ " : "▼ ") + itemName(m.id()), pct(m.change()), up ? GREEN : RED);
	}

	private void pair(GuiGraphicsExtractor g, int x, int y, int w, String label, String value, int valueColor) {
		int vw = font.width(value);
		com.cmsj.client.ScrollText.draw(g, font, label, w - vw - 4, x, y, INK, false);
		g.text(font, value, x + w - vw, y, valueColor, false);
	}

	private int listing(GuiGraphicsExtractor g, int mx, int my, int x, int y, int w, NewsPayloads.Listing l, String tag, int tagColor) {
		g.item(l.stack(), x, y);
		com.cmsj.client.ScrollText.draw(g, font, l.stack().getHoverName().getString(), w - 18, x + 18, y, INK, false);
		String line = Economy.format(l.price()) + " • ";
		g.text(font, line, x + 18, y + 9, INK_SOFT, false);
		com.cmsj.client.ScrollText.draw(g, font, tag, w - 18 - font.width(line), x + 18 + font.width(line), y + 9, tagColor, false);
		if (ShopUi.inside(mx, my, x, y, 16, 16)) {
			g.setTooltipForNextFrame(font, l.stack(), mx, my);
		}
		return y + 20;
	}

	private static MarketEvent parseEvent(String name) {
		try {
			return name == null || name.isEmpty() ? null : MarketEvent.valueOf(name);
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	private static String categoryLabel(String name) {
		try {
			return MarketCategory.valueOf(name).label();
		} catch (IllegalArgumentException e) {
			return name;
		}
	}

	private static String itemName(String id) {
		Identifier key = Identifier.tryParse(id);
		return key == null ? id : new ItemStack(BuiltInRegistries.ITEM.getValue(key)).getHoverName().getString();
	}

	/** +12,3% */
	private static String pct(double change) {
		String s = String.format(java.util.Locale.ROOT, "%.1f", Math.abs(change) * 100);
		return (change >= 0 ? "+" : "-") + (Lang.en() ? s : s.replace('.', ',')) + "%";
	}

	/** 1,25% */
	private static String pct2(double fraction) {
		String s = String.format(java.util.Locale.ROOT, "%.2f", fraction * 100);
		return (Lang.en() ? s : s.replace('.', ',')) + "%";
	}

	// ------------------------------------------------------------------ entrada

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && ui.click(event.x(), event.y())) {
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double sx, double sy) {
		int[] a = showcaseArea;
		if (page == 1 && a != null && ShopUi.inside(mx, my, a[0], a[1], a[2], a[3])) {
			showcaseScroll += sy < 0 ? 1 : -1;
			return true;
		}
		page = sy < 0 ? 1 : 0;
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
