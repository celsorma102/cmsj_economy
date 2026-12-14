package com.cmsj.client.market;

import com.cmsj.client.Theme;
import com.cmsj.Lang;
import com.cmsj.career.CareerLevels;
import com.cmsj.contract.ReputationLevel;
import com.cmsj.economy.Economy;
import com.cmsj.market.MarketCategory;
import com.cmsj.market.MarketEngine;
import com.cmsj.market.MarketMath;
import com.cmsj.network.FirmPayloads;
import com.cmsj.network.LandPayloads;
import com.cmsj.network.MarketPayloads;
import com.cmsj.network.MarketPayloads.ItemRow;
import com.cmsj.network.MarketPayloads.OfferRow;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.ItemEnchantments;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static com.cmsj.client.Theme.*;

/**
 * Tela do mercado. Tudo é desenhado à mão (painéis, abas, grade, gráfico), sem os botões padrão
 * do jogo, para ter um visual próprio. Os cliques são tratados por "áreas clicáveis" registradas
 * a cada quadro.
 */
public class MarketScreen extends Screen {
	// ---------------------------------------------------------------- cores (ARGB)
	/** Texto dos botões: claro sobre o fundo escurecido da cor do botão. */

	// ---------------------------------------------------------------- layout
	private static final int W = 440;
	private static final int H = 270;
	/** Distância do topo da janela até o começo do conteúdo (cabeçalho + grupos + sub-abas). */
	private static final int BODY_TOP = 56;
	private static final int CELL = 24;
	private static final int COLS = 6;
	private static final int SIDEBAR_W = 92;
	private static final int DETAIL_W = 174;
	private static final int ROW_H = 16;

	private static final Locale PT_BR = Locale.forLanguageTag("pt-BR");

	/** Grupos da barra de cima; cada um tem suas sub-abas. */
	private enum Group {
		MARKET, BUSINESS, FINANCE, LAND
	}

	/**
	 * Telas. A ordem dos primeiros valores é o número de aba que o servidor manda (o Caixa abre no
	 * Banco = 5): novas telas entram sempre no fim.
	 */
	private enum Mode {
		BUY(Group.MARKET), SELL(Group.MARKET), OFFERS(Group.MARKET), CONTRACTS(Group.BUSINESS),
		CAREER(Group.BUSINESS), BANK(Group.FINANCE), STOCKS(Group.FINANCE), SHOPS(Group.BUSINESS),
		LICENSES(Group.BUSINESS), FIXED_INCOME(Group.FINANCE), INSURANCE(Group.FINANCE), LAND_MAP(Group.LAND),
		LAND_MINE(Group.LAND), COMPANY(Group.BUSINESS), TAXES(Group.FINANCE),
		TRANSFER(Group.FINANCE), LAND_UPGRADES(Group.LAND), LAND_TRAVEL(Group.LAND);

		final Group group;

		Mode(Group group) {
			this.group = group;
		}

		/** Abas com grade de itens, busca e painel de detalhes. */
		boolean isMarket() {
			return this == BUY || this == SELL;
		}
	}

	/** Última sub-aba usada em cada grupo, para voltar a ela ao clicar no grupo. */
	private final java.util.EnumMap<Group, Mode> lastInGroup = new java.util.EnumMap<>(java.util.Map.of(
			Group.MARKET, Mode.BUY, Group.BUSINESS, Mode.CONTRACTS, Group.FINANCE, Mode.BANK, Group.LAND, Mode.LAND_MAP));

	private record Hotspot(int x, int y, int w, int h, Runnable action) {
		boolean contains(double mx, double my) {
			return mx >= x && mx < x + w && my >= y && my < y + h;
		}
	}

	private MarketPayloads.Snapshot data;
	private long snapshotTime;
	private final Map<String, ItemStack> stacks = new HashMap<>();
	/** Áreas clicáveis montadas no quadro atual; só viram as "valendo" quando o quadro termina. */
	private List<Hotspot> building = new ArrayList<>();
	private volatile List<Hotspot> hotspots = List.of();

	private Mode mode = Mode.BUY;
	private MarketCategory category = null; // null = todas
	private String selectedId;
	private int quantity = 1;
	private int scrollRow;
	private boolean pending;
	private int refreshTimer;

	private String status = "";
	private int statusKind;
	private long statusTime;

	private EditBox search;
	/** Valor digitado na aba Banco. */
	private EditBox amountBox;
	private int left;
	private int top;

	public MarketScreen(MarketPayloads.Snapshot snapshot) {
		super(Component.literal(Lang.tr("Mercado")));
		onSnapshot(snapshot);
		if (snapshot.tab() < 0) {
			mode = startMode();
		}
		lastInGroup.put(mode.group, mode);
	}

	/** Aba inicial escolhida pelo jogador. */
	private static Mode startMode() {
		return switch (prefs().start) {
			case MARKET -> Mode.BUY;
			case COMPANY -> Mode.COMPANY;
			case SHOPS -> Mode.SHOPS;
			case LAST -> {
				for (Mode m : Mode.values()) {
					if (m.name().equals(prefs().lastTab)) {
						yield m;
					}
				}
				yield Mode.BUY;
			}
		};
	}

	@Override
	public void removed() {
		super.removed();
		if (!mode.name().equals(prefs().lastTab)) {
			prefs().lastTab = mode.name();
			save();
		}
	}

	// ---------------------------------------------------------------- dados

	public void onSnapshot(MarketPayloads.Snapshot snapshot) {
		this.data = snapshot;
		if (snapshot.tab() >= 0 && snapshot.tab() < Mode.values().length) {
			if (search == null) {
				mode = Mode.values()[snapshot.tab()];
			} else {
				setMode(Mode.values()[snapshot.tab()]);
			}
		}
		this.snapshotTime = System.currentTimeMillis();
		this.pending = false;
		for (ItemRow row : snapshot.items()) {
			stacks.computeIfAbsent(row.id(), id -> {
				Identifier key = Identifier.tryParse(id);
				return key == null ? ItemStack.EMPTY : new ItemStack(BuiltInRegistries.ITEM.getValue(key));
			});
		}
		if (snapshot.messageKind() != 0) {
			status = snapshot.message();
			statusKind = snapshot.messageKind();
			statusTime = System.currentTimeMillis();
			if (travelling) {
				travelling = false;
				if (snapshot.messageKind() == 1) {
					net.minecraft.client.Minecraft.getInstance().execute(this::onClose); // chegou: mostra o lugar
				}
			}
			if (minecraft != null) {
				minecraft.getSoundManager().play(snapshot.messageKind() == 1
						? SimpleSoundInstance.forUI(net.minecraft.core.Holder.direct(SoundEvents.EXPERIENCE_ORB_PICKUP), 1.25f, 0.6f)
						: SimpleSoundInstance.forUI(net.minecraft.core.Holder.direct(SoundEvents.VILLAGER_NO), 1.0f, 0.5f));
			}
		}
		clampQuantity();
	}

	private ItemRow row(String id) {
		if (id == null) {
			return null;
		}
		for (ItemRow row : data.items()) {
			if (row.id().equals(id)) {
				return row;
			}
		}
		return null;
	}

	private ItemStack stack(ItemRow row) {
		return stacks.getOrDefault(row.id(), ItemStack.EMPTY);
	}

	private Item item(ItemRow row) {
		return stack(row).getItem();
	}

	private int owned(ItemRow row) {
		if (minecraft == null || minecraft.player == null) {
			return 0;
		}
		return MarketEngine.countSellable(minecraft.player.getInventory(), item(row));
	}

	private int space(ItemRow row) {
		if (minecraft == null || minecraft.player == null) {
			return 0;
		}
		Inventory inventory = minecraft.player.getInventory();
		return MarketEngine.inventorySpace(inventory, item(row));
	}

	/** Maior quantidade que faz sentido negociar agora. */
	private int maxQuantity(ItemRow row) {
		if (row == null) {
			return 1;
		}
		if (mode == Mode.SELL) {
			return Math.max(1, owned(row));
		}
		int cap = Math.min(MarketEngine.MAX_TRADE, space(row));
		return Math.max(1, MarketMath.maxAffordable(row.buyPrice(), row.unitFactor(), data.balance(), cap));
	}

	private void clampQuantity() {
		ItemRow row = row(selectedId);
		quantity = Math.clamp(quantity, 1, Math.max(1, maxQuantity(row)));
	}

	/** Preço que importa na aba atual: o de venda em "Vender", o de compra nas outras. */
	private double viewPrice(ItemRow row) {
		return mode == Mode.SELL ? row.sellPrice() : row.buyPrice();
	}

	/**
	 * Quanto o preço da aba vale em relação ao preço justo (o que o histórico guarda): já inclui spread,
	 * desconto de reputação e bônus de venda da carreira.
	 */
	private double viewFactor(ItemRow row) {
		return row.midPrice() <= 0 ? 1.0 : viewPrice(row) / row.midPrice();
	}

	/** Preço base convertido para o preço da aba. */
	private double viewBase(ItemRow row) {
		return row.basePrice() * viewFactor(row);
	}

	/** Histórico de 48h no preço da aba; o último ponto é o preço de agora (já com suas negociações). */
	private float[] viewHistory(ItemRow row) {
		float[] h = row.history();
		double factor = viewFactor(row);
		float[] out = new float[Math.max(h.length, 1)];
		for (int i = 0; i < h.length; i++) {
			out[i] = (float) (h[i] * factor);
		}
		out[out.length - 1] = (float) viewPrice(row);
		return out;
	}

	/** Variação nas últimas 24 horas de jogo no preço da aba, em fração (0.05 = +5%). */
	private double change24(ItemRow row) {
		float[] h = row.history();
		if (h.length < 2) {
			return 0;
		}
		double past = h[Math.max(0, h.length - 25)] * viewFactor(row);
		return past <= 0 ? 0 : (viewPrice(row) - past) / past;
	}

	private String name(ItemRow row) {
		return stack(row).getHoverName().getString();
	}

	/** Chegou na troca mais recente da vitrine. */
	private boolean isNew(ItemRow row) {
		return row.forSale() && row.hoursListed() < MarketEngine.STOCK_ROTATION_HOURS;
	}

	private List<ItemRow> visibleRows() {
		String query = search == null ? "" : search.getValue().trim().toLowerCase(PT_BR);
		List<ItemRow> rows = new ArrayList<>();
		for (ItemRow row : data.items()) {
			if (category != null && row.category() != category.ordinal()) {
				continue;
			}
			if (!query.isEmpty() && !name(row).toLowerCase(PT_BR).contains(query) && !row.id().contains(query)) {
				continue;
			}
			if (mode == Mode.SELL && owned(row) <= 0) {
				continue;
			}
			if (mode == Mode.BUY && !row.forSale() && !row.upcoming()) {
				continue; // só o que está na vitrine agora (e o que chega, com a prévia da carreira)
			}
			rows.add(row);
		}
		if (mode == Mode.BUY) {
			rows.sort(Comparator.comparing((ItemRow r) -> !r.forSale())); // os que chegam vão para o fim
		}
		if (mode == Mode.SELL) {
			// Na venda, o que vale mais aparece primeiro.
			rows.sort(Comparator.comparingDouble((ItemRow r) -> -r.sellPrice() * owned(r)));
		}
		return rows;
	}

	// ---------------------------------------------------------------- ciclo de vida

	@Override
	protected void init() {
		left = Math.max(0, (width - W) / 2);
		top = Math.max(0, (height - H) / 2);
		String previous = search == null ? "" : search.getValue();
		search = new EditBox(font, left, top, 100, 14, Component.literal(Lang.tr("Buscar")));
		search.setHint(Component.literal(Lang.tr("Buscar...")));
		search.setMaxLength(40);
		search.setValue(previous);
		search.setResponder(value -> {
			scrollRow = 0;
			stockScroll = 0;
		});
		addRenderableWidget(search);

		String previousAmount = amountBox == null ? "" : amountBox.getValue();
		amountBox = new EditBox(font, left, top, 90, 14, Component.literal(Lang.tr("Valor")));
		amountBox.setHint(Component.literal(Lang.tr("ex.: 150,50")));
		amountBox.setMaxLength(16);
		amountBox.setValue(previousAmount);
		addRenderableWidget(amountBox);

		String previousFriend = friendBox == null ? "" : friendBox.getValue();
		friendBox = new EditBox(font, left, top, 120, 14, Component.literal(Lang.t("Jogador", "Player")));
		friendBox.setHint(Component.literal(Lang.t("nome do jogador", "player name")));
		friendBox.setMaxLength(16);
		friendBox.setValue(previousFriend);
		addRenderableWidget(friendBox);

		offerSalaryBox = offerBox(offerSalaryBox, Lang.t("Salário", "Salary"));
		offerPenaltyBox = offerBox(offerPenaltyBox, Lang.t("Multa", "Penalty"));

		String previousFirm = firmNameBox == null ? "" : firmNameBox.getValue();
		firmNameBox = new EditBox(font, left, top, 150, 14, Component.literal(Lang.t("Nome da empresa", "Company name")));
		firmNameBox.setHint(Component.literal(Lang.t("nome da empresa", "company name")));
		firmNameBox.setMaxLength(com.cmsj.firm.FirmEngine.NAME_MAX);
		firmNameBox.setValue(previousFirm);
		addRenderableWidget(firmNameBox);

		String previousWelcome = welcomeBox == null ? "" : welcomeBox.getValue();
		welcomeBox = new EditBox(font, left, top, 150, 14, Component.literal(Lang.t("Mensagem", "Message")));
		welcomeBox.setHint(Component.literal(Lang.t("mensagem de entrada", "entry message")));
		welcomeBox.setMaxLength(com.cmsj.land.LandUpgrades.TEXT_MAX);
		welcomeBox.setValue(previousWelcome);
		welcomeBox.setVisible(false);
		addRenderableWidget(welcomeBox);
		placeWidgets();
	}

	@Override
	public void tick() {
		super.tick();
		// Atualiza os preços enquanto a tela está aberta.
		if (++refreshTimer >= 40 && !pending) {
			refreshTimer = 0;
			ClientPlayNetworking.send(new MarketPayloads.RequestMarket(false));
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	// ---------------------------------------------------------------- desenho

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) {
		int mouseX = g.mouseX();
		int mouseY = g.mouseY();
		building = new ArrayList<>();
		List<Runnable> tooltips = new ArrayList<>();

		g.fill(left - 1, top - 1, left + W + 1, top + H + 1, C_BORDER);
		g.fill(left, top, left + W, top + H, C_BG);

		drawHeader(g, mouseX, mouseY);
		drawModeTabs(g, mouseX, mouseY);

		int bodyTop = top + BODY_TOP;
		int bodyBottom = top + H - 26;
		if (mode == Mode.OFFERS) {
			drawOffers(g, mouseX, mouseY, bodyTop, bodyBottom, tooltips);
		} else if (mode == Mode.CONTRACTS) {
			drawContracts(g, mouseX, mouseY, bodyTop, bodyBottom, tooltips);
		} else if (mode == Mode.CAREER) {
			drawCareer(g, mouseX, mouseY, bodyTop, bodyBottom, tooltips);
		} else if (mode == Mode.BANK) {
			drawBank(g, mouseX, mouseY, bodyTop, bodyBottom, tooltips);
		} else if (mode == Mode.STOCKS) {
			drawStocks(g, mouseX, mouseY, bodyTop, bodyBottom, tooltips);
		} else if (mode == Mode.SHOPS) {
			drawShops(g, mouseX, mouseY, bodyTop, bodyBottom, tooltips);
		} else if (mode == Mode.LICENSES) {
			drawLicenses(g, mouseX, mouseY, bodyTop, bodyBottom, tooltips);
		} else if (mode == Mode.FIXED_INCOME) {
			drawFixedIncome(g, mouseX, mouseY, bodyTop, bodyBottom, tooltips);
		} else if (mode == Mode.INSURANCE) {
			drawInsurance(g, mouseX, mouseY, bodyTop, bodyBottom, tooltips);
		} else if (mode == Mode.LAND_MAP) {
			drawLandMap(g, mouseX, mouseY, bodyTop, bodyBottom, tooltips);
		} else if (mode == Mode.LAND_MINE) {
			drawMyLand(g, mouseX, mouseY, bodyTop, bodyBottom, tooltips);
		} else if (mode == Mode.LAND_UPGRADES) {
			drawLandUpgrades(g, mouseX, mouseY, bodyTop, bodyBottom, tooltips);
		} else if (mode == Mode.LAND_TRAVEL) {
			drawTravel(g, mouseX, mouseY, bodyTop, bodyBottom, tooltips);
		} else if (mode == Mode.COMPANY) {
			drawFirm(g, mouseX, mouseY, bodyTop, bodyBottom, tooltips);
		} else if (mode == Mode.TAXES) {
			drawTaxes(g, mouseX, mouseY, bodyTop, bodyBottom, tooltips);
		} else if (mode == Mode.TRANSFER) {
			drawTransfer(g, mouseX, mouseY, bodyTop, bodyBottom, tooltips);
		} else {
			drawSidebar(g, mouseX, mouseY, bodyTop);
			drawGrid(g, mouseX, mouseY, bodyTop, bodyBottom, tooltips);
			drawDetail(g, mouseX, mouseY, bodyTop, bodyBottom);
		}
		drawFooter(g);
		hotspots = building;

		super.extractRenderState(g);
		tooltips.forEach(Runnable::run);
	}

	private void drawHeader(GuiGraphicsExtractor g, int mx, int my) {
		g.text(font, Lang.tr("$ MERCADO CMSJ"), left + 8, top + 7, C_ACCENT, !isLight());

		// Bolso (compra no mercado, some ao morrer) e conta corrente (segura).
		String account = Economy.format(data.bank().account());
		int ax = left + W - 8 - font.width(account);
		g.text(font, account, ax, top + 7, C_GREEN, !isLight());
		ax -= font.width(Lang.tr("Conta")) + 4;
		g.text(font, Lang.tr("Conta"), ax, top + 7, C_MUTED, false);
		String wallet = Economy.format(data.balance());
		int wx = ax - 10 - font.width(wallet);
		g.text(font, wallet, wx, top + 7, C_GOLD, !isLight());
		int lx = wx - 4 - font.width(Lang.tr("Bolso"));
		g.text(font, Lang.tr("Bolso"), lx, top + 7, C_MUTED, false);
		if (my >= top + 4 && my < top + 18 && mx >= lx && mx < left + W - 8) {
			g.setComponentTooltipForNextFrame(font, List.of(
					Component.literal(Lang.tr("Bolso: compra no mercado e nas ações.")).withColor(tip(C_GOLD)),
					Component.literal(Lang.t("Se você morrer, " + rate(com.cmsj.data.EconomySettings.bank().deathLoss()) + " do bolso some!", "If you die, you lose " + rate(com.cmsj.data.EconomySettings.bank().deathLoss()) + " of your pocket!")).withColor(tip(C_RED)),
					Component.literal(Lang.tr("Conta corrente: segura. Deposite e saque na aba Banco.")).withColor(tip(C_GREEN))), mx, my);
		}

		long hours = data.totalHours();
		String clock = Lang.tr("Dia ") + (hours / MarketEngine.HOURS_PER_DAY + 1) + " • "
				+ String.format("%02dh", hours % MarketEngine.HOURS_PER_DAY);
		// Relógio logo depois do título, para sobrar espaço para os saldos à direita.
		int clockX = left + 8 + font.width(Lang.tr("$ MERCADO CMSJ")) + 14;
		int cw = font.width(clock);
		g.text(font, clock, clockX, top + 7, C_MUTED, false);

		// Barra fina até a próxima atualização de preços.
		long elapsedMs = System.currentTimeMillis() - snapshotTime;
		double ticks = data.hourTicks() + elapsedMs / 50.0;
		double progress = Math.clamp(ticks / MarketEngine.TICKS_PER_HOUR, 0.0, 1.0);
		int barX = clockX;
		int barW = Math.max(40, cw);
		g.fill(barX, top + 17, barX + barW, top + 18, C_PANEL_2);
		g.fill(barX, top + 17, barX + (int) (barW * progress), top + 18, C_ACCENT);

		// Jornal do dia.
		String paper = Lang.t("Jornal", "News");
		int pw = font.width(paper) + 10;
		miniButton(g, mx, my, barX + barW + 8, top + 5, pw, paper, true, C_GOLD, () ->
				ClientPlayNetworking.send(new com.cmsj.news.NewsPayloads.Action(com.cmsj.news.NewsPayloads.OP_OPEN, 0)));
		if (mx >= barX && mx < barX + barW && my >= top + 14 && my < top + 20) {
			g.setTooltipForNextFrame(font, Component.literal(Lang.tr("Próxima atualização de preços")), mx, my);
		}
	}

	private void drawModeTabs(GuiGraphicsExtractor g, int mx, int my) {
		// Grupos.
		int x = left + 8;
		boolean overdue = data.bank().loans().stream().anyMatch(l -> l.overdueHours() > 0);
		x += groupTab(g, mx, my, x, Lang.t("Mercado", "Market") + (data.auctions().isEmpty() ? "" : " ⚖"), Group.MARKET, C_GREEN) + 3;
		x += groupTab(g, mx, my, x, Lang.t("Negócios", "Business"), Group.BUSINESS, C_BLUE) + 3;
		x += groupTab(g, mx, my, x, Lang.t("Finanças", "Finance") + (overdue ? " !" : ""), Group.FINANCE, C_GOLD) + 3;
		groupTab(g, mx, my, x, Lang.t("Terras", "Land") + (data.land().owed() > 0 ? " !" : ""), Group.LAND, C_PURPLE);
		// Personalização, no canto direito da linha dos grupos.
		int gx = left + W - 8 - 18;
		int gy = top + 22;
		boolean gearHover = mx >= gx && mx < gx + 18 && my >= gy && my < gy + 16;
		g.fill(gx, gy, gx + 18, gy + 16, gearHover ? C_HOVER : C_PANEL);
		Theme.centered(g, font, "⚙", gx + 9, gy + 4, gearHover ? C_TEXT : C_MUTED);
		building.add(new Hotspot(gx, gy, 18, 16, () -> minecraft.gui.setScreen(new com.cmsj.client.PersonalizeScreen(this))));
		if (gearHover) {
			g.setTooltipForNextFrame(font, Component.literal(Lang.t("Personalizar telas", "Customize screens")), mx, my);
		}
		// Linha das sub-abas, colada embaixo do grupo ativo.
		int sy = top + 40;
		g.fill(left + 8, sy - 2, left + W - 8, sy + 12, C_PANEL_2);
		int sx = left + 10;
		switch (mode.group) {
			case MARKET -> {
				sx += modeTab(g, mx, my, sx, sy, Lang.tr("Comprar"), Mode.BUY) + 2;
				sx += modeTab(g, mx, my, sx, sy, Lang.tr("Vender"), Mode.SELL) + 2;
				modeTab(g, mx, my, sx, sy, Lang.tr("Ofertas") + " " + (data.offers().size() + data.auctions().size()), Mode.OFFERS);
			}
			case BUSINESS -> {
				var lic = com.cmsj.data.EconomySettings.licenses();
				sx += modeTab(g, mx, my, sx, sy, Lang.tr("Contratos ") + data.contracts().active().size(), Mode.CONTRACTS) + 2;
				sx += modeTab(g, mx, my, sx, sy, Lang.tr("Carreira ") + data.career().level(), Mode.CAREER) + 2;
				sx += modeTab(g, mx, my, sx, sy, Lang.tr("Lojas ") + data.career().shops().size(), Mode.SHOPS) + 2;
				sx += modeTab(g, mx, my, sx, sy, Lang.t("Licenças ", "Licenses ") + data.bank().licenses().size() + "/" + lic.maxActive(), Mode.LICENSES) + 2;
				var firm = data.firm();
				boolean alert = firm.landOwed() > 0 || !firm.receivedInvites().isEmpty();
				modeTab(g, mx, my, sx, sy, Lang.t("Empresa", "Company") + (alert ? " !" : ""), Mode.COMPANY);
			}
			case FINANCE -> {
				sx += modeTab(g, mx, my, sx, sy, Lang.tr("Banco"), Mode.BANK) + 2;
				sx += modeTab(g, mx, my, sx, sy, Lang.t("Renda fixa ", "Fixed income ") + data.bank().investments().size(), Mode.FIXED_INCOME) + 2;
				sx += modeTab(g, mx, my, sx, sy, Lang.t("Seguro", "Insurance") + (data.bank().insurancePlan() >= 0 ? " ✔" : ""), Mode.INSURANCE) + 2;
				sx += modeTab(g, mx, my, sx, sy, Lang.tr("Ações"), Mode.STOCKS) + 2;
				sx += modeTab(g, mx, my, sx, sy, Lang.t("Transferir", "Transfer"), Mode.TRANSFER) + 2;
				int move = data.tax().lastMove();
				modeTab(g, mx, my, sx, sy, Lang.t("Impostos", "Taxes") + (move > 0 ? " ▲" : move < 0 ? " ▼" : ""), Mode.TAXES);
			}
			case LAND -> {
				sx += modeTab(g, mx, my, sx, sy, Lang.t("Mapa", "Map"), Mode.LAND_MAP) + 2;
				sx += modeTab(g, mx, my, sx, sy, Lang.t("Meus terrenos ", "My plots ") + data.land().plots().size(), Mode.LAND_MINE) + 2;
				sx += modeTab(g, mx, my, sx, sy, Lang.t("Melhorias", "Upgrades"), Mode.LAND_UPGRADES) + 2;
				modeTab(g, mx, my, sx, sy, Lang.t("Viagens ", "Travel ") + data.land().travels().size(), Mode.LAND_TRAVEL);
			}
		}
	}

	private int groupTab(GuiGraphicsExtractor g, int mx, int my, int x, String label, Group group, int accent) {
		int w = font.width(label) + 16;
		int y = top + 22;
		boolean active = mode.group == group;
		boolean hover = mx >= x && mx < x + w && my >= y && my < y + 16;
		g.fill(x, y, x + w, y + 16, active ? C_PANEL_2 : hover ? C_HOVER : C_PANEL);
		if (active) {
			g.fill(x, y, x + w, y + 2, tab(accent));
		}
		g.text(font, label, x + 8, y + 5, active ? C_TEXT : C_MUTED, false);
		building.add(new Hotspot(x, y, w, 16, () -> setMode(lastInGroup.get(group))));
		return w;
	}

	private EditBox offerBox(EditBox previous, String name) {
		EditBox box = new EditBox(font, left, top, 80, 14, Component.literal(name));
		box.setHint(Component.literal(Lang.tr("ex.: 150,50")));
		box.setMaxLength(12);
		box.setValue(previous == null ? "" : previous.getValue());
		box.setVisible(false);
		addRenderableWidget(box);
		return box;
	}

	private int modeTab(GuiGraphicsExtractor g, int mx, int my, int x, int y, String label, Mode tabMode) {
		return subTab(g, mx, my, x, y, label, mode == tabMode, () -> setMode(tabMode));
	}

	/** Posiciona a busca e o campo de valor conforme a aba. */
	private void placeWidgets() {
		if (search == null || amountBox == null) {
			return;
		}
		int bodyTop = top + BODY_TOP;
		if (mode.isMarket()) {
			search.setX(left + 8 + SIDEBAR_W + 6 + 1);
			search.setY(bodyTop + 1);
			search.setWidth(COLS * CELL + 4);
		} else if (mode == Mode.STOCKS) {
			search.setX(left + 8 + 118);
			search.setY(bodyTop + 1);
			search.setWidth(STOCK_LIST_W - 120);
		} else if (mode == Mode.TRANSFER) {
			search.setX(left + 8 + 28);
			search.setY(bodyTop + 2);
			search.setWidth(TRANSFER_LIST_W - 34);
		}
		search.setVisible(mode.isMarket() || mode == Mode.STOCKS || mode == Mode.TRANSFER);
		boolean inFirm = data.firm().firmId() >= 0;
		boolean firmBoss = inFirm && com.cmsj.firm.FirmData.isBoss(data.firm().myRole());
		amountBox.setWidth(90);
		if (mode == Mode.FIXED_INCOME) {
			amountBox.setX(left + 8 + 50);
			amountBox.setY(bodyTop + 4);
		} else if (mode == Mode.COMPANY) {
			amountBox.setX(left + 8 + FIRM_LIST_W + 12);
			amountBox.setY(bodyTop + 20 + 51);
			amountBox.setWidth(W - 16 - FIRM_LIST_W - 6 - 12 - 44 * 2 - 6);
		} else if (mode == Mode.TRANSFER) {
			amountBox.setX(left + 8 + TRANSFER_LIST_W + 6 + 6 + 44);
			amountBox.setY(bodyTop + 33);
			amountBox.setWidth(W - 16 - TRANSFER_LIST_W - 6 - 12 - 44);
		} else {
			amountBox.setX(left + 8 + 44);
			amountBox.setY(bodyTop + 74);
		}
		amountBox.setVisible(mode == Mode.TRANSFER || mode == Mode.BANK || mode == Mode.FIXED_INCOME || (mode == Mode.COMPANY && inFirm));
		if (friendBox != null) {
			if (mode == Mode.COMPANY) {
				friendBox.setX(left + 8 + 4);
				friendBox.setY(top + H - 26 - 17);
				friendBox.setWidth(FIRM_LIST_W - 8 - 62);
			} else {
				friendBox.setX(left + 8 + LAND_LIST_W + 12);
				friendBox.setY(bodyTop + 98);
				friendBox.setWidth(W - 16 - LAND_LIST_W - 6 - 12 - 62);
			}
			friendBox.setVisible(mode == Mode.LAND_MINE
					|| (mode == Mode.COMPANY && firmBoss && firmTab == FIRM_TAB_MEMBERS && !firmSubPicker
							&& offerName == null && !showRenewal(data.firm())));
		}
		if (offerSalaryBox != null) {
			boolean form = mode == Mode.COMPANY && inFirm && offerName != null && !firmSubPicker;
			offerSalaryBox.setPosition(left + 8 + 62, bodyTop + 20 + 37);
			offerPenaltyBox.setPosition(left + 8 + 62, bodyTop + 20 + 91);
			offerSalaryBox.setVisible(form);
			offerPenaltyBox.setVisible(form && offerDays > 0);
		}
		if (firmNameBox != null) {
			firmNameBox.setX(left + 8 + 40);
			firmNameBox.setY(bodyTop + 18);
			firmNameBox.setVisible(mode == Mode.COMPANY && !inFirm);
		}
		if (welcomeBox != null && mode != Mode.LAND_UPGRADES) {
			welcomeBox.setVisible(false);
			welcomeFor = "";
		}
	}

	private void setMode(Mode newMode) {
		if (mode != newMode) {
			mode = newMode;
			lastInGroup.put(newMode.group, newMode);
			scrollRow = 0;
			quantity = 1;
			placeWidgets();
			if (newMode == Mode.SELL) {
				ItemRow row = row(selectedId);
				if (row != null && owned(row) <= 0) {
					selectedId = null;
				}
			}
		}
	}

	private void drawSidebar(GuiGraphicsExtractor g, int mx, int my, int y) {
		int x = left + 8;
		g.fill(x, y, x + SIDEBAR_W, y + ROW_H * (MarketCategory.values().length + 1) + 4, C_PANEL);
		categoryRow(g, mx, my, x, y + 2, null, "Todos", new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse("minecraft:emerald"))));
		int i = 1;
		for (MarketCategory c : MarketCategory.values()) {
			ItemStack icon = new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(c.icon)));
			categoryRow(g, mx, my, x, y + 2 + i * ROW_H, c, c.label(), icon);
			i++;
		}

		// Resumo da vitrine embaixo das categorias, em duas linhas para não encavalar.
		if (mode == Mode.BUY) {
			int forSale = 0;
			int fresh = 0;
			for (ItemRow row : data.items()) {
				if (row.forSale()) {
					forSale++;
					if (isNew(row)) {
						fresh++;
					}
				}
			}
			int ty = y + ROW_H * (MarketCategory.values().length + 1) + 6;
			g.text(font, forSale + Lang.tr(" à venda"), x + 3, ty, C_MUTED, false);
			if (fresh > 0) {
				String text = "+" + fresh + Lang.tr(" novos");
				g.text(font, text, x + SIDEBAR_W - 3 - font.width(text), ty, C_GREEN, false);
			}
			int next = MarketEngine.hoursToRotation(data.totalHours());
			g.text(font, Lang.tr("Troca em ") + next + "h", x + 3, ty + 10, C_DISABLED, false);
			if (mx >= x && mx < x + SIDEBAR_W && my >= ty - 2 && my < ty + 20) {
				g.setComponentTooltipForNextFrame(font, List.of(
						Component.literal(Lang.tr("A vitrine troca a cada ") + MarketEngine.STOCK_ROTATION_HOURS + Lang.tr("h de jogo:")),
						Component.literal(Lang.tr("alguns itens saem e outros chegam.")).withColor(tip(C_MUTED)),
						Component.literal(Lang.tr("Próxima troca em ") + next + "h.").withColor(tip(C_MUTED))), mx, my);
			}
		}
	}

	private void categoryRow(GuiGraphicsExtractor g, int mx, int my, int x, int y, MarketCategory c, String label, ItemStack icon) {
		boolean active = category == c;
		boolean hover = mx >= x && mx < x + SIDEBAR_W && my >= y && my < y + ROW_H;
		if (active || hover) {
			g.fill(x + 2, y, x + SIDEBAR_W - 2, y + ROW_H, active ? C_PANEL_2 : C_HOVER);
		}
		if (active) {
			g.fill(x + 2, y, x + 4, y + ROW_H, C_GOLD);
		}
		g.item(icon, x + 6, y);
		com.cmsj.client.ScrollText.draw(g, font, label, SIDEBAR_W - 25 - 7, x + 25, y + 4, active ? C_TEXT : C_MUTED, false);

		// Seta de evento: mostra se alguma notícia está mexendo nessa categoria.
		if (c != null) {
			double strongest = 1.0;
			for (ItemRow row : data.items()) {
				if (row.category() == c.ordinal() && Math.abs(Math.log(row.eventEffect())) > Math.abs(Math.log(strongest))) {
					strongest = row.eventEffect();
				}
			}
			if (Math.abs(strongest - 1.0) > 0.02) {
				// Marcador fino na borda: não disputa espaço com nomes longos como "Ferramentas".
				g.fill(x + SIDEBAR_W - 5, y + 3, x + SIDEBAR_W - 3, y + ROW_H - 3, strongest > 1 ? C_GREEN : C_RED);
				if (hover) {
					g.setTooltipForNextFrame(font, Component.literal(Lang.tr("Evento: ") + percent(strongest - 1, true) + Lang.tr(" nos preços"))
							.withColor(tip(strongest > 1 ? C_GREEN : C_RED)), mx, my);
				}
			}
		}
		building.add(new Hotspot(x, y, SIDEBAR_W, ROW_H, () -> {
			category = c;
			scrollRow = 0;
		}));
	}

	private void drawGrid(GuiGraphicsExtractor g, int mx, int my, int y0, int y1, List<Runnable> tooltips) {
		int x0 = left + 8 + SIDEBAR_W + 6;
		int gridW = COLS * CELL;
		g.fill(x0, y0, x0 + gridW + 6, y1, C_PANEL);
		y0 += 17; // espaço da busca
		int visibleRows = (y1 - y0) / CELL;

		List<ItemRow> rows = visibleRows();
		int totalRows = (rows.size() + COLS - 1) / COLS;
		scrollRow = Math.clamp(scrollRow, 0, Math.max(0, totalRows - visibleRows));

		if (rows.isEmpty()) {
			String msg = mode == Mode.SELL ? Lang.tr("Nada para vender aqui") : Lang.tr("Nada à venda agora");
			Theme.centered(g, font, msg, x0 + gridW / 2, y0 + 20, C_MUTED);
		}

		for (int i = scrollRow * COLS; i < rows.size() && i < (scrollRow + visibleRows) * COLS; i++) {
			ItemRow row = rows.get(i);
			int idx = i - scrollRow * COLS;
			int cx = x0 + 1 + (idx % COLS) * CELL;
			int cy = y0 + 1 + (idx / COLS) * CELL;
			boolean hover = mx >= cx && mx < cx + CELL - 1 && my >= cy && my < cy + CELL - 1;
			boolean selected = row.id().equals(selectedId);

			g.fill(cx, cy, cx + CELL - 1, cy + CELL - 1, hover ? C_HOVER : C_PANEL_2);
			if (selected) {
				g.outline(cx, cy, CELL - 1, CELL - 1, C_GOLD);
			}
			ItemStack stack = stack(row);
			g.item(stack, cx + 3, cy + 3);
			if (mode == Mode.SELL) {
				g.itemDecorations(font, stack, cx + 3, cy + 3, compactCount(owned(row)));
			}

			// Barrinha de tendência embaixo do item.
			double change = change24(row);
			int trendColor = change > 0.005 ? C_GREEN : change < -0.005 ? C_RED : C_DISABLED;
			g.fill(cx + 2, cy + CELL - 3, cx + CELL - 3, cy + CELL - 2, trendColor);
			if (Math.abs(row.eventEffect() - 1.0) > 0.02) {
				g.fill(cx + CELL - 5, cy + 1, cx + CELL - 2, cy + 4, C_PURPLE);
			}
			if (mode == Mode.BUY && row.upcoming() && !row.forSale()) {
				g.fill(cx, cy, cx + CELL - 1, cy + CELL - 1, alpha(C_PANEL, 0x99)); // ainda não chegou: apagado
				g.fill(cx + 1, cy + 1, cx + 4, cy + 4, C_BLUE);
			}
			if (mode == Mode.BUY && isNew(row)) {
				g.fill(cx + 1, cy + 1, cx + 4, cy + 4, C_GREEN); // chegou na última troca
			}

			building.add(new Hotspot(cx, cy, CELL - 1, CELL - 1, () -> select(row)));
			if (hover) {
				tooltips.add(() -> g.setTooltipForNextFrame(font, rowTooltip(row),
						java.util.Optional.of(new PriceChartTooltip(viewHistory(row))), mx, my));
			}
		}

		// Barra de rolagem.
		if (totalRows > visibleRows) {
			int trackX = x0 + gridW + 2;
			int trackH = y1 - y0 - 4;
			int thumbH = Math.max(10, trackH * visibleRows / totalRows);
			int thumbY = y0 + 2 + (trackH - thumbH) * scrollRow / Math.max(1, totalRows - visibleRows);
			g.fill(trackX, y0 + 2, trackX + 3, y0 + 2 + trackH, C_PANEL_2);
			g.fill(trackX, thumbY, trackX + 3, thumbY + thumbH, C_BORDER);
		}
	}

	private List<Component> rowTooltip(ItemRow row) {
		List<Component> lines = new ArrayList<>();
		lines.add(Component.literal(name(row)));
		lines.add(Component.literal(Lang.tr("Compra: ") + (row.sellOnly() ? Lang.t("não vende", "not sold") : Economy.formatPrice(row.buyPrice()))).withColor(tip(C_GREEN)));
		lines.add(Component.literal(Lang.tr("Venda: ") + Economy.formatPrice(row.sellPrice())).withColor(tip(C_GOLD)));
		double change = change24(row);
		lines.add(Component.literal(Lang.tr("24h: ") + percent(change, true)).withColor(tip(change >= 0 ? C_GREEN : C_RED)));
		if (mode == Mode.BUY && row.forSale()) {
			lines.add(Component.literal(isNew(row) ? Lang.tr("Novo: chegou na última troca")
					: Lang.tr("À venda há ") + row.hoursListed() + "h").withColor(tip(isNew(row) ? C_GREEN : C_MUTED)));
		}
		if (row.sellOnly()) {
			lines.add(Component.literal(Lang.t("Item de progressão: só dá para vender", "Progression item: you can only sell it")).withColor(tip(C_GOLD)));
		}
		if (Math.abs(row.eventEffect() - 1.0) > 0.02) {
			lines.add(Component.literal(Lang.tr("Afetado por evento: ") + percent(row.eventEffect() - 1, true)).withColor(tip(C_PURPLE)));
		}
		for (MarketPayloads.LicenseRow license : data.bank().licenses()) {
			if (license.category() == row.category()) {
				lines.add(Component.literal(Lang.t("Licença: +", "License: +") + rate(com.cmsj.data.EconomySettings.licenses().sellBonus())
						+ Lang.t(" na venda", " when selling")).withColor(tip(C_GREEN)));
			}
		}
		return lines;
	}

	private void select(ItemRow row) {
		if (!row.id().equals(selectedId)) {
			selectedId = row.id();
			quantity = 1;
		}
	}

	private void drawDetail(GuiGraphicsExtractor g, int mx, int my, int y0, int y1) {
		int x = left + W - 8 - DETAIL_W;
		g.fill(x, y0, x + DETAIL_W, y1, C_PANEL);
		ItemRow row = row(selectedId);
		if (row == null) {
			Theme.centered(g, font, Lang.tr("Selecione um item"), x + DETAIL_W / 2, y0 + 70, C_MUTED);
			Theme.centered(g, font, mode == Mode.BUY ? Lang.tr("para ver preços e comprar") : Lang.tr("para ver preços e vender"),
					x + DETAIL_W / 2, y0 + 82, C_DISABLED);
			return;
		}
		ItemStack stack = stack(row);
		int px = x + 6;
		int w = DETAIL_W - 12;

		// Cabeçalho do item.
		g.item(stack, px, y0 + 5);
		com.cmsj.client.ScrollText.draw(g, font, name(row), w - 22, px + 21, y0 + 5, C_TEXT, false);
		g.text(font, MarketCategory.byOrdinal(row.category()).label(), px + 21, y0 + 15, C_MUTED, false);
		if (mx >= px && mx < px + 16 && my >= y0 + 5 && my < y0 + 21) {
			g.setTooltipForNextFrame(font, stack, mx, my);
		}

		// Preços.
		labelValue(g, px, y0 + 28, w, Lang.tr("Compra"), row.sellOnly() ? Lang.t("não vende", "not sold") : Economy.formatPrice(row.buyPrice()),
				row.sellOnly() ? C_DISABLED : C_GREEN);
		labelValue(g, px, y0 + 38, w, Lang.tr("Venda"), Economy.formatPrice(row.sellPrice()), C_GOLD);
		double change = change24(row);
		g.text(font, Lang.tr("24h ") + (change >= 0 ? "▲ " : "▼ ") + percent(Math.abs(change), false), px, y0 + 49,
				change >= 0 ? C_GREEN : C_RED, false);
		String base = Lang.tr("base ") + Economy.formatPrice(viewBase(row));
		g.text(font, base, px + w - font.width(base), y0 + 49, C_MUTED, false);

		// Gráfico das últimas 48 horas.
		drawChart(g, mx, my, row, px, y0 + 60, w, 44);

		// Inteligência de mercado.
		int iy = y0 + 108;
		Insight insight = mode == Mode.BUY && row.sellOnly()
				? new Insight(Lang.t("Progressão: o mercado não vende", "Progression: not sold here"), C_GOLD)
				: mode == Mode.BUY && row.upcoming() && !row.forSale()
				? new Insight(Lang.tr("Chega na próxima troca (prévia)"), C_BLUE)
				: mode == Mode.BUY && !row.forSale()
				? new Insight(Lang.tr("Fora da vitrine: pode voltar mais tarde"), C_RED)
				: insight(row);
		com.cmsj.client.ScrollText.draw(g, font, insight.text, w, px, iy, insight.color, false);
		if (Math.abs(row.eventEffect() - 1.0) > 0.02) {
			g.text(font, Lang.tr("Evento: ") + percent(row.eventEffect() - 1, true) + Lang.tr(" no preço"), px, iy + 10, C_PURPLE, false);
		} else {
			g.text(font, Lang.tr("Hoje: ") + row.boughtToday() + Lang.tr(" compr. • ") + row.soldToday() + Lang.tr(" vend."), px, iy + 10, C_MUTED, false);
		}
		String have = Lang.tr("Você tem ") + owned(row);
		g.text(font, have, px, iy + 20, C_MUTED, false);
		if (row.sellOnly()) {
			String tag = Lang.t("Só venda", "Sell only");
			int tx = px + w - font.width(tag);
			g.text(font, tag, tx, iy + 20, C_GOLD, false);
			if (mx >= tx && mx < px + w && my >= iy + 19 && my < iy + 29) {
				g.setComponentTooltipForNextFrame(font, List.of(
						Component.literal(Lang.tr("Item de progressão")).withColor(tip(C_GOLD)),
						Component.literal(Lang.t("O mercado compra de você, mas nunca vende,", "The market buys it from you but never sells it,")).withColor(tip(C_MUTED)),
						Component.literal(Lang.t("porque ele leva direto ao fim de jogo.", "because it leads straight to the endgame.")).withColor(tip(C_MUTED))), mx, my);
			}
		}

		// Quantidade.
		int qy = y1 - 44;
		int maxQ = maxQuantity(row);
		clampQuantity();
		smallButton(g, mx, my, px, qy, 14, "-", true, () -> quantity = Math.max(1, quantity - 1));
		g.fill(px + 16, qy, px + 56, qy + 14, C_PANEL_2);
		Theme.centered(g, font, String.valueOf(quantity), px + 36, qy + 3, C_TEXT);
		smallButton(g, mx, my, px + 58, qy, 14, "+", true, () -> quantity = Math.min(maxQ, quantity + 1));
		int bx = px + 76;
		for (int preset : new int[]{16, 64}) {
			smallButton(g, mx, my, bx, qy, 22, String.valueOf(preset), true, () -> quantity = Math.min(maxQ, preset));
			bx += 24;
		}
		smallButton(g, mx, my, bx, qy, w - (bx - px), Lang.tr("Máx"), true, () -> quantity = maxQ);

		// Total.
		long total = mode == Mode.BUY
				? MarketMath.buyTotal(row.buyPrice(), row.unitFactor(), quantity)
				: MarketMath.sellTotal(row.sellPrice(), row.unitFactor(), quantity);
		long saleTax = mode == Mode.BUY || !com.cmsj.tax.TaxState.enabled ? 0 : Math.round(total * com.cmsj.tax.TaxState.salesTax);
		total -= saleTax;
		String totalText = Lang.tr("Total ") + Economy.format(total);
		g.text(font, totalText, px, qy + 18, C_TEXT, false);
		if (saleTax > 0) {
			// Venda: o total já vem sem o imposto; mostra quanto foi.
			String taxText = Lang.t("imposto ", "tax ") + Economy.format(saleTax);
			if (font.width(totalText) + 6 + font.width(taxText) <= w) {
				g.text(font, taxText, px + w - font.width(taxText), qy + 18, C_RED, false);
			}
		} else if (quantity > 1) {
			String avg = "≈ " + Economy.formatPrice((double) total / quantity) + "/un";
			if (font.width(totalText) + 6 + font.width(avg) <= w) {
				g.text(font, avg, px + w - font.width(avg), qy + 18, C_MUTED, false);
			}
		}

		// Botão principal.
		boolean canTrade;
		String label;
		if (mode == Mode.BUY) {
			canTrade = !pending && row.forSale() && total <= data.balance() && space(row) > 0;
			label = row.sellOnly() ? Lang.t("Só venda", "Sell only") : !row.forSale() ? Lang.tr("Saiu do mercado") : space(row) <= 0 ? Lang.tr("Inventário cheio")
					: total > data.balance() ? Lang.tr("Falta no bolso") : Lang.tr("Comprar ") + quantity + "×";
		} else {
			canTrade = !pending && owned(row) > 0;
			label = owned(row) <= 0 ? Lang.tr("Você não tem") : Lang.tr("Vender ") + quantity + "×";
		}
		int accent = mode == Mode.BUY ? C_GREEN : C_GOLD;
		int mainW = w;
		if (mode == Mode.BUY && !row.sellOnly() && CareerLevels.maxOrders(data.career().level()) > 0) {
			// Ordem de compra: à venda, espera cair 10%; fora da vitrine, compra quando voltar.
			int orderW = 60;
			mainW = w - orderW - 2;
			int ox = px + mainW + 2;
			String orderLabel = row.forSale() ? Lang.tr("Ordem -10%") : Lang.tr("Encomendar");
			boolean canOrder = !pending && data.career().orders().size() < CareerLevels.maxOrders(data.career().level());
			bigButton(g, mx, my, ox, y1 - 18, orderW, orderLabel, canOrder, C_BLUE, () -> {
				pending = true;
				ClientPlayNetworking.send(new MarketPayloads.Trade(MarketPayloads.Action.CREATE_ORDER, row.id(), quantity, 0));
			});
			if (mx >= ox && mx < ox + orderW && my >= y1 - 18 && my < y1 - 2) {
				g.setComponentTooltipForNextFrame(font, List.of(
						Component.literal(Lang.tr("Ordem de compra: ") + quantity + "×").withColor(tip(C_BLUE)),
						Component.literal(row.forSale() ? Lang.tr("Compra sozinho se o preço cair 10%.")
								: Lang.tr("Compra sozinho quando o item voltar à vitrine.")).withColor(tip(C_MUTED)),
						Component.literal(Lang.tr("Vale por 72h. Veja e cancele na aba Carreira.")).withColor(tip(C_MUTED)),
						Component.literal(Lang.tr("Ordens: ") + data.career().orders().size() + "/"
								+ CareerLevels.maxOrders(data.career().level())).withColor(tip(C_MUTED))), mx, my);
			}
		}
		if (mode == Mode.BUY && row.upcoming() && !row.forSale()) {
			label = Lang.tr("Chega em ") + MarketEngine.hoursToRotation(data.totalHours()) + "h";
		}
		bigButton(g, mx, my, px, y1 - 18, mainW, label, canTrade, accent, () -> trade(row));
	}

	private void trade(ItemRow row) {
		pending = true;
		ClientPlayNetworking.send(new MarketPayloads.Trade(
				mode == Mode.BUY ? MarketPayloads.Action.BUY : MarketPayloads.Action.SELL, row.id(), quantity, 0));
	}

	private void labelValue(GuiGraphicsExtractor g, int x, int y, int w, String label, String value, int color) {
		g.text(font, label, x, y, C_MUTED, false);
		g.text(font, value, x + w - font.width(value), y, color, false);
	}

	private void drawChart(GuiGraphicsExtractor g, int mx, int my, ItemRow row, int x, int y, int w, int h) {
		g.fill(x, y, x + w, y + h, C_PANEL_2);
		float[] values = viewHistory(row);
		float basePrice = (float) viewBase(row);
		if (values.length < 2) {
			Theme.centered(g, font, Lang.tr("Sem histórico"), x + w / 2, y + h / 2 - 4, C_MUTED);
			return;
		}
		float min = basePrice;
		float max = basePrice;
		for (float v : values) {
			min = Math.min(min, v);
			max = Math.max(max, v);
		}
		float pad = Math.max((max - min) * 0.1f, max * 0.01f);
		min -= pad;
		max += pad;
		float range = Math.max(max - min, 1e-6f);

		boolean up = values[values.length - 1] >= values[0];
		int line = up ? C_GREEN : C_RED;
		int area = (line & 0x00FFFFFF) | 0x30000000;

		// Linha tracejada do preço base.
		int baseY = y + h - 2 - Math.round((basePrice - min) / range * (h - 4));
		for (int px = x + 1; px < x + w - 1; px += 4) {
			g.fill(px, baseY, Math.min(px + 2, x + w - 1), baseY + 1, C_BORDER);
		}

		int prevY = -1;
		for (int px = 0; px < w - 2; px++) {
			double t = (double) px / (w - 3) * (values.length - 1);
			int i = (int) Math.floor(t);
			double frac = t - i;
			double v = i + 1 < values.length ? values[i] * (1 - frac) + values[i + 1] * frac : values[i];
			int py = y + h - 2 - (int) Math.round((v - min) / range * (h - 4));
			int sx = x + 1 + px;
			g.fill(sx, py, sx + 1, y + h - 1, area);
			int a = prevY < 0 ? py : Math.min(prevY, py);
			int b = prevY < 0 ? py : Math.max(prevY, py);
			g.fill(sx, a, sx + 1, b + 1, line);
			prevY = py;
		}

		if (mx >= x && mx < x + w && my >= y && my < y + h) {
			int idx = (int) Math.round((double) (mx - x) / (w - 1) * (values.length - 1));
			idx = Math.clamp(idx, 0, values.length - 1);
			int hoursAgo = values.length - 1 - idx;
			g.fill(mx, y, mx + 1, y + h, alpha(C_TEXT, 0x60));
			g.setTooltipForNextFrame(font, Component.literal(Economy.formatPrice(values[idx])
					+ (hoursAgo == 0 ? Lang.tr(" (agora)") : Lang.tr(" (há ") + hoursAgo + Lang.tr("h)"))), mx, my);
		}
	}

	private record Insight(String text, int color) {
	}

	/** Leitura simples do momento do item: preço contra a base e direção recente. */
	private Insight insight(ItemRow row) {
		double ratio = viewPrice(row) / Math.max(1e-9, viewBase(row));
		double change = change24(row);
		if (mode == Mode.SELL) {
			if (ratio >= 1.15) {
				return new Insight(Lang.tr("▲ Preço alto: ótima hora de vender"), C_GREEN);
			}
			if (ratio <= 0.85) {
				return new Insight(Lang.tr("▼ Mercado saturado: espere subir"), C_RED);
			}
		} else {
			if (ratio <= 0.85) {
				return new Insight(Lang.tr("▼ Preço baixo: boa hora de comprar"), C_GREEN);
			}
			if (ratio >= 1.15) {
				return new Insight(Lang.tr("▲ Preço inflado: talvez esperar"), C_RED);
			}
		}
		if (change > 0.04) {
			return new Insight(Lang.tr("Tendência de alta nas últimas 24h"), C_GREEN);
		}
		if (change < -0.04) {
			return new Insight(Lang.tr("Tendência de queda nas últimas 24h"), C_RED);
		}
		return new Insight(Lang.tr("Preço estável, perto do normal"), C_MUTED);
	}

	private void drawOffers(GuiGraphicsExtractor g, int mx, int my, int y0, int y1, List<Runnable> tooltips) {
		List<OfferRow> offers = data.offers();
		List<MarketPayloads.AuctionRow> auctions = data.auctions();
		int x0 = left + 8;
		g.fill(x0, y0, left + W - 8, y1, C_PANEL);
		if (offers.isEmpty() && auctions.isEmpty()) {
			Theme.centered(g, font, Lang.tr("Nenhuma oferta especial agora."), left + W / 2, y0 + 70, C_MUTED);
			Theme.centered(g, font, Lang.tr("Novas ofertas encantadas aparecem a cada dia; leilões, de vez em quando."), left + W / 2, y0 + 82, C_DISABLED);
			return;
		}
		int cardW = 136;
		int cardH = 88;
		int gap = 5;
		int startX = x0 + (W - 16 - (3 * cardW + 2 * gap)) / 2;
		// Leilões primeiro, depois ofertas; 2 linhas de 3 cards visíveis, o resto com a rolagem.
		int count = auctions.size() + offers.size();
		int rows = (count + 2) / 3;
		scrollRow = Math.clamp(scrollRow, 0, Math.max(0, rows - 2));
		if (rows > 2) {
			int trackX = left + W - 11;
			int trackH = y1 - y0 - 8;
			int thumbH = Math.max(12, trackH * 2 / rows);
			int thumbY = y0 + 4 + (trackH - thumbH) * scrollRow / (rows - 2);
			g.fill(trackX, y0 + 4, trackX + 2, y0 + 4 + trackH, C_PANEL_2);
			g.fill(trackX, thumbY, trackX + 2, thumbY + thumbH, C_BORDER);
		}
		for (int slot = 0; slot < 6; slot++) {
			int i = scrollRow * 3 + slot;
			if (i >= count) {
				break;
			}
			int cx = startX + (slot % 3) * (cardW + gap);
			int cy = y0 + 4 + (slot / 3) * (cardH + gap);
			if (i < auctions.size()) {
				drawAuction(g, mx, my, auctions.get(i), cx, cy, cardW, cardH, tooltips);
				continue;
			}
			OfferRow offer = offers.get(i - auctions.size());
			int accent = offer.legendary() ? C_GOLD : C_PURPLE;
			boolean hover = mx >= cx && mx < cx + cardW && my >= cy && my < cy + cardH;

			g.fill(cx - 1, cy - 1, cx + cardW + 1, cy + cardH + 1, hover ? accent : C_BORDER);
			g.fill(cx, cy, cx + cardW, cy + cardH, C_PANEL_2);
			g.item(offer.stack(), cx + 5, cy + 5);
			com.cmsj.client.ScrollText.draw(g, font, offer.stack().getHoverName().getString(), cardW - 30, cx + 25, cy + 5, accent, false);
			g.text(font, offer.legendary() ? Lang.tr("✦ LENDÁRIA") : Lang.tr("✦ Encantada"), cx + 25, cy + 14, offer.legendary() ? C_GOLD : C_MUTED, false);

			List<Component> enchants = enchantNames(offer.stack());
			for (int e = 0; e < Math.min(3, enchants.size()); e++) {
				String text = e == 2 && enchants.size() > 3 ? "+" + (enchants.size() - 2) + Lang.tr(" encantamentos")
						: enchants.get(e).getString();
				com.cmsj.client.ScrollText.draw(g, font, text, cardW - 10, cx + 5, cy + 25 + e * 9, C_TEXT, false);
			}

			String price = Economy.format(offer.price());
			g.text(font, price, cx + 5, cy + 56, C_GOLD, false);
			String expires = Lang.tr("expira ") + offer.hoursLeft() + "h";
			g.text(font, expires, cx + cardW - 5 - font.width(expires), cy + 56, C_MUTED, false);

			boolean canBuy = !pending && offer.price() <= data.balance();
			bigButton(g, mx, my, cx + 5, cy + cardH - 21, cardW - 10,
					offer.price() <= data.balance() ? Lang.tr("Comprar") : Lang.tr("Saldo insuficiente"), canBuy, accent, () -> {
						pending = true;
						ClientPlayNetworking.send(new MarketPayloads.Trade(MarketPayloads.Action.BUY_OFFER, "", 0, offer.id()));
					});

			if (mx >= cx + 5 && mx < cx + 21 && my >= cy + 5 && my < cy + 21) {
				tooltips.add(() -> g.setTooltipForNextFrame(font, offer.stack(), mx, my));
			}
		}
	}

	/** Card de leilão: lance atual, quem lidera, tempo e botão de lance (sai do bolso). */
	private void drawAuction(GuiGraphicsExtractor g, int mx, int my, MarketPayloads.AuctionRow a, int cx, int cy,
			int cardW, int cardH, List<Runnable> tooltips) {
		int accent = C_ORANGE;
		boolean hover = mx >= cx && mx < cx + cardW && my >= cy && my < cy + cardH;
		g.fill(cx - 1, cy - 1, cx + cardW + 1, cy + cardH + 1, hover ? accent : C_BORDER);
		g.fill(cx, cy, cx + cardW, cy + cardH, C_PANEL_2);
		g.fill(cx, cy, cx + 2, cy + cardH, accent);
		g.item(a.stack(), cx + 5, cy + 5);
		com.cmsj.client.ScrollText.draw(g, font, a.stack().getHoverName().getString(), cardW - 30, cx + 25, cy + 5, accent, false);
		String timer = a.hoursLeft() + "h";
		g.text(font, Lang.t("⚖ LEILÃO", "⚖ AUCTION"), cx + 25, cy + 14, accent, false);
		g.text(font, timer, cx + cardW - 5 - font.width(timer), cy + 14, a.hoursLeft() <= 2 ? C_RED : C_MUTED, false);

		List<Component> enchants = enchantNames(a.stack());
		if (!enchants.isEmpty()) {
			com.cmsj.client.ScrollText.draw(g, font, enchants.getFirst().getString(), cardW - 10, cx + 5, cy + 25, C_TEXT, false);
		}
		String leader;
		int leaderColor;
		if (a.mine()) {
			leader = Lang.t("Você lidera!", "You're winning!");
			leaderColor = C_GREEN;
		} else if (a.leader().isEmpty()) {
			leader = Lang.t("Sem lances ainda", "No bids yet");
			leaderColor = C_MUTED;
		} else {
			leader = Lang.t("Lidera: ", "Leader: ") + a.leader();
			leaderColor = a.rival() ? C_RED : C_TEXT;
		}
		com.cmsj.client.ScrollText.draw(g, font, leader, cardW - 10, cx + 5, cy + 36, leaderColor, false);
		String bidLabel = a.leader().isEmpty() ? Lang.t("Mínimo ", "Minimum ") : Lang.t("Lance ", "Bid ");
		g.text(font, bidLabel, cx + 5, cy + 50, C_MUTED, false);
		g.text(font, Economy.format(a.bid()), cx + 5 + font.width(bidLabel), cy + 50, C_GOLD, false);
		String count = a.bids() + Lang.t(" lances", " bids");
		g.text(font, count, cx + cardW - 5 - font.width(count), cy + 50, C_MUTED, false);

		boolean afford = a.nextBid() <= data.balance();
		String label = a.mine() ? Lang.t("Lance seu", "Your bid")
				: afford ? Lang.t("Dar lance ", "Bid ") + Economy.format(a.nextBid())
				: Lang.t("Falta no bolso", "Not enough cash");
		bigButton(g, mx, my, cx + 5, cy + cardH - 21, cardW - 10, label, !pending && !a.mine() && afford, accent, () -> {
			pending = true;
			ClientPlayNetworking.send(new MarketPayloads.Trade(MarketPayloads.Action.BID_AUCTION, "", 0, a.id()));
		});
		if (mx >= cx + 5 && mx < cx + 21 && my >= cy + 5 && my < cy + 21) {
			tooltips.add(() -> g.setTooltipForNextFrame(font, a.stack(), mx, my));
		} else if (hover && my < cy + cardH - 22) {
			tooltips.add(() -> g.setComponentTooltipForNextFrame(font, List.of(
					Component.literal(Lang.t("Leilão", "Auction")).withStyle(net.minecraft.ChatFormatting.GOLD),
					Component.literal(Lang.t("O lance sai do bolso e fica retido.", "Your bid comes from your pocket and is held.")),
					Component.literal(Lang.t("Se alguém cobrir, o dinheiro volta para a conta.", "If someone outbids you, it returns to your account.")),
					Component.literal(Lang.t("Lance na última hora estende o leilão em 1h.", "A bid in the last hour extends it by 1h."))
							.withStyle(net.minecraft.ChatFormatting.GRAY)), mx, my));
		}
	}

	// ---------------------------------------------------------------- contratos

	private int confirmAbandonId = -1;
	private long confirmAbandonTime;

	private void drawContracts(GuiGraphicsExtractor g, int mx, int my, int y0, int y1, List<Runnable> tooltips) {
		MarketPayloads.ContractView view = data.contracts();
		ReputationLevel level = ReputationLevel.of(view.reputation());
		ReputationLevel next = level.next();
		int x0 = left + 8;
		int fullW = W - 16;

		// Faixa de reputação.
		g.fill(x0, y0, x0 + fullW, y0 + 19, C_PANEL);
		g.text(font, Lang.tr("Reputação"), x0 + 6, y0 + 6, C_MUTED, false);
		int labelX = x0 + 6 + font.width(Lang.tr("Reputação")) + 5;
		g.text(font, level.label(), labelX, y0 + 6, C_GOLD, false);
		int barX = labelX + font.width(level.label()) + 8;
		int barW = 80;
		double progress = next == null ? 1.0
				: (double) (view.reputation() - level.minPoints) / (next.minPoints - level.minPoints);
		g.fill(barX, y0 + 8, barX + barW, y0 + 12, C_PANEL_2);
		g.fill(barX, y0 + 8, barX + (int) (barW * Math.clamp(progress, 0, 1)), y0 + 12, C_GOLD);
		String points = next == null ? view.reputation() + Lang.tr(" (máx.)") : view.reputation() + "/" + next.minPoints;
		g.text(font, points, barX + barW + 5, y0 + 6, C_MUTED, false);
		String perks = Lang.tr("Desconto ") + level.discountPercent + Lang.tr("% • Nível até ") + level.maxTier;
		g.text(font, perks, x0 + fullW - 6 - font.width(perks), y0 + 6, C_TEXT, false);
		if (mx >= x0 && mx < x0 + fullW && my >= y0 && my < y0 + 19) {
			tooltips.add(() -> g.setComponentTooltipForNextFrame(font, reputationTooltip(view, level), mx, my));
		}

		int colW = (fullW - 4) / 2;
		int boardX = x0;
		int activeX = x0 + colW + 4;
		int listY = y0 + 33;
		g.text(font, Lang.tr("Quadro de pedidos"), boardX + 2, y0 + 23, C_MUTED, false);
		g.text(font, Lang.tr("Seus contratos (") + view.active().size() + "/" + view.slots() + ")", activeX + 2, y0 + 23, C_MUTED, false);

		// Quadro.
		if (view.board().isEmpty()) {
			g.text(font, Lang.tr("Nenhum pedido agora. Volte mais tarde."), boardX + 4, listY + 4, C_DISABLED, false);
		}
		// 6 pedidos visíveis; com mais gente online o quadro cresce e rola com a roda do mouse.
		int boardRows = view.board().size();
		scrollRow = Math.clamp(scrollRow, 0, Math.max(0, boardRows - 6));
		for (int i = scrollRow; i < boardRows && i < scrollRow + 6; i++) {
			drawBoardRow(g, mx, my, view.board().get(i), boardX, listY + (i - scrollRow) * 25, colW, level,
					view.active().size() < view.slots(), tooltips);
		}
		if (boardRows > 6) {
			int trackX = boardX + colW - 3;
			int trackH = 6 * 25 - 2;
			int thumbH = Math.max(12, trackH * 6 / boardRows);
			int thumbY = listY + (trackH - thumbH) * scrollRow / (boardRows - 6);
			g.fill(trackX, listY, trackX + 2, listY + trackH, C_PANEL_2);
			g.fill(trackX, thumbY, trackX + 2, thumbY + thumbH, C_BORDER);
			String count = (scrollRow + 1) + "-" + Math.min(boardRows, scrollRow + 6) + "/" + boardRows;
			g.text(font, count, boardX + colW - 6 - font.width(count), y0 + 23, C_DISABLED, false);
		}

		// Ativos.
		if (view.active().isEmpty()) {
			g.text(font, Lang.tr("Aceite um pedido no quadro ao lado."), activeX + 4, listY + 4, C_DISABLED, false);
			g.text(font, Lang.tr("Os ativos aparecem no canto da tela."), activeX + 4, listY + 14, C_DISABLED, false);
		}
		for (int i = 0; i < view.active().size() && i < 4; i++) {
			drawActiveRow(g, mx, my, view.active().get(i), activeX, listY + i * 38, colW, tooltips);
		}
	}

	private List<Component> reputationTooltip(MarketPayloads.ContractView view, ReputationLevel current) {
		List<Component> lines = new ArrayList<>();
		lines.add(Component.literal(Lang.tr("Reputação com os aldeões")).withColor(tip(C_GOLD)));
		lines.add(Component.literal(Lang.tr("Contratos concluídos: ") + view.completed()).withColor(tip(C_MUTED)));
		for (ReputationLevel l : ReputationLevel.values()) {
			String text = (l == current ? "» " : "   ") + l.label() + " (" + l.minPoints + "): " + l.slots
					+ Lang.tr(" ativos, nível até ") + l.maxTier + ", " + l.discountPercent + Lang.tr("% desconto");
			lines.add(Component.literal(text).withColor(tip(l == current ? C_TEXT : C_MUTED)));
		}
		lines.add(Component.literal(Lang.tr("Concluir dá reputação; atrasar ou abandonar tira.")).withColor(tip(C_MUTED)));
		return lines;
	}

	private void drawBoardRow(GuiGraphicsExtractor g, int mx, int my, MarketPayloads.ContractRow c, int x, int y, int w,
			ReputationLevel level, boolean hasSlot, List<Runnable> tooltips) {
		boolean locked = c.tier() > level.maxTier;
		boolean hover = mx >= x && mx < x + w && my >= y && my < y + 24;
		g.fill(x, y, x + w, y + 24, hover ? C_HOVER : locked ? C_PANEL : C_PANEL_2);
		if (c.urgent() || c.caravan()) {
			g.fill(x, y, x + 2, y + 24, c.caravan() ? C_PURPLE : C_GOLD);
		}
		ItemStack stack = ContractHudOverlay.stackOf(c.itemId());
		g.item(stack, x + 4, y + 4);

		String reward = Economy.format(c.reward());
		int rewardW = font.width(reward);
		String title = c.quantity() + "× " + stack.getHoverName().getString();
		com.cmsj.client.ScrollText.draw(g, font, title, w - 30 - rewardW, x + 23, y + 3, locked ? C_MUTED : C_TEXT, false);
		g.text(font, reward, x + w - 4 - rewardW, y + 3, locked ? C_DISABLED : C_GOLD, false);

		String stars = "★".repeat(c.tier()) + "☆".repeat(5 - c.tier());
		g.text(font, stars, x + 23, y + 13, c.urgent() ? C_GOLD : C_BLUE, false);

		int buttonW = 44;
		if (locked) {
			String need = ReputationLevel.requiredFor(c.tier()).label();
			g.text(font, need, x + w - 4 - font.width(need), y + 13, C_RED, false);
		} else {
			com.cmsj.client.ScrollText.draw(g, font, c.giver(), w - 23 - font.width(stars) - buttonW - 10,
					x + 27 + font.width(stars), y + 13, C_MUTED, false);
			miniButton(g, mx, my, x + w - 4 - buttonW, y + 12, buttonW, Lang.tr("Aceitar"), !pending && hasSlot, C_BLUE, () -> {
				pending = true;
				ClientPlayNetworking.send(new MarketPayloads.Trade(MarketPayloads.Action.ACCEPT_CONTRACT, "", 0, c.id()));
			});
		}

		if (hover) {
			List<Component> lines = new ArrayList<>();
			lines.add(Component.literal(c.giver() + (c.caravan() ? Lang.tr(" — CARAVANA") : c.urgent() ? Lang.tr(" — URGENTE") : ""))
					.withColor(tip(c.caravan() ? C_PURPLE : c.urgent() ? C_GOLD : C_TEXT)));
			lines.add(Component.literal(Lang.tr("Entregar ") + c.quantity() + "× " + stack.getHoverName().getString()));
			lines.add(Component.literal(Lang.tr("Recompensa: ") + Economy.format(c.reward())).withColor(tip(C_GOLD)));
			lines.add(Component.literal(Lang.tr("Prazo: ") + c.deadlineHours() + Lang.t("h depois de aceitar (só conta com você online)", "h after accepting (only counts while you're online)")).withColor(tip(C_MUTED)));
			lines.add(Component.literal(Lang.tr("Reputação: +") + c.repGain() + Lang.tr(" ao concluir, -") + c.failPenalty() + Lang.tr(" se atrasar")).withColor(tip(C_MUTED)));
			lines.add(Component.literal(Lang.tr("Some do quadro em ") + c.hoursLeft() + "h").withColor(tip(C_MUTED)));
			if (minecraft != null && minecraft.player != null) {
				int owned = MarketEngine.countSellable(minecraft.player.getInventory(), stack.getItem());
				lines.add(Component.literal(Lang.tr("Você tem ") + owned + Lang.tr(" no inventário")).withColor(tip(owned >= c.quantity() ? C_GREEN : C_MUTED)));
			}
			if (locked) {
				lines.add(Component.literal(Lang.tr("Precisa de reputação ") + ReputationLevel.requiredFor(c.tier()).label()).withColor(tip(C_RED)));
			} else if (!hasSlot) {
				lines.add(Component.literal(Lang.tr("Você já está no limite de contratos ativos")).withColor(tip(C_RED)));
			}
			tooltips.add(() -> g.setComponentTooltipForNextFrame(font, lines, mx, my));
		}
	}

	private void drawActiveRow(GuiGraphicsExtractor g, int mx, int my, MarketPayloads.ContractRow c, int x, int y, int w,
			List<Runnable> tooltips) {
		g.fill(x, y, x + w, y + 37, C_PANEL_2);
		if (c.urgent() || c.caravan()) {
			g.fill(x, y, x + 2, y + 37, c.caravan() ? C_PURPLE : C_GOLD);
		}
		ItemStack stack = ContractHudOverlay.stackOf(c.itemId());
		g.item(stack, x + 4, y + 3);

		String reward = Economy.format(c.reward());
		int rewardW = font.width(reward);
		String title = c.quantity() + "× " + stack.getHoverName().getString();
		com.cmsj.client.ScrollText.draw(g, font, title, w - 30 - rewardW, x + 23, y + 2, C_TEXT, false);
		g.text(font, reward, x + w - 4 - rewardW, y + 2, C_GOLD, false);

		int owned = minecraft != null && minecraft.player != null
				? MarketEngine.countSellable(minecraft.player.getInventory(), stack.getItem()) : 0;
		int remaining = Math.max(0, c.quantity() - c.delivered());
		int canGive = Math.min(owned, remaining);

		// Barra: entregue (verde) + o que está no inventário (verde escuro).
		int barX = x + 23;
		int barW = w - 27;
		int delivered = (int) ((long) barW * c.delivered() / Math.max(1, c.quantity()));
		int pendingW = (int) ((long) barW * canGive / Math.max(1, c.quantity()));
		g.fill(barX, y + 12, barX + barW, y + 15, C_PANEL);
		g.fill(barX + delivered, y + 12, barX + delivered + pendingW, y + 15, shade(C_GREEN, 0.6));
		g.fill(barX, y + 12, barX + delivered, y + 15, C_GREEN);

		String progress = c.delivered() + "/" + c.quantity() + (owned > 0 ? "  (+" + owned + Lang.tr(" no inv.)") : "");
		com.cmsj.client.ScrollText.draw(g, font, progress, barW - 30, barX, y + 17, C_MUTED, false);
		String hours = c.hoursLeft() + "h";
		g.text(font, hours, x + w - 4 - font.width(hours), y + 17, c.hoursLeft() <= 6 ? C_RED : C_MUTED, false);

		miniButton(g, mx, my, barX, y + 25, 92, canGive > 0 ? Lang.tr("Entregar ") + canGive : Lang.tr("Sem itens"), !pending && canGive > 0, C_GREEN, () -> {
			pending = true;
			ClientPlayNetworking.send(new MarketPayloads.Trade(MarketPayloads.Action.DELIVER_CONTRACT, "", 0, c.id()));
		});

		boolean confirming = confirmAbandonId == c.id() && System.currentTimeMillis() - confirmAbandonTime < 3000;
		int abandonW = 62;
		int abandonX = x + w - 4 - abandonW;
		miniButton(g, mx, my, abandonX, y + 25, abandonW, confirming ? Lang.tr("Confirmar?") : Lang.tr("Abandonar"), !pending, C_RED, () -> {
			if (confirming) {
				confirmAbandonId = -1;
				pending = true;
				ClientPlayNetworking.send(new MarketPayloads.Trade(MarketPayloads.Action.ABANDON_CONTRACT, "", 0, c.id()));
			} else {
				confirmAbandonId = c.id();
				confirmAbandonTime = System.currentTimeMillis();
			}
		});
		if (mx >= abandonX && mx < abandonX + abandonW && my >= y + 25 && my < y + 36) {
			tooltips.add(() -> g.setTooltipForNextFrame(font,
					Component.literal(Lang.tr("Abandonar custa ") + c.abandonPenalty() + Lang.tr(" de reputação; o que já entregou não volta.")), mx, my));
		} else if (mx >= x + 4 && mx < x + 20 && my >= y + 3 && my < y + 19) {
			tooltips.add(() -> g.setTooltipForNextFrame(font, stack, mx, my));
		}
	}

	private void drawLicenses(GuiGraphicsExtractor g, int mx, int my, int y0, int y1, List<Runnable> tooltips) {
		var settings = com.cmsj.data.EconomySettings.licenses();
		List<MarketPayloads.LicenseRow> owned = data.bank().licenses();
		boolean full = owned.size() >= settings.maxActive();
		long money = data.bank().account() + data.balance();
		int x0 = left + 8;
		int fullW = W - 16;
		g.fill(x0, y0, x0 + fullW, y1, C_PANEL);
		g.text(font, Lang.t("Licenças de venda", "Selling licenses"), x0 + 6, y0 + 5, C_ACCENT, false);
		String info = "+" + rate(settings.sellBonus()) + Lang.t(" na venda • ", " when selling • ") + Economy.format(settings.cost())
				+ " / " + settings.days() + Lang.t(" dias • máx. ", " days • max ") + settings.maxActive();
		g.text(font, info, x0 + fullW - 6 - font.width(info), y0 + 5, C_MUTED, false);
		if (mx >= x0 && mx < x0 + fullW && my >= y0 && my < y0 + 15) {
			tooltips.add(() -> g.setComponentTooltipForNextFrame(font, List.of(
					Component.literal(Lang.t("Licenças", "Licenses")).withColor(tip(C_GOLD)),
					Component.literal(Lang.t("Cada licença dá +" + rate(settings.sellBonus()) + " ao vender itens daquela categoria no mercado.",
							"Each license gives +" + rate(settings.sellBonus()) + " when selling that category at the market.")).withColor(tip(C_MUTED)),
					Component.literal(Lang.t("Comprar de novo renova: soma mais " + settings.days() + " dias.",
							"Buying again renews it: adds " + settings.days() + " more days.")).withColor(tip(C_MUTED)),
					Component.literal(Lang.t("Cobra da conta corrente e, se faltar, do bolso.", "Paid from your account, then your pocket.")).withColor(tip(C_MUTED)),
					Component.literal(Lang.t("O prazo só corre com você online.", "Only counts down while you're online.")).withColor(tip(C_DISABLED))), mx, my));
		}
		MarketCategory[] categories = MarketCategory.values();
		int rowH = Math.min(18, (y1 - y0 - 20) / categories.length);
		for (int i = 0; i < categories.length; i++) {
			MarketCategory c = categories[i];
			MarketPayloads.LicenseRow license = null;
			for (MarketPayloads.LicenseRow l : owned) {
				if (l.category() == i) {
					license = l;
				}
			}
			int ry = y0 + 18 + i * rowH;
			int rx = x0 + 4;
			int rw = fullW - 8;
			boolean hover = mx >= rx && mx < rx + rw && my >= ry && my < ry + rowH - 1;
			g.fill(rx, ry, rx + rw, ry + rowH - 1, hover ? C_HOVER : C_PANEL_2);
			if (license != null) {
				g.fill(rx, ry, rx + 2, ry + rowH - 1, C_GREEN);
			}
			g.item(new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(c.icon))), rx + 4, ry + (rowH - 1 - 16) / 2);
			int ty = ry + (rowH - 1 - 8) / 2;
			g.text(font, c.label(), rx + 24, ty, license != null ? C_TEXT : C_MUTED, false);
			String status = license != null ? Lang.t("Ativa • vence em ", "Active • expires in ") + hoursText(license.hoursLeft())
					: Lang.t("Sem licença", "No license");
			g.text(font, status, rx + 130, ty, license != null ? C_GREEN : C_DISABLED, false);
			boolean canBuy = !pending && money >= settings.cost() && (license != null || !full);
			int bw = 96;
			String label = (license != null ? Lang.t("Renovar ", "Renew ") : Lang.t("Comprar ", "Buy ")) + Economy.format(settings.cost());
			int index = i;
			miniButton(g, mx, my, rx + rw - bw - 3, ry + (rowH - 1 - 11) / 2, bw, label, canBuy, license != null ? C_BLUE : C_GREEN,
					() -> bankAction(MarketPayloads.BankAction.BUY_LICENSE, 0, index));
			if (hover && !canBuy && !pending) {
				String why = money < settings.cost() ? Lang.t("Dinheiro insuficiente (conta + bolso).", "Not enough money (account + pocket).")
						: Lang.t("Limite de " + settings.maxActive() + " licenças ao mesmo tempo.", "Limit of " + settings.maxActive() + " licenses at a time.");
				tooltips.add(() -> g.setComponentTooltipForNextFrame(font, List.of(Component.literal(why).withColor(tip(C_RED))), mx, my));
			}
		}
	}

	// ---------------------------------------------------------------- lojas

	/** "usadas/limite" das lojas da empresa do jogador. */
	private String firmShopSlots() {
		var firm = data.firm();
		return firm.shops().stream().filter(FirmPayloads.ShopRow::linked).count() + "/"
				+ com.cmsj.firm.FirmLevels.shopLimitAt(firm.finance().level());
	}

	private void drawShops(GuiGraphicsExtractor g, int mx, int my, int y0, int y1, List<Runnable> tooltips) {
		MarketPayloads.CareerView career = data.career();
		int maxShops = CareerLevels.maxShops(career.level());
		// Lojas próprias e, se tem empresa, as vagas dela (somando as de todos os membros).
		long mineLinked = data.firm().shops().stream().filter(s -> s.linked() && s.mine()).count();
		String shopsTitle = Lang.t("Próprias ", "Own ") + (career.shops().size() - mineLinked) + "/" + maxShops
				+ (data.firm().firmId() < 0 ? "" : Lang.t(" • Empresa ", " • Company ") + firmShopSlots());
		int x0 = left + 8;
		int fullW = W - 16;
		g.fill(x0, y0, x0 + fullW, y1, C_PANEL);
		g.text(font, shopsTitle, x0 + 6, y0 + 5, C_GOLD, false);
		String hint = Lang.t("Criar: abra um baú e clique em \"Transformar em loja\"", "Create: open a chest and click \"Turn into shop\"");
		com.cmsj.client.ScrollText.draw(g, font, hint, fullW - 160, x0 + fullW - 6 - Math.min(font.width(hint), fullW - 160), y0 + 5, C_MUTED, false);
		if (maxShops == 0) {
			g.text(font, Lang.tr("Libera no nível 4 da carreira."), x0 + 6, y0 + 22, C_DISABLED, false);
			return;
		}
		if (career.shops().isEmpty()) {
			g.text(font, Lang.t("Nenhuma loja ainda.", "No shops yet."), x0 + 6, y0 + 22, C_DISABLED, false);
			g.text(font, Lang.t("Para fechar uma loja, abra o baú dela e use \"Fechar loja\".",
					"To close a shop, open its chest and use \"Close shop\"."), x0 + 6, y0 + 34, C_DISABLED, false);
			return;
		}
		int rowH = 18;
		int rx = x0 + 4;
		int rw = fullW - 8;
		int ty0 = y0 + 18;
		g.text(font, Lang.t("Local", "Location"), rx + 10, ty0, C_DISABLED, false);
		g.text(font, Lang.t("Situação", "Status"), rx + 150, ty0, C_DISABLED, false);
		g.text(font, Lang.t("Última hora", "Last hour"), rx + 240, ty0, C_DISABLED, false);
		g.text(font, Lang.t("Margem", "Margin"), rx + rw - 48, ty0, C_DISABLED, false);
		int visible = (y1 - y0 - 30) / rowH;
		int maxScroll = Math.max(0, career.shops().size() - visible);
		shopScroll = Math.clamp(shopScroll, 0, maxScroll);
		if (maxScroll > 0) {
			int trackY = y0 + 29;
			int trackH = visible * rowH - 1;
			int thumbH = Math.max(10, trackH * visible / career.shops().size());
			int thumbY = trackY + (trackH - thumbH) * shopScroll / maxScroll;
			g.fill(rx + rw + 1, trackY, rx + rw + 3, trackY + trackH, C_PANEL_2);
			g.fill(rx + rw + 1, thumbY, rx + rw + 3, thumbY + thumbH, C_MUTED);
		}
		for (int i = 0; shopScroll + i < career.shops().size() && i < visible; i++) {
			MarketPayloads.ShopRow shop = career.shops().get(shopScroll + i);
			int oy = y0 + 29 + i * rowH;
			g.fill(rx, oy, rx + rw, oy + rowH - 1, C_PANEL_2);
			int statusColor = shop.status() == 0 ? C_GREEN : shop.status() == 1 ? C_GOLD : C_RED;
			g.fill(rx + 3, oy + 5, rx + 6, oy + 12, statusColor);
			String where = shop.x() + " " + shop.y() + " " + shop.z();
			String dim = shop.dimension().replace("minecraft:", "");
			if (shop.category() >= 0) {
				g.item(new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(MarketCategory.byOrdinal(shop.category()).icon))), rx + 9, oy);
			}
			g.text(font, where, rx + 29, oy + 5, C_TEXT, false);
			com.cmsj.client.ScrollText.draw(g, font, dim, Math.max(10, 115 - font.width(where)), rx + 33 + font.width(where), oy + 5, C_DISABLED, false);
			String status = shop.status() == 0 ? Lang.tr("Aberta") : shop.status() == 1 ? Lang.t("Vazia", "Empty")
					: shop.status() == 3 ? Lang.t("Parada", "Paused") : Lang.t("Baú sumiu", "Chest gone");
			g.text(font, status, rx + 150, oy + 5, statusColor, false);
			String last = shop.lastSold() > 0 ? shop.lastSold() + Lang.t(" itens +", " items +") + Economy.format(shop.lastRevenue()) : "—";
			com.cmsj.client.ScrollText.draw(g, font, last, rw - 240 - 70, rx + 240, oy + 5, shop.lastSold() > 0 ? C_GOLD : C_DISABLED, false);
			int mW = 32;
			int mX = rx + rw - 16 - mW;
			miniButton(g, mx, my, mX, oy + 3, mW, "+" + shop.marginPercent() + "%", !pending, C_BLUE, () -> {
				pending = true;
				ClientPlayNetworking.send(new MarketPayloads.Trade(MarketPayloads.Action.SHOP_MARGIN, "", 0, shop.id()));
			});
			if (shop.status() == 2) {
				// O baú sumiu: não dá para fechar pela tela dele, então fecha por aqui.
				miniButton(g, mx, my, rx + rw - 13, oy + 3, 11, "x", !pending, C_RED, () -> {
					pending = true;
					ClientPlayNetworking.send(new MarketPayloads.Trade(MarketPayloads.Action.REMOVE_SHOP, "", 0, shop.id()));
				});
			}
			if (mx >= rx && mx < mX && my >= oy && my < oy + rowH - 1) {
				String full = shop.status() == 0 ? Lang.tr("Aberta") : shop.status() == 1 ? Lang.tr("Vazia: coloque itens no baú")
						: shop.status() == 3 ? Lang.t("Parada: acima do limite de lojas", "Paused: over the shop limit")
						: Lang.tr("O baú sumiu (quebrado ou trocado)");
				tooltips.add(() -> g.setComponentTooltipForNextFrame(font, List.of(
						Component.literal(Lang.tr("Loja em ") + where + " (" + dim + ")").withColor(tip(C_TEXT)),
						Component.literal(Lang.t("Tipo: ", "Type: ") + (shop.category() < 0 ? "—" : MarketCategory.byOrdinal(shop.category()).label())).withColor(tip(C_BLUE)),
						Component.literal(full).withColor(tip(statusColor)),
						Component.literal(Lang.tr("Última hora: ") + shop.lastSold() + Lang.tr(" itens, ") + Economy.format(shop.lastRevenue()))
								.withColor(tip(C_MUTED)),
						Component.literal(Lang.tr("Total vendido: ") + Economy.format(shop.revenueTotal())).withColor(tip(C_GOLD)),
						Component.literal(Lang.tr("Margem +") + shop.marginPercent() + Lang.tr("%: clique no botão para trocar.")).withColor(tip(C_MUTED)),
						Component.literal(Lang.t("Para fechar a loja, abra o baú e use \"Fechar loja\".",
								"To close the shop, open the chest and use \"Close shop\".")).withColor(tip(C_DISABLED))),
						mx, my));
			}
		}
	}

	private void miniButton(GuiGraphicsExtractor g, int mx, int my, int x, int y, int w, String label,
			boolean enabled, int accent, Runnable action) {
		boolean hover = enabled && mx >= x && mx < x + w && my >= y && my < y + 11;
		g.fill(x, y, x + w, y + 11, !enabled ? C_PANEL : shade(accent, hover ? 0.62 : 0.42));
		if (enabled) {
			g.fill(x, y + 10, x + w, y + 11, accent); // filete da cor embaixo
		}
		Theme.centered(g, font, label, x + w / 2, y + 2, enabled ? C_BUTTON_TEXT : C_DISABLED);
		if (enabled) {
			building.add(new Hotspot(x, y, w, 11, action));
		}
	}

	// ---------------------------------------------------------------- carreira

	private static final int CAREER_ROWS = 8;
	private int careerScroll = -1;

	private void drawCareer(GuiGraphicsExtractor g, int mx, int my, int y0, int y1, List<Runnable> tooltips) {
		MarketPayloads.CareerView career = data.career();
		int level = career.level();
		int x0 = left + 8;
		int fullW = W - 16;

		// Faixa do nível.
		g.fill(x0, y0, x0 + fullW, y0 + 20, C_PANEL);
		String lvl = Lang.tr("Nível ") + level;
		g.text(font, lvl, x0 + 6, y0 + 6, C_GOLD, !isLight());
		String title = CareerLevels.title(level);
		g.text(font, title, x0 + 12 + font.width(lvl), y0 + 6, C_TEXT, false);
		int barX = x0 + 18 + font.width(lvl) + font.width(title);
		int barW = 150;
		long into = career.xp() - CareerLevels.xpAt(level);
		long need = CareerLevels.xpToNext(level);
		double progress = (double) into / need;
		g.fill(barX, y0 + 8, barX + barW, y0 + 13, C_PANEL_2);
		g.fill(barX, y0 + 8, barX + (int) (barW * Math.clamp(progress, 0, 1)), y0 + 13, C_GOLD);
		String xpText = into + "/" + need + " XP";
		g.text(font, xpText, barX + barW + 6, y0 + 6, C_MUTED, false);
		if (mx >= x0 && mx < x0 + fullW && my >= y0 && my < y0 + 20) {
			tooltips.add(() -> g.setComponentTooltipForNextFrame(font, List.of(
					Component.literal(Lang.tr("Carreira de Comerciante")).withColor(tip(C_GOLD)),
					Component.literal(Lang.tr("XP vem de: vender (mercado e lojas), vender um item")).withColor(tip(C_MUTED)),
					Component.literal(Lang.tr("pela primeira vez, contratos e metas do dia.")).withColor(tip(C_MUTED)),
					Component.literal(Lang.tr("Itens da categoria da temporada dão XP em dobro.")).withColor(tip(C_MUTED)),
					Component.literal(Lang.tr("XP total: ") + career.xp()).withColor(tip(C_TEXT))), mx, my));
		}

		// Trilha de recompensas (esquerda).
		int colW = 206;
		int listY = y0 + 36;
		g.text(font, Lang.tr("Trilha de recompensas"), x0 + 2, y0 + 25, C_MUTED, false);
		List<CareerLevels.Reward> rewards = CareerLevels.REWARDS;
		int maxScroll = Math.max(0, rewards.size() - CAREER_ROWS);
		if (careerScroll < 0) {
			int next = 0;
			while (next < rewards.size() && rewards.get(next).level() <= level) {
				next++;
			}
			careerScroll = Math.clamp(next - 2, 0, maxScroll);
		}
		careerScroll = Math.clamp(careerScroll, 0, maxScroll);
		for (int i = 0; i < CAREER_ROWS && careerScroll + i < rewards.size(); i++) {
			CareerLevels.Reward reward = rewards.get(careerScroll + i);
			int ry = listY + i * 18;
			boolean unlocked = level >= reward.level();
			boolean next = !unlocked && (careerScroll + i == 0 || level >= rewards.get(careerScroll + i - 1).level());
			boolean hover = mx >= x0 && mx < x0 + colW && my >= ry && my < ry + 17;
			g.fill(x0, ry, x0 + colW, ry + 17, hover ? C_HOVER : unlocked ? C_PANEL_2 : C_PANEL);
			if (next) {
				g.fill(x0, ry, x0 + 2, ry + 17, C_GOLD);
			}
			String badge = String.valueOf(reward.level());
			g.fill(x0 + 4, ry + 3, x0 + 20, ry + 14, unlocked ? shade(C_GREEN, 0.4) : C_BG);
			Theme.centered(g, font, badge, x0 + 12, ry + 5, unlocked ? C_GREEN : C_MUTED);
			com.cmsj.client.ScrollText.draw(g, font, reward.title(), colW - 40, x0 + 25, ry + 5, unlocked ? C_TEXT : next ? C_GOLD : C_MUTED, false);
			if (unlocked) {
				g.text(font, "✔", x0 + colW - 12, ry + 5, C_GREEN, false);
			}
			if (hover) {
				List<Component> lines = new ArrayList<>();
				lines.add(Component.literal(Lang.tr("Nível ") + reward.level() + ": " + reward.title()).withColor(tip(C_GOLD)));
				lines.add(Component.literal(reward.description()).withColor(tip(C_TEXT)));
				lines.add(Component.literal(unlocked ? Lang.tr("Liberado") : Lang.tr("Faltam ")
						+ (CareerLevels.xpAt(reward.level()) - career.xp()) + " XP").withColor(tip(unlocked ? C_GREEN : C_MUTED)));
				tooltips.add(() -> g.setComponentTooltipForNextFrame(font, lines, mx, my));
			}
		}
		if (maxScroll > 0) {
			int trackX = x0 + colW + 1;
			int trackH = CAREER_ROWS * 18 - 1;
			int thumbH = Math.max(10, trackH * CAREER_ROWS / rewards.size());
			int thumbY = listY + (trackH - thumbH) * careerScroll / maxScroll;
			g.fill(trackX, listY, trackX + 2, listY + trackH, C_PANEL_2);
			g.fill(trackX, thumbY, trackX + 2, thumbY + thumbH, C_BORDER);
		}

		// Temporada (direita, em cima).
		int rx = x0 + colW + 6;
		int rw = fullW - colW - 6;
		MarketCategory theme = MarketCategory.byOrdinal(career.seasonTheme());
		g.fill(rx, y0 + 24, rx + rw, y0 + 50, C_PANEL);
		g.text(font, Lang.tr("Temporada: ") + theme.label(), rx + 4, y0 + 27, C_PURPLE, false);
		int days = career.seasonHoursLeft() / MarketEngine.HOURS_PER_DAY;
		int hours = career.seasonHoursLeft() % MarketEngine.HOURS_PER_DAY;
		String remain = days > 0 ? days + "d " + hours + "h" : hours + "h";
		g.text(font, remain, rx + rw - 4 - font.width(remain), y0 + 27, C_MUTED, false);
		int sbW = rw - 70;
		double sp = (double) career.seasonPoints() / Math.max(1, career.seasonGoal());
		g.fill(rx + 4, y0 + 40, rx + 4 + sbW, y0 + 44, C_PANEL_2);
		g.fill(rx + 4, y0 + 40, rx + 4 + (int) (sbW * Math.clamp(sp, 0, 1)), y0 + 44, career.seasonDone() ? C_GREEN : C_PURPLE);
		String sText = career.seasonDone() ? Lang.tr("✔ concluída") : Math.min(career.seasonPoints(), career.seasonGoal()) + "/" + career.seasonGoal();
		g.text(font, sText, rx + 8 + sbW, y0 + 38, career.seasonDone() ? C_GREEN : C_MUTED, false);
		if (mx >= rx && mx < rx + rw && my >= y0 + 24 && my < y0 + 50) {
			tooltips.add(() -> g.setComponentTooltipForNextFrame(font, List.of(
					Component.literal(Lang.tr("Temporada de ") + theme.label()).withColor(tip(C_PURPLE)),
					Component.literal(Lang.tr("Dura ") + com.cmsj.career.CareerEngine.SEASON_DAYS + Lang.tr(" dias de jogo. Vender ou entregar itens de"))
							.withColor(tip(C_MUTED)),
					Component.literal(theme.label() + Lang.tr(" dá XP em dobro e pontos de temporada.")).withColor(tip(C_MUTED)),
					Component.literal(Lang.tr("Ao chegar em ") + career.seasonGoal() + Lang.tr(" pontos: prêmio em dinheiro.")).withColor(tip(C_MUTED)),
					Component.literal(Lang.tr("Perder uma temporada não tira nada: a próxima começa do zero.")).withColor(tip(C_MUTED))), mx, my));
		}

		// Metas do dia.
		g.text(font, Lang.tr("Metas de hoje"), rx + 2, y0 + 54, C_MUTED, false);
		for (int i = 0; i < career.goals().size() && i < 3; i++) {
			MarketPayloads.GoalRow goal = career.goals().get(i);
			int gy = y0 + 64 + i * 17;
			g.fill(rx, gy, rx + rw, gy + 16, C_PANEL_2);
			String xp = goal.done() ? "✔" : "+" + goal.xp() + " XP";
			int xpW = font.width(xp);
			com.cmsj.client.ScrollText.draw(g, font, goal.description(), rw - 12 - xpW, rx + 4, gy + 2, goal.done() ? C_GREEN : C_TEXT, false);
			g.text(font, xp, rx + rw - 4 - xpW, gy + 2, goal.done() ? C_GREEN : C_GOLD, false);
			double gp = (double) goal.progress() / Math.max(1, goal.target());
			g.fill(rx + 4, gy + 12, rx + rw - 4, gy + 14, C_PANEL);
			g.fill(rx + 4, gy + 12, rx + 4 + (int) ((rw - 8) * Math.clamp(gp, 0, 1)), gy + 14, goal.done() ? C_GREEN : C_BLUE);
			if (mx >= rx && mx < rx + rw && my >= gy && my < gy + 16) {
				String prog = goal.money() ? Economy.format(goal.progress()) + " / " + Economy.format(goal.target())
						: goal.progress() + " / " + goal.target();
				tooltips.add(() -> g.setComponentTooltipForNextFrame(font, List.of(
						Component.literal(goal.description()).withColor(tip(C_TEXT)),
						Component.literal(Lang.tr("Progresso: ") + prog).withColor(tip(C_MUTED)),
						Component.literal(Lang.tr("Recompensa: ") + goal.xp() + Lang.tr(" XP (todas as 3: +50 XP)")).withColor(tip(C_GOLD)),
						Component.literal(Lang.tr("Novas metas a cada dia de jogo.")).withColor(tip(C_MUTED))), mx, my));
			}
		}

		// Ordens de compra (direita, embaixo).
		int sy = y0 + 117;
		int maxOrders = CareerLevels.maxOrders(level);
		g.text(font, Lang.tr("Ordens ") + career.orders().size() + "/" + maxOrders, rx + 2, sy + 2, C_MUTED, false);
		int ly = sy + 14;
		if (maxOrders == 0) {
			g.text(font, Lang.tr("Libera no nível 3 da carreira."), rx + 4, ly + 4, C_DISABLED, false);
		} else if (career.orders().isEmpty()) {
			g.text(font, Lang.tr("Nenhuma ordem. Crie pelo botão"), rx + 4, ly + 4, C_DISABLED, false);
			g.text(font, Lang.tr("\"Ordem\" na aba Comprar."), rx + 4, ly + 14, C_DISABLED, false);
		}
		for (int i = 0; i < career.orders().size() && i < 4; i++) {
			MarketPayloads.OrderRow order = career.orders().get(i);
			int oy = ly + i * 14;
			g.fill(rx, oy, rx + rw, oy + 13, C_PANEL_2);
			ItemStack stack = ContractHudOverlay.stackOf(order.itemId());
			String hoursLeft = order.hoursLeft() + "h";
			String text = order.quantity() + "× " + stack.getHoverName().getString() + " ≤ "
					+ Economy.formatPrice(order.maxPrice());
			com.cmsj.client.ScrollText.draw(g, font, text, rw - 30 - font.width(hoursLeft), rx + 4, oy + 3, C_TEXT, false);
			g.text(font, hoursLeft, rx + rw - 18 - font.width(hoursLeft), oy + 3, C_MUTED, false);
			miniButton(g, mx, my, rx + rw - 13, oy + 1, 11, "x", !pending, C_RED, () -> {
				pending = true;
				ClientPlayNetworking.send(new MarketPayloads.Trade(MarketPayloads.Action.CANCEL_ORDER, "", 0, order.id()));
			});
		}
	}

	private int subTab(GuiGraphicsExtractor g, int mx, int my, int x, int y, String label, boolean active, Runnable action) {
		int w = font.width(label) + 10;
		boolean hover = mx >= x && mx < x + w && my >= y && my < y + 12;
		g.fill(x, y, x + w, y + 12, active ? C_PANEL_2 : hover ? C_HOVER : C_PANEL);
		if (active) {
			g.fill(x, y + 11, x + w, y + 12, C_ACCENT);
		}
		g.text(font, label, x + 5, y + 2, active ? C_TEXT : C_MUTED, false);
		building.add(new Hotspot(x, y, w, 12, action));
		return w;
	}

	// ---------------------------------------------------------------- transferir

	private static final int TRANSFER_LIST_W = 200;
	/** Jogador escolhido (UUID) para receber a transferência. */
	private String transferTarget = "";
	private boolean transferFromAccount = true;
	private int transferScroll;
	private long transferConfirmUntil;

	private List<MarketPayloads.PlayerRow> visiblePlayers() {
		String query = search == null ? "" : search.getValue().trim().toLowerCase(PT_BR);
		List<MarketPayloads.PlayerRow> rows = new ArrayList<>();
		for (MarketPayloads.PlayerRow p : data.players()) {
			if (query.isEmpty() || p.name().toLowerCase(PT_BR).contains(query)) {
				rows.add(p);
			}
		}
		return rows;
	}

	/** Finanças › Transferir: escolher um jogador e enviar dinheiro, sem taxa. */
	private void drawTransfer(GuiGraphicsExtractor g, int mx, int my, int y0, int y1, List<Runnable> tooltips) {
		int x0 = left + 8;
		g.fill(x0, y0, x0 + TRANSFER_LIST_W, y1, C_PANEL);
		g.text(font, Lang.t("Para", "To"), x0 + 6, y0 + 5, C_MUTED, false);
		int listY = y0 + 19;
		int rowH = 14;
		int visible = (y1 - listY - 2) / rowH;
		List<MarketPayloads.PlayerRow> rows = visiblePlayers();
		transferScroll = Math.clamp(transferScroll, 0, Math.max(0, rows.size() - visible));
		if (rows.isEmpty()) {
			g.text(font, data.players().isEmpty() ? Lang.t("Nenhum outro jogador ainda.", "No other players yet.")
					: Lang.t("Ninguém com esse nome.", "Nobody with that name."), x0 + 6, listY + 4, C_DISABLED, false);
		}
		for (int i = 0; i < visible && transferScroll + i < rows.size(); i++) {
			MarketPayloads.PlayerRow p = rows.get(transferScroll + i);
			int ry = listY + i * rowH;
			boolean selected = p.uuid().equals(transferTarget);
			boolean hover = mx >= x0 + 4 && mx < x0 + TRANSFER_LIST_W - 4 && my >= ry && my < ry + rowH - 1;
			g.fill(x0 + 4, ry, x0 + TRANSFER_LIST_W - 4, ry + rowH - 1, selected ? C_PANEL_2 : hover ? C_HOVER : C_PANEL);
			if (selected) {
				g.fill(x0 + 4, ry, x0 + 6, ry + rowH - 1, C_GOLD);
			}
			g.fill(x0 + 10, ry + 5, x0 + 14, ry + 9, p.online() ? C_GREEN : C_DISABLED);
			g.text(font, p.name(), x0 + 18, ry + 3, selected ? C_TEXT : C_MUTED, false);
			if (!p.online()) {
				String off = Lang.t("offline", "offline");
				g.text(font, off, x0 + TRANSFER_LIST_W - 8 - font.width(off), ry + 3, C_DISABLED, false);
			}
			building.add(new Hotspot(x0 + 4, ry, TRANSFER_LIST_W - 8, rowH - 1, () -> {
				transferTarget = p.uuid();
				transferConfirmUntil = 0;
			}));
		}

		// Envio.
		int rx = x0 + TRANSFER_LIST_W + 6;
		int rw = W - 16 - TRANSFER_LIST_W - 6;
		int px = rx + 6;
		int w = rw - 12;
		g.fill(rx, y0, rx + rw, y1, C_PANEL);
		g.text(font, Lang.t("Transferir dinheiro", "Send money"), px, y0 + 5, C_ACCENT, false);
		MarketPayloads.PlayerRow target = null;
		for (MarketPayloads.PlayerRow p : data.players()) {
			if (p.uuid().equals(transferTarget)) {
				target = p;
			}
		}
		labelValue(g, px, y0 + 19, w, Lang.t("Para", "To"), target == null ? Lang.t("escolha na lista", "pick from the list")
				: target.name(), target == null ? C_DISABLED : C_TEXT);
		g.text(font, Lang.tr("Valor $"), px, y0 + 36, C_MUTED, false);

		// De onde sai.
		int half = (w - 3) / 2;
		boolean wallet = !transferFromAccount;
		String walletLabel = Lang.t("Do bolso", "From wallet");
		String accountLabel = Lang.t("Da conta", "From account");
		subTab(g, mx, my, px, y0 + 54, walletLabel, wallet, () -> {
			transferFromAccount = false;
			transferConfirmUntil = 0;
		});
		subTab(g, mx, my, px + half + 3, y0 + 54, accountLabel, !wallet, () -> {
			transferFromAccount = true;
			transferConfirmUntil = 0;
		});
		long available = transferFromAccount ? data.bank().account() : data.balance();
		labelValue(g, px, y0 + 70, w, Lang.t("Disponível", "Available"), Economy.format(available), C_GREEN);
		labelValue(g, px, y0 + 80, w, Lang.t("Taxa", "Fee"), Lang.t("grátis", "free"), C_GREEN);

		long typed = parseMoney(amountBox.getValue());
		boolean confirming = System.currentTimeMillis() < transferConfirmUntil;
		boolean can = !pending && target != null && typed > 0 && typed <= available;
		String label = target == null ? Lang.t("Escolha quem recebe", "Pick who receives")
				: typed <= 0 ? Lang.t("Digite o valor", "Type the amount")
				: typed > available ? Lang.t("Saldo insuficiente", "Not enough money")
				: confirming ? Lang.t("Clique de novo para confirmar", "Click again to confirm")
				: Lang.t("Enviar " + Economy.format(typed) + " para " + target.name(), "Send " + Economy.format(typed) + " to " + target.name());
		String targetId = transferTarget;
		boolean fromAccount = transferFromAccount;
		bigButton(g, mx, my, px, y0 + 96, w, label, can, C_GREEN, () -> {
			if (System.currentTimeMillis() < transferConfirmUntil) {
				transferConfirmUntil = 0;
				pending = true;
				ClientPlayNetworking.send(new MarketPayloads.TransferRequest(targetId, parseMoney(amountBox.getValue()), fromAccount));
				amountBox.setValue("");
			} else {
				transferConfirmUntil = System.currentTimeMillis() + 3000;
			}
		});
		String[] help = {
				Lang.t("O dinheiro cai na conta corrente de quem", "The money goes to the receiver's checking"),
				Lang.t("recebe, mesmo se a pessoa estiver offline.", "account, even if they're offline."),
				Lang.t("Sem taxa. Funciona em qualquer lugar.", "No fee. Works anywhere."),
				Lang.t("Confira o nome: não dá para desfazer.", "Check the name: it can't be undone.")};
		for (int i = 0; i < help.length; i++) {
			g.text(font, help[i], px, y0 + 122 + i * 10, i == 3 ? C_RED : C_DISABLED, false);
		}
	}

	// ---------------------------------------------------------------- banco

	private void bankAction(MarketPayloads.BankAction action, long amount, int id) {
		pending = true;
		ClientPlayNetworking.send(new MarketPayloads.BankRequest(action, amount, id));
	}

	/** Lê "150", "150,50", "1.500,50" ou "150.5" como centavos (0 se inválido). */
	private static long parseMoney(String text) {
		String s = text.replace("$", "").replace(" ", "").trim();
		if (s.isEmpty()) {
			return 0;
		}
		if (s.contains(",")) {
			s = s.replace(".", "").replace(',', '.');
		}
		try {
			double value = Double.parseDouble(s);
			return value <= 0 || value > 9e13 ? 0 : Math.round(value * 100);
		} catch (NumberFormatException e) {
			return 0;
		}
	}

	private void moneyCard(GuiGraphicsExtractor g, int x, int y, int w, String label, long value, int color, String note,
			int noteColor) {
		g.fill(x, y, x + w, y + 23, C_PANEL_2);
		g.text(font, label, x + 5, y + 3, C_MUTED, false);
		String v = Economy.format(value);
		g.text(font, v, x + w - 5 - font.width(v), y + 3, color, !isLight());
		com.cmsj.client.ScrollText.draw(g, font, note, w - 10, x + 5, y + 13, noteColor, false);
	}

	private void drawBank(GuiGraphicsExtractor g, int mx, int my, int y0, int y1, List<Runnable> tooltips) {
		MarketPayloads.BankView bank = data.bank();
		int x0 = left + 8;
		int colW = 206;

		// Conta corrente.
		g.fill(x0, y0, x0 + colW, y1, C_PANEL);
		g.text(font, Lang.tr("Conta corrente"), x0 + 6, y0 + 5, C_ACCENT, false);
		boolean near = bank.nearBranch();
		String branch = near ? Lang.t("● Caixa por perto", "● Cash machine nearby") : Lang.t("○ Longe de um Caixa", "○ No cash machine nearby");
		int branchX = x0 + colW - 6 - font.width(branch);
		g.text(font, branch, branchX, y0 + 5, near ? C_GREEN : C_RED, false);
		if (mx >= branchX && mx < x0 + colW && my >= y0 + 3 && my < y0 + 14) {
			tooltips.add(() -> g.setComponentTooltipForNextFrame(font, List.of(
					Component.literal(Lang.t("Agência", "Bank branch")).withColor(tip(C_GOLD)),
					Component.literal(Lang.t("Depositar e sacar só perto (6 blocos) de um", "Deposit and withdraw only within 6 blocks")).withColor(tip(C_MUTED)),
					Component.literal(Lang.t("Caixa Eletrônico ou do sino de uma vila.", "of a Cash Machine or a village bell.")).withColor(tip(C_MUTED)),
					Component.literal(Lang.t("Receita: blocos de ferro, ouro, vidro e redstone.", "Recipe: iron blocks, gold, glass pane and redstone.")).withColor(tip(C_DISABLED)),
					Component.literal(Lang.t("Empréstimos e ações funcionam em qualquer lugar.", "Loans and stocks work anywhere.")).withColor(tip(C_DISABLED))), mx, my));
		}
		moneyCard(g, x0 + 6, y0 + 17, colW - 12, Lang.tr("No bolso"), data.balance(), C_GOLD, Lang.t("Compra no mercado • " + rate(com.cmsj.data.EconomySettings.bank().deathLoss()) + " some se morrer", "Buys at the market • " + rate(com.cmsj.data.EconomySettings.bank().deathLoss()) + " lost on death"), C_RED);
		moneyCard(g, x0 + 6, y0 + 43, colW - 12, Lang.tr("Na conta"), bank.account(), C_GREEN, Lang.tr("Segura • saque para gastar"), C_MUTED);
		g.text(font, Lang.tr("Valor $"), x0 + 6, y0 + 77, C_MUTED, false);
		long typed = parseMoney(amountBox.getValue());
		int bw = (colW - 16) / 2;
		bigButton(g, mx, my, x0 + 6, y0 + 94, bw, Lang.tr("Depositar"), near && !pending && typed > 0 && data.balance() > 0, C_GREEN,
				() -> bankAction(MarketPayloads.BankAction.DEPOSIT, typed, 0));
		bigButton(g, mx, my, x0 + 10 + bw, y0 + 94, bw, Lang.tr("Sacar"), near && !pending && typed > 0 && bank.account() > 0, C_GOLD,
				() -> bankAction(MarketPayloads.BankAction.WITHDRAW, typed, 0));
		bigButton(g, mx, my, x0 + 6, y0 + 113, bw, Lang.tr("Depositar tudo"), near && !pending && data.balance() > 0, C_GREEN,
				() -> bankAction(MarketPayloads.BankAction.DEPOSIT, Long.MAX_VALUE, 0));
		bigButton(g, mx, my, x0 + 10 + bw, y0 + 113, bw, Lang.tr("Sacar tudo"), near && !pending && bank.account() > 0, C_GOLD,
				() -> bankAction(MarketPayloads.BankAction.WITHDRAW, Long.MAX_VALUE, 0));

		long debt = 0;
		for (MarketPayloads.LoanRow loan : bank.loans()) {
			debt += loan.debt();
		}
		long profit = bank.portfolioValue() - bank.portfolioCost();
		labelValue(g, x0 + 6, y0 + 138, colW - 12, Lang.tr("Ações"), Economy.format(bank.portfolioValue()), C_BLUE);
		if (bank.portfolioCost() > 0) {
			String pl = (profit >= 0 ? "+" : "") + percent((double) profit / bank.portfolioCost(), false);
			g.text(font, pl, x0 + 50, y0 + 138, profit >= 0 ? C_GREEN : C_RED, false);
		}
		labelValue(g, x0 + 6, y0 + 149, colW - 12, Lang.tr("Dívidas"), debt > 0 ? "-" + Economy.format(debt) : Economy.format(0),
				debt > 0 ? C_RED : C_MUTED);
		g.fill(x0 + 6, y0 + 160, x0 + colW - 6, y0 + 161, C_BORDER);
		long invested = 0;
		for (MarketPayloads.InvestmentRow inv : bank.investments()) {
			invested += inv.principal();
		}
		long net = data.balance() + bank.account() + bank.portfolioValue() + invested - debt;
		labelValue(g, x0 + 6, y0 + 165, colW - 12, Lang.tr("Patrimônio"), Economy.format(net), net >= 0 ? C_GOLD : C_RED);

		// Empréstimos.
		int rx = x0 + colW + 6;
		int rw = W - 16 - colW - 6;
		g.fill(rx, y0, rx + rw, y1, C_PANEL);
		g.text(font, Lang.tr("Empréstimos"), rx + 6, y0 + 5, C_ACCENT, false);
		int stars = ReputationLevel.of(data.contracts().reputation()).maxTier;
		String starText = "★".repeat(stars) + "☆".repeat(5 - stars);
		g.text(font, starText, rx + rw - 6 - font.width(starText), y0 + 5, C_GOLD, false);
		g.text(font, Lang.tr("Limite: ") + Economy.format(bank.loanLimit()) + Lang.t(" cada • até " + com.cmsj.data.EconomySettings.bank().maxLoans(), " each • up to " + com.cmsj.data.EconomySettings.bank().maxLoans()), rx + 6, y0 + 19, C_TEXT, false);
		g.text(font, Lang.t("Juros " + rate(com.cmsj.data.EconomySettings.bank().loanRate()) + "/h compostos • prazo " + com.cmsj.data.EconomySettings.bank().loanDays() + " dias", rate(com.cmsj.data.EconomySettings.bank().loanRate()) + "/h compound interest • " + com.cmsj.data.EconomySettings.bank().loanDays() + "-day term"), rx + 6, y0 + 29, C_MUTED, false);
		if (mx >= rx && mx < rx + rw && my >= y0 + 16 && my < y0 + 37) {
			tooltips.add(() -> g.setComponentTooltipForNextFrame(font, List.of(
					Component.literal(Lang.tr("Limite por estrela dos contratos") + "  " + starText).withColor(tip(C_GOLD)),
					Component.literal("★ $10 • ★★ $50 • ★★★ $200 • ★★★★ $750 • ★★★★★ $2.500").withColor(tip(C_MUTED)),
					Component.literal(Lang.t("Juros sobre juros: a dívida cresce " + rate(com.cmsj.data.EconomySettings.bank().loanRate()) + " a cada hora (≈" + rate(Math.pow(1 + com.cmsj.data.EconomySettings.bank().loanRate(), 24) - 1) + "/dia).", "Compound interest: debt grows " + rate(com.cmsj.data.EconomySettings.bank().loanRate()) + " every hour (≈" + rate(Math.pow(1 + com.cmsj.data.EconomySettings.bank().loanRate(), 24) - 1) + "/day).")).withColor(tip(C_MUTED)),
Component.literal(Lang.t("Prazo e juros só correm enquanto você está online.", "Deadline and interest only run while you're online.")).withColor(tip(C_MUTED)),
					Component.literal(Lang.tr("No vencimento o banco cobra da conta corrente.")).withColor(tip(C_MUTED)),
					Component.literal(Lang.t("Se não der: -25 de reputação, juros sobem (" + rate(com.cmsj.data.EconomySettings.bank().overdueRate()) + "/h)", "If it can't: -25 reputation, interest rises (" + rate(com.cmsj.data.EconomySettings.bank().overdueRate()) + "/h)")).withColor(tip(C_RED)),
					Component.literal(Lang.tr("e -10 de reputação por dia de atraso.")).withColor(tip(C_RED))), mx, my));
		}

		if (bank.loans().isEmpty()) {
			g.text(font, Lang.tr("Nenhum empréstimo ativo."), rx + 6, y0 + 44, C_DISABLED, false);
		}
		boolean overdue = false;
		for (int i = 0; i < bank.loans().size() && i < 2; i++) {
			MarketPayloads.LoanRow loan = bank.loans().get(i);
			overdue |= loan.overdueHours() > 0;
			int ly = y0 + 40 + i * 34;
			g.fill(rx + 4, ly, rx + rw - 4, ly + 31, C_PANEL_2);
			if (loan.overdueHours() > 0) {
				g.fill(rx + 4, ly, rx + 6, ly + 31, C_RED);
			}
			g.text(font, Lang.tr("Pegou ") + Economy.format(loan.principal()), rx + 9, ly + 3, C_MUTED, false);
			String owe = Lang.tr("Deve ") + Economy.format(loan.debt());
			g.text(font, owe, rx + rw - 8 - font.width(owe), ly + 3, loan.overdueHours() > 0 ? C_RED : C_GOLD, false);
			String when = loan.overdueHours() > 0 ? Lang.tr("ATRASADO há ") + loan.overdueHours() + "h"
					: Lang.tr("Vence em ") + loan.hoursLeft() + "h";
			g.text(font, when, rx + 9, ly + 18, loan.overdueHours() > 0 || loan.hoursLeft() <= 12 ? C_RED : C_MUTED, false);
			miniButton(g, mx, my, rx + rw - 60, ly + 17, 52, Lang.tr("Pagar"), !pending && (bank.account() + data.balance()) > 0,
					C_GREEN, () -> bankAction(MarketPayloads.BankAction.REPAY_LOAN, 0, loan.id()));
			if (mx >= rx + rw - 60 && mx < rx + rw - 8 && my >= ly + 17 && my < ly + 28) {
				tooltips.add(() -> g.setComponentTooltipForNextFrame(font, List.of(
						Component.literal(Lang.tr("Pagar ") + Economy.format(loan.debt())).withColor(tip(C_GREEN)),
						Component.literal(Lang.tr("Sai primeiro da conta corrente e, se faltar, do bolso.")).withColor(tip(C_MUTED)),
						Component.literal(Lang.tr("Se não der tudo, paga o que tiver.")).withColor(tip(C_MUTED))), mx, my));
			}
		}

		g.text(font, Lang.tr("Novo empréstimo"), rx + 6, y0 + 112, C_MUTED, false);
		boolean canLoan = !pending && bank.loans().size() < 2 && !overdue;
		int lw = (rw - 16) / 3;
		int[] parts = {25, 50, 100};
		for (int i = 0; i < parts.length; i++) {
			long value = Math.max(100, bank.loanLimit() * parts[i] / 100);
			bigButton(g, mx, my, rx + 6 + i * (lw + 2), y0 + 123, lw, Economy.format(value), canLoan, C_BLUE,
					() -> bankAction(MarketPayloads.BankAction.TAKE_LOAN, value, 0));
		}
		String reason = overdue ? Lang.tr("Quite o atrasado para pegar outro.") : bank.loans().size() >= 2 ? Lang.tr("Limite de 2 empréstimos.")
				: Lang.tr("Cai no bolso na hora.");
		g.text(font, reason, rx + 6, y0 + 144, overdue ? C_RED : C_MUTED, false);
		g.text(font, Lang.tr("Mais estrelas nos contratos = mais limite."), rx + 6, y0 + 156, C_DISABLED, false);
		g.text(font, Lang.tr("Atrasar tira reputação dos contratos."), rx + 6, y0 + 167, C_DISABLED, false);
	}

	private void drawFixedIncome(GuiGraphicsExtractor g, int mx, int my, int y0, int y1, List<Runnable> tooltips) {
		int x0 = left + 8;
		int fullW = W - 16;
		g.fill(x0, y0, x0 + fullW, y1, C_PANEL);
		g.text(font, Lang.tr("Valor $"), x0 + 6, y0 + 7, C_MUTED, false);
		String acc = Lang.tr("Na conta: ") + Economy.format(data.bank().account());
		g.text(font, acc, x0 + fullW - 6 - font.width(acc), y0 + 7, C_GREEN, false);
		drawFixedIncomePanel(g, mx, my, x0, fullW, y0 + 6, tooltips);
	}

	private void drawFixedIncomePanel(GuiGraphicsExtractor g, int mx, int my, int rx, int rw, int y0, List<Runnable> tooltips) {
		MarketPayloads.BankView bank = data.bank();
		var settings = com.cmsj.data.EconomySettings.fixedIncome();
		g.text(font, Lang.t("Rendimento garantido, sem saque antes.", "Guaranteed return, no early withdrawal."),
				rx + 6, y0 + 19, C_TEXT, false);
		g.text(font, Lang.t("Sai da conta corrente • valor no campo acima", "From your account • amount in the box above"),
				rx + 6, y0 + 30, C_MUTED, false);
		long typed = parseMoney(amountBox.getValue());
		boolean full = bank.investments().size() >= settings.maxActive();
		boolean can = !pending && !full && typed >= settings.minAmount() && typed <= bank.account();
		int n = Math.max(1, settings.terms().size());
		int bw = (rw - 12 - (n - 1) * 2) / n;
		for (int i = 0; i < settings.terms().size(); i++) {
			var term = settings.terms().get(i);
			int index = i;
			int bx = rx + 6 + i * (bw + 2);
			bigButton(g, mx, my, bx, y0 + 42, bw, term.days() + Lang.t("d +", "d +") + rate(term.effectiveRate()), can, C_GREEN,
					() -> bankAction(MarketPayloads.BankAction.INVEST, typed, index));
			if (mx >= bx && mx < bx + bw && my >= y0 + 42 && my < y0 + 58) {
				long payout = Math.round(Math.max(typed, 0) * (1 + term.effectiveRate()));
				tooltips.add(() -> g.setComponentTooltipForNextFrame(font, List.of(
						Component.literal(Lang.t("Aplicar por " + term.days() + " dia(s)", "Invest for " + term.days() + " day(s)")).withColor(tip(C_GREEN)),
						Component.literal(typed > 0 ? Economy.format(typed) + " → " + Economy.format(payout)
								: Lang.t("Digite o valor no campo \"Valor $\".", "Type the amount in the \"Valor $\" box.")).withColor(tip(C_GOLD)),
						Component.literal(Lang.t("Mínimo " + Economy.format(settings.minAmount()) + " • até " + settings.maxActive() + " aplicações",
								"Minimum " + Economy.format(settings.minAmount()) + " • up to " + settings.maxActive() + " investments")).withColor(tip(C_MUTED)),
						Component.literal(Lang.t("O dinheiro fica preso até o vencimento.", "The money is locked until maturity.")).withColor(tip(C_RED))), mx, my));
			}
		}
		String reason = full ? Lang.t("Limite de " + settings.maxActive() + " aplicações.", "Limit of " + settings.maxActive() + " investments.")
				: typed > bank.account() ? Lang.t("Valor maior que o saldo da conta.", "Amount above your account balance.")
				: typed > 0 && typed < settings.minAmount() ? Lang.t("Mínimo de " + Economy.format(settings.minAmount()) + ".", "Minimum " + Economy.format(settings.minAmount()) + ".")
				: Lang.t("Rende mais quanto maior o prazo.", "Longer terms pay more.");
		g.text(font, reason, rx + 6, y0 + 61, full || typed > bank.account() ? C_RED : C_MUTED, false);

		if (bank.investments().isEmpty()) {
			g.text(font, Lang.t("Nenhuma aplicação ativa.", "No active investments."), rx + 6, y0 + 78, C_DISABLED, false);
		}
		for (int i = 0; i < bank.investments().size() && i < 3; i++) {
			MarketPayloads.InvestmentRow inv = bank.investments().get(i);
			int ly = y0 + 74 + i * 29;
			g.fill(rx + 4, ly, rx + rw - 4, ly + 26, C_PANEL_2);
			g.text(font, Economy.format(inv.principal()) + " → ", rx + 9, ly + 3, C_MUTED, false);
			g.text(font, Economy.format(inv.payout()), rx + 9 + font.width(Economy.format(inv.principal()) + " → "), ly + 3, C_GREEN, false);
			String when = Lang.t("vence em ", "matures in ") + hoursText(inv.hoursLeft());
			g.text(font, when, rx + rw - 8 - font.width(when), ly + 3, C_MUTED, false);
			double progress = 1.0 - (double) inv.hoursLeft() / Math.max(1, inv.totalHours());
			g.fill(rx + 9, ly + 16, rx + rw - 9, ly + 19, C_PANEL);
			g.fill(rx + 9, ly + 16, rx + 9 + (int) ((rw - 18) * Math.clamp(progress, 0, 1)), ly + 19, C_GREEN);
		}
		g.text(font, Lang.t("O prazo só corre com você online.", "The term only runs while you're online."),
				rx + 6, y0 + 167, C_DISABLED, false);
	}

	private void drawInsurance(GuiGraphicsExtractor g, int mx, int my, int y0, int y1, List<Runnable> tooltips) {
		int x0 = left + 8;
		int fullW = W - 16;
		g.fill(x0, y0, x0 + fullW, y1, C_PANEL);
		g.text(font, Lang.t("Seguro de vida", "Life insurance"), x0 + 6, y0 + 5, C_ACCENT, false);
		drawInsurancePanel(g, mx, my, x0, fullW, y0 + 4, tooltips);
	}

	private void drawInsurancePanel(GuiGraphicsExtractor g, int mx, int my, int rx, int rw, int y0, List<Runnable> tooltips) {
		MarketPayloads.BankView bank = data.bank();
		var settings = com.cmsj.data.EconomySettings.insurance();
		double normal = com.cmsj.data.EconomySettings.bank().deathLoss();
		double insured = Math.min(normal, settings.deathLoss());
		boolean active = bank.insurancePlan() >= 0 && bank.insurancePlan() < settings.plans().size();
		if (active) {
			g.text(font, Lang.t("Seguro ativo", "Insurance active"), rx + 6, y0 + 19, C_GREEN, false);
			String bill = Lang.t("próxima diária em ", "next fee in ") + hoursText(bank.insuranceHoursToBill());
			g.text(font, bill, rx + rw - 6 - font.width(bill), y0 + 19, C_MUTED, false);
		} else {
			g.text(font, Lang.t("Sem seguro", "No insurance"), rx + 6, y0 + 19, C_RED, false);
		}
		g.text(font, Lang.t("Ao morrer perde " + rate(insured) + " do bolso coberto,", "On death you lose " + rate(insured) + " of the covered pocket,"),
				rx + 6, y0 + 31, C_MUTED, false);
		g.text(font, Lang.t("não " + rate(normal) + ". O que passar da cobertura, " + rate(normal) + ".", "not " + rate(normal) + ". Above the coverage, " + rate(normal) + "."),
				rx + 6, y0 + 41, C_MUTED, false);

		for (int i = 0; i < settings.plans().size(); i++) {
			var plan = settings.plans().get(i);
			int index = i;
			boolean mine = active && bank.insurancePlan() == i;
			int ly = y0 + 55 + i * 30;
			g.fill(rx + 4, ly, rx + rw - 4, ly + 27, C_PANEL_2);
			if (mine) {
				g.fill(rx + 4, ly, rx + 6, ly + 27, C_GREEN);
			}
			g.text(font, Lang.t("Cobre até ", "Covers up to ") + Economy.format(plan.coverage()), rx + 9, ly + 4, C_TEXT, false);
			g.text(font, Economy.format(plan.dailyPrice()) + Lang.t("/dia", "/day"), rx + 9, ly + 15, C_GOLD, false);
			long saved = Math.round(plan.coverage() * (normal - insured));
			String save = Lang.t("salva até ", "saves up to ") + Economy.format(saved);
			g.text(font, save, rx + 9 + font.width(Economy.format(plan.dailyPrice()) + Lang.t("/dia", "/day")) + 8, ly + 15, C_DISABLED, false);
			miniButton(g, mx, my, rx + rw - 66, ly + 3, 58, mine ? Lang.t("Ativo", "Active") : Lang.t("Contratar", "Sign up"),
					!pending && !mine, C_GREEN, () -> bankAction(MarketPayloads.BankAction.INSURE, 0, index));
		}
		int cy = y0 + 55 + settings.plans().size() * 30 + 2;
		if (active) {
			miniButton(g, mx, my, rx + 6, cy, 90, Lang.t("Cancelar seguro", "Cancel insurance"), !pending, C_RED,
					() -> bankAction(MarketPayloads.BankAction.INSURE, 0, -1));
		}
		g.text(font, Lang.t("A diária sai da conta (ou do bolso) a cada", "The fee comes from your account (or pocket)"),
				rx + 6, y0 + 156, C_DISABLED, false);
		g.text(font, Lang.t("24h online. Sem dinheiro, o seguro é cancelado.", "every 24h online. No money, no insurance."),
				rx + 6, y0 + 167, C_DISABLED, false);
	}

	/** "5d 3h" ou "7h". */
	private static String hoursText(int hours) {
		int d = hours / MarketEngine.HOURS_PER_DAY;
		int h = hours % MarketEngine.HOURS_PER_DAY;
		return d > 0 ? d + "d " + h + "h" : h + "h";
	}

	// ---------------------------------------------------------------- terras

	private static final int LAND_LIST_W = 236;
	private EditBox friendBox;
	/** Chunk escolhido no mapa (coordenadas de chunk do mundo); null = o do jogador. */
	private int[] landSelected;
	private int landScroll;

	private static int landColor(int type) {
		return switch (type) {
			case LandPayloads.MINE -> C_LAND_MINE;
			case LandPayloads.FRIEND -> C_LAND_FRIEND;
			case LandPayloads.OTHER -> C_LAND_OTHER;
			case LandPayloads.BLOCKED -> C_LAND_BLOCKED;
			case LandPayloads.UNKNOWN -> C_LAND_UNKNOWN;
			case LandPayloads.FIRM -> C_LAND_FIRM;
			default -> C_LAND_FREE;
		};
	}

	private static String landStatus(int type) {
		return switch (type) {
			case LandPayloads.MINE -> Lang.t("Seu terreno", "Your plot");
			case LandPayloads.FRIEND -> Lang.t("Terreno de amigo", "Friend's plot");
			case LandPayloads.OTHER -> Lang.t("Terreno de outro jogador", "Another player's plot");
			case LandPayloads.BLOCKED -> Lang.t("Área protegida", "Protected area");
			case LandPayloads.UNKNOWN -> Lang.t("Não carregado", "Not loaded");
			case LandPayloads.FIRM -> Lang.t("Terreno da sua empresa", "Your company's plot");
			default -> Lang.t("Livre", "For sale");
		};
	}

	private static String dimensionName(String id) {
		return switch (id) {
			case "minecraft:overworld" -> Lang.t("Superfície", "Overworld");
			case "minecraft:the_nether" -> "Nether";
			case "minecraft:the_end" -> "End";
			default -> id.replace("minecraft:", "");
		};
	}

	private void landRequest(LandPayloads.Action action, int x, int z, String text) {
		pending = true;
		ClientPlayNetworking.send(new LandPayloads.Request(action, x, z, text));
	}

	private void drawLandMap(GuiGraphicsExtractor g, int mx, int my, int y0, int y1, List<Runnable> tooltips) {
		LandPayloads.LandView land = data.land();
		var settings = com.cmsj.data.EconomySettings.land();
		int x0 = left + 8;
		int fullW = W - 16;
		g.fill(x0, y0, x0 + fullW, y1, C_PANEL);
		int r = land.radius();
		int size = r * 2 + 1;
		int cell = Math.max(4, (y1 - y0 - 8) / size);
		int mapX = x0 + 4;
		int mapY = y0 + 4;
		int mapW = cell * size;
		if (landSelected == null || Math.abs(landSelected[0] - land.centerX()) > r || Math.abs(landSelected[1] - land.centerZ()) > r) {
			landSelected = new int[] {land.centerX(), land.centerZ()};
		}
		g.fill(mapX - 1, mapY - 1, mapX + mapW + 1, mapY + mapW + 1, C_BORDER);
		for (int dz = -r; dz <= r; dz++) {
			for (int dx = -r; dx <= r; dx++) {
				int cx = mapX + (dx + r) * cell;
				int cy = mapY + (dz + r) * cell;
				int type = land.cell(dx, dz);
				g.fill(cx, cy, cx + cell - 1, cy + cell - 1, landColor(type));
				if (type == LandPayloads.BLOCKED) {
					g.fill(cx + 2, cy + 2, cx + cell - 3, cy + cell - 3, shade(C_LAND_BLOCKED, 0.7));
				}
				int wx = land.centerX() + dx;
				int wz = land.centerZ() + dz;
				boolean hover = mx >= cx && mx < cx + cell - 1 && my >= cy && my < cy + cell - 1;
				if (wx == landSelected[0] && wz == landSelected[1]) {
					g.outline(cx - 1, cy - 1, cell + 1, cell + 1, C_GOLD);
				} else if (hover) {
					g.outline(cx - 1, cy - 1, cell + 1, cell + 1, C_TEXT);
				}
				building.add(new Hotspot(cx, cy, cell - 1, cell - 1, () -> landSelected = new int[] {wx, wz}));
				if (hover) {
					String label = land.label(dx, dz);
					List<Component> lines = new ArrayList<>();
					lines.add(Component.literal(Lang.t("Chunk ", "Chunk ") + wx + ", " + wz + "  (" + (wx * 16) + ", " + (wz * 16) + ")").withColor(tip(C_TEXT)));
					lines.add(Component.literal(landStatus(type) + (label.isEmpty() ? "" : ": " + label)).withColor(tip(landColor(type) | 0xFF404040)));
					tooltips.add(() -> g.setComponentTooltipForNextFrame(font, lines, mx, my));
				}
			}
		}
		// Você está aqui.
		int px = mapX + r * cell + cell / 2;
		int py = mapY + r * cell + cell / 2;
		g.fill(px - 2, py - 2, px + 2, py + 2, C_TEXT);
		g.text(font, "N", mapX + mapW + 3, mapY, C_MUTED, false);
		g.text(font, "↑", mapX + mapW + 4, mapY + 9, C_MUTED, false);

		// Painel do chunk escolhido.
		int rx = mapX + mapW + 14;
		int rw = x0 + fullW - 6 - rx;
		int sx = landSelected[0];
		int sz = landSelected[1];
		int type = land.cell(sx - land.centerX(), sz - land.centerZ());
		String label = land.label(sx - land.centerX(), sz - land.centerZ());
		g.text(font, Lang.t("Terreno ", "Plot ") + sx + ", " + sz, rx, y0 + 6, C_ACCENT, false);
		com.cmsj.client.ScrollText.draw(g, font, Lang.t("Blocos X ", "Blocks X ") + (sx * 16) + "…" + (sx * 16 + 15) + "  Z " + (sz * 16) + "…" + (sz * 16 + 15)
				+ " • " + dimensionName(land.dimension()), rw, rx, y0 + 18, C_MUTED, false);
		g.fill(rx, y0 + 31, rx + 8, y0 + 39, landColor(type));
		com.cmsj.client.ScrollText.draw(g, font, landStatus(type) + (label.isEmpty() ? "" : ": " + label), rw - 12, rx + 12, y0 + 31, C_TEXT, false);

		int by = y0 + 50;
		long money = data.bank().account() + data.balance();
		if (!land.allowed()) {
			g.text(font, Lang.t("Não dá para comprar terreno", "You can't buy land"), rx, by, C_RED, false);
			g.text(font, Lang.t("nesta dimensão.", "in this dimension."), rx, by + 11, C_RED, false);
		} else if (type == LandPayloads.FREE) {
			boolean full = land.plots().size() >= settings.maxPlots();
			labelValue(g, rx, by, rw, Lang.t("Preço", "Price"), Economy.format(land.nextPrice()), C_GOLD);
			labelValue(g, rx, by + 11, rw, Lang.t("IPTU", "Land tax"), Economy.format(settings.dailyTax()) + Lang.t("/dia", "/day"), C_MUTED);
			boolean can = !pending && !full && land.owed() <= 0 && money >= land.nextPrice();
			bigButton(g, mx, my, rx, by + 26, rw, Lang.t("Comprar terreno", "Buy plot"), can, C_GREEN,
					() -> landRequest(LandPayloads.Action.BUY, sx, sz, ""));
			String why = full ? Lang.t("Limite de " + settings.maxPlots() + " terrenos.", "Limit of " + settings.maxPlots() + " plots.")
					: land.owed() > 0 ? Lang.t("Pague o IPTU atrasado antes.", "Pay your overdue land tax first.")
					: money < land.nextPrice() ? Lang.t("Falta dinheiro (conta + bolso).", "Not enough money (account + pocket).")
					: Lang.t("Sai da conta e, se faltar, do bolso.", "From your account, then your pocket.");
			com.cmsj.client.ScrollText.draw(g, font, why, rw, rx, by + 46, can ? C_MUTED : C_RED, false);
		} else if (type == LandPayloads.MINE || (type == LandPayloads.FIRM && ownsPlot(land, sx, sz))) {
			long back = 0;
			for (LandPayloads.PlotRow p : land.plots()) {
				if (p.x() == sx && p.z() == sz && p.dimension().equals(land.dimension())) {
					back = Math.round(p.paid() * settings.refund());
				}
			}
			long refund = back;
			g.text(font, Lang.t("Só você e seus amigos constroem aqui.", "Only you and your friends build here."), rx, by, C_GREEN, false);
			bigButton(g, mx, my, rx, by + 26, rw, Lang.t("Vender por ", "Sell for ") + Economy.format(refund), !pending, C_RED,
					() -> landRequest(LandPayloads.Action.SELL, sx, sz, land.dimension()));
			g.text(font, Lang.t("Devolve " + rate(settings.refund()) + " do que pagou, na conta.", "Refunds " + rate(settings.refund()) + " of the price to your account."),
					rx, by + 46, C_MUTED, false);
		} else if (type == LandPayloads.BLOCKED) {
			g.text(font, Lang.t("Perto de " + label + ":", "Near a " + label + ":"), rx, by, C_PURPLE, false);
			g.text(font, Lang.t("não dá para comprar aqui.", "can't be bought."), rx, by + 11, C_PURPLE, false);
			g.text(font, Lang.t("Estruturas no subsolo (minas,", "Underground structures (mines,"), rx, by + 26, C_DISABLED, false);
			g.text(font, Lang.t("ancient city) não bloqueiam.", "ancient city) don't block."), rx, by + 37, C_DISABLED, false);
		} else if (type == LandPayloads.UNKNOWN) {
			g.text(font, Lang.t("Chunk ainda não carregado.", "Chunk not loaded yet."), rx, by, C_MUTED, false);
			g.text(font, Lang.t("Chegue mais perto para ver.", "Get closer to see it."), rx, by + 11, C_MUTED, false);
		} else {
			boolean canBuild = type == LandPayloads.FRIEND || type == LandPayloads.FIRM;
			g.text(font, canBuild ? Lang.t("Você pode construir aqui.", "You can build here.")
					: Lang.t("Só o dono e os amigos dele", "Only the owner and their"), rx, by, canBuild ? C_GREEN : C_MUTED, false);
			if (type == LandPayloads.OTHER) {
				g.text(font, Lang.t("constroem aqui.", "friends build here."), rx, by + 11, C_MUTED, false);
			}
			if (land.operator()) {
				// Operador: libera o terreno pela tela (o dono recebe a devolução).
				bigButton(g, mx, my, rx, by + 26, rw, Lang.t("Liberar terreno (admin)", "Release plot (admin)"), !pending, C_RED,
						() -> landRequest(LandPayloads.Action.SELL, sx, sz, land.dimension()));
			}
		}

		// Legenda.
		int ly = y1 - 34;
		int lx = rx;
		boolean inFirm = data.firm().firmId() >= 0;
		int[] types = inFirm
				? new int[]{LandPayloads.FREE, LandPayloads.MINE, LandPayloads.FIRM, LandPayloads.FRIEND, LandPayloads.OTHER, LandPayloads.BLOCKED}
				: new int[]{LandPayloads.FREE, LandPayloads.MINE, LandPayloads.FRIEND, LandPayloads.OTHER, LandPayloads.BLOCKED};
		String[] names = inFirm
				? new String[]{Lang.t("Livre", "Free"), Lang.t("Seu", "Yours"), Lang.t("Empresa", "Company"), Lang.t("Amigo", "Friend"),
						Lang.t("Outro", "Other"), Lang.t("Vila etc.", "Village etc.")}
				: new String[]{Lang.t("Livre", "Free"), Lang.t("Seu", "Yours"), Lang.t("Amigo", "Friend"), Lang.t("Outro", "Other"),
						Lang.t("Vila etc.", "Village etc.")};
		for (int i = 0; i < types.length; i++) {
			int w = font.width(names[i]) + 14;
			if (lx + w > rx + rw) {
				lx = rx;
				ly += 11;
			}
			g.fill(lx, ly + 1, lx + 7, ly + 8, landColor(types[i]));
			g.text(font, names[i], lx + 10, ly, C_MUTED, false);
			lx += w + 4;
		}
		g.text(font, Lang.t("Meus terrenos: ", "My plots: ") + land.plots().size() + "/" + settings.maxPlots(), rx, y1 - 11, C_DISABLED, false);
		String borderLabel = land.borders() ? Lang.t("Bordas: sim", "Borders: on") : Lang.t("Bordas: não", "Borders: off");
		int borderW = font.width(borderLabel) + 10;
		int borderX = rx + rw - borderW;
		miniButton(g, mx, my, borderX, y1 - 13, borderW, borderLabel, !pending, land.borders() ? C_GREEN : C_BORDER,
				() -> landRequest(LandPayloads.Action.TOGGLE_BORDERS, 0, 0, ""));
		if (mx >= borderX && mx < borderX + borderW && my >= y1 - 13 && my < y1 - 2) {
			tooltips.add(() -> g.setComponentTooltipForNextFrame(font, List.of(
					Component.literal(Lang.t("Borda dos terrenos", "Plot borders")).withColor(tip(C_GOLD)),
					Component.literal(Lang.t("Uma cerca de partículas marca a divisa,", "A particle fence marks the edge,")).withColor(tip(C_MUTED)),
					Component.literal(Lang.t("até 14 blocos de você. Desligada por padrão.", "within 14 blocks of you. Off by default.")).withColor(tip(C_MUTED)),
					Component.literal(Lang.t("Verde: seu • azul: amigo • vermelho: outro.", "Green: yours • blue: friend • red: other.")).withColor(tip(C_MUTED))), mx, my));
		}
	}

	private void drawMyLand(GuiGraphicsExtractor g, int mx, int my, int y0, int y1, List<Runnable> tooltips) {
		LandPayloads.LandView land = data.land();
		var settings = com.cmsj.data.EconomySettings.land();
		int x0 = left + 8;
		// Lista dos terrenos.
		g.fill(x0, y0, x0 + LAND_LIST_W, y1, C_PANEL);
		g.text(font, Lang.t("Meus terrenos ", "My plots ") + land.plots().size() + "/" + settings.maxPlots(), x0 + 6, y0 + 5, C_ACCENT, false);
		int rowH = 14;
		int listY = y0 + 18;
		int visible = (y1 - listY - 2) / rowH;
		int maxScroll = Math.max(0, land.plots().size() - visible);
		landScroll = Math.clamp(landScroll, 0, maxScroll);
		if (land.plots().isEmpty()) {
			g.text(font, Lang.t("Nenhum terreno ainda.", "No plots yet."), x0 + 6, listY + 4, C_DISABLED, false);
			g.text(font, Lang.t("Compre pela aba Mapa.", "Buy one in the Map tab."), x0 + 6, listY + 15, C_DISABLED, false);
		}
		for (int i = 0; i < visible && landScroll + i < land.plots().size(); i++) {
			LandPayloads.PlotRow plot = land.plots().get(landScroll + i);
			int ry = listY + i * rowH;
			g.fill(x0 + 4, ry, x0 + LAND_LIST_W - 4, ry + rowH - 1, C_PANEL_2);
			String where = (plot.x() * 16) + ", " + (plot.z() * 16);
			g.text(font, where, x0 + 8, ry + 3, C_TEXT, false);
			g.text(font, dimensionName(plot.dimension()), x0 + 12 + font.width(where), ry + 3, C_DISABLED, false);
			long back = Math.round(plot.paid() * settings.refund());
			String label = Lang.t("Vender ", "Sell ") + Economy.format(back);
			int bw = font.width(label) + 10;
			miniButton(g, mx, my, x0 + LAND_LIST_W - 6 - bw, ry + 1, bw, label, !pending, C_RED,
					() -> landRequest(LandPayloads.Action.SELL, plot.x(), plot.z(), plot.dimension()));
			if (mx >= x0 + 4 && mx < x0 + LAND_LIST_W - 8 - bw && my >= ry && my < ry + rowH - 1) {
				tooltips.add(() -> g.setComponentTooltipForNextFrame(font, List.of(
						Component.literal(Lang.t("Chunk ", "Chunk ") + plot.x() + ", " + plot.z()).withColor(tip(C_TEXT)),
						Component.literal(Lang.t("Blocos X ", "Blocks X ") + (plot.x() * 16) + "…" + (plot.x() * 16 + 15) + "  Z " + (plot.z() * 16) + "…"
								+ (plot.z() * 16 + 15)).withColor(tip(C_MUTED)),
						Component.literal(Lang.t("Pago: ", "Paid: ") + Economy.format(plot.paid())).withColor(tip(C_GOLD))), mx, my));
			}
		}
		if (maxScroll > 0) {
			int trackX = x0 + LAND_LIST_W - 3;
			int trackH = visible * rowH - 1;
			int thumbH = Math.max(10, trackH * visible / land.plots().size());
			int thumbY = listY + (trackH - thumbH) * landScroll / maxScroll;
			g.fill(trackX, listY, trackX + 2, listY + trackH, C_PANEL_2);
			g.fill(trackX, thumbY, trackX + 2, thumbY + thumbH, C_BORDER);
		}

		// IPTU.
		int rx = x0 + LAND_LIST_W + 6;
		int rw = W - 16 - LAND_LIST_W - 6;
		g.fill(rx, y0, rx + rw, y1, C_PANEL);
		g.text(font, Lang.t("IPTU", "Land tax"), rx + 6, y0 + 5, C_ACCENT, false);
		long perDay = settings.dailyTax() * land.plots().size();
		labelValue(g, rx + 6, y0 + 18, rw - 12, Lang.t("Por dia", "Per day"), Economy.format(perDay), C_TEXT);
		labelValue(g, rx + 6, y0 + 29, rw - 12, Lang.t("Próxima cobrança", "Next bill"), land.plots().isEmpty() ? "—" : hoursText(land.hoursToTax()), C_MUTED);
		if (land.owed() > 0) {
			labelValue(g, rx + 6, y0 + 40, rw - 12, Lang.t("Atrasado", "Overdue"), Economy.format(land.owed()), C_RED);
			int chances = Math.max(0, settings.graceDays() - land.overdueDays() + 1);
			com.cmsj.client.ScrollText.draw(g, font, Lang.t("Mais " + chances + " cobrança(s) sem pagar: perde um terreno.",
					chances + " more missed bill(s): you lose a plot."), rw - 70, rx + 6, y0 + 53, C_RED, false);
			miniButton(g, mx, my, rx + rw - 58, y0 + 51, 52, Lang.t("Pagar", "Pay"), !pending, C_GREEN,
					() -> landRequest(LandPayloads.Action.PAY_TAX, 0, 0, ""));
		} else {
			g.text(font, Lang.t("Em dia. Só conta com você online.", "Up to date. Only runs while online."), rx + 6, y0 + 42, C_GREEN, false);
			g.text(font, Lang.t("Cobra da conta e, se faltar, do bolso.", "From your account, then your pocket."), rx + 6, y0 + 53, C_DISABLED, false);
		}
		if (mx >= rx && mx < rx + rw && my >= y0 && my < y0 + 40) {
			tooltips.add(() -> g.setComponentTooltipForNextFrame(font, List.of(
					Component.literal(Lang.t("IPTU", "Land tax")).withColor(tip(C_GOLD)),
					Component.literal(Lang.t(Economy.format(settings.dailyTax()) + " por terreno a cada 24 h com você online.",
							Economy.format(settings.dailyTax()) + " per plot every 24 h while you're online.")).withColor(tip(C_MUTED)),
					Component.literal(Lang.t("Sem dinheiro, vira dívida. Depois de " + settings.graceDays() + " cobranças",
							"Unpaid tax becomes debt. After " + settings.graceDays() + " missed bills")).withColor(tip(C_MUTED)),
					Component.literal(Lang.t("sem pagar, o terreno mais novo é perdido.", "the newest plot is lost.")).withColor(tip(C_RED))), mx, my));
		}

		// Amigos.
		g.fill(rx + 4, y0 + 68, rx + rw - 4, y0 + 69, C_BORDER);
		g.text(font, Lang.t("Amigos ", "Friends ") + land.friends().size(), rx + 6, y0 + 74, C_ACCENT, false);
		com.cmsj.client.ScrollText.draw(g, font, Lang.t("Podem construir em todos os seus terrenos.", "Can build on all your plots."),
				rw - 12, rx + 6, y0 + 85, C_MUTED, false);
		boolean canAdd = !pending && !friendBox.getValue().isBlank();
		miniButton(g, mx, my, rx + rw - 60, y0 + 100, 54, Lang.t("Adicionar", "Add"), canAdd, C_GREEN, this::addFriend);
		if (land.friends().isEmpty()) {
			g.text(font, Lang.t("O jogador precisa estar online.", "The player must be online."), rx + 6, y0 + 118, C_DISABLED, false);
		}
		for (int i = 0; i < land.friends().size() && i < 4; i++) {
			LandPayloads.FriendRow friend = land.friends().get(i);
			int fy = y0 + 118 + i * 14;
			g.fill(rx + 4, fy, rx + rw - 4, fy + 13, C_PANEL_2);
			g.text(font, friend.name(), rx + 8, fy + 3, C_TEXT, false);
			miniButton(g, mx, my, rx + rw - 17, fy + 1, 11, "x", !pending, C_RED,
					() -> landRequest(LandPayloads.Action.UNTRUST, 0, 0, friend.uuid()));
		}
		if (land.friends().size() > 4) {
			g.text(font, "+" + (land.friends().size() - 4), rx + 6, y1 - 11, C_DISABLED, false);
		}
	}

	// ---------------------------------------------------------------- melhorias de terreno

	private static final int ESTATE_LIST_W = 138;
	private EditBox welcomeBox;
	/** Propriedade e texto do servidor que estão na caixa; muda quando se troca de propriedade ou se salva. */
	private String welcomeFor = "";
	private String estateSelected = "";
	private int estateScroll;
	private int travelScroll;
	private boolean travelling;

	private static String estateKey(LandPayloads.EstateRow e) {
		return e.dimension() + "|" + e.x() + "|" + e.z();
	}

	/** A propriedade escolhida; sem escolha, a que o jogador está pisando ou a maior. */
	private LandPayloads.EstateRow estate() {
		LandPayloads.EstateRow first = null;
		for (LandPayloads.EstateRow e : data.land().estates()) {
			if (estateKey(e).equals(estateSelected)) {
				return e;
			}
			if (first == null || (e.here() && !first.here())) {
				first = e;
			}
		}
		return first;
	}

	private void saveWelcome() {
		LandPayloads.EstateRow e = estate();
		if (!pending && e != null && !welcomeBox.getValue().isBlank()) {
			landRequest(LandPayloads.Action.WELCOME_TEXT, e.x(), e.z(), e.dimension() + "|" + welcomeBox.getValue());
		}
	}

	private void drawLandUpgrades(GuiGraphicsExtractor g, int mx, int my, int y0, int y1, List<Runnable> tooltips) {
		var estates = data.land().estates();
		var types = com.cmsj.land.LandUpgrades.Type.values();
		int x0 = left + 8;
		g.fill(x0, y0, x0 + ESTATE_LIST_W, y1, C_PANEL);
		g.text(font, Lang.t("Propriedades ", "Estates ") + estates.size(), x0 + 6, y0 + 5, C_ACCENT, false);
		LandPayloads.EstateRow selected = estate();
		int rowH = 24;
		int listY = y0 + 18;
		int visible = (y1 - listY - 2) / rowH;
		estateScroll = Math.clamp(estateScroll, 0, Math.max(0, estates.size() - visible));
		for (int i = 0; i < visible && estateScroll + i < estates.size(); i++) {
			LandPayloads.EstateRow e = estates.get(estateScroll + i);
			int ry = listY + i * rowH;
			boolean on = e == selected;
			boolean hover = mx >= x0 + 4 && mx < x0 + ESTATE_LIST_W - 4 && my >= ry && my < ry + rowH - 2;
			g.fill(x0 + 4, ry, x0 + ESTATE_LIST_W - 4, ry + rowH - 2, on || hover ? C_HOVER : C_PANEL_2);
			if (on) {
				g.fill(x0 + 4, ry, x0 + 6, ry + rowH - 2, C_GOLD);
			}
			String plots = e.plots() + (e.plots() == 1 ? Lang.t(" terreno", " plot") : Lang.t(" terrenos", " plots"));
			g.text(font, plots, x0 + 10, ry + 2, C_TEXT, false);
			if (e.here()) {
				String here = Lang.t("● aqui", "● here");
				com.cmsj.client.ScrollText.draw(g, font, here, ESTATE_LIST_W - 24 - font.width(plots), x0 + 16 + font.width(plots), ry + 2, C_GREEN, false);
			}
			com.cmsj.client.ScrollText.draw(g, font, e.x() * 16 + ", " + e.z() * 16 + " • " + dimensionName(e.dimension()),
					ESTATE_LIST_W - 18, x0 + 10, ry + 12, C_MUTED, false);
			building.add(new Hotspot(x0 + 4, ry, ESTATE_LIST_W - 8, rowH - 2, () -> estateSelected = estateKey(e)));
		}

		int rx = x0 + ESTATE_LIST_W + 6;
		int rw = W - 16 - ESTATE_LIST_W - 6;
		if (selected == null) {
			welcomeBox.setVisible(false);
			g.fill(rx, y0, rx + rw, y1, C_PANEL);
			g.text(font, Lang.t("Compre um terreno na aba Mapa primeiro.", "Buy a plot in the Map tab first."), rx + 8, y0 + 8, C_MUTED, false);
			return;
		}
		long money = data.bank().account() + data.balance();
		int cardH = (y1 - y0 - 14) / 3;
		for (int i = 0; i < types.length; i++) {
			var type = types[i];
			int state = i < selected.states().length ? selected.states()[i] : 0;
			int cy = y0 + i * cardH;
			String target = selected.dimension() + "|" + type.name();
			g.fill(rx, cy, rx + rw, cy + cardH - 3, C_PANEL);
			g.fill(rx, cy, rx + 2, cy + cardH - 3, state == 1 ? C_GREEN : state == 2 ? C_RED : C_BORDER);
			g.text(font, type.label(), rx + 8, cy + 5, C_GOLD, false);
			int bw = 84;
			int bx = rx + rw - bw - 5;
			if (state == 0) {
				long price = type.cost();
				miniButton(g, mx, my, bx, cy + 4, bw, Economy.format(price), !pending && money >= price, C_GREEN,
						() -> landRequest(LandPayloads.Action.UPGRADE_BUY, selected.x(), selected.z(), target));
			} else {
				miniButton(g, mx, my, bx, cy + 4, bw, state == 1 ? Lang.t("✔ Ligado", "✔ On") : Lang.t("✖ Desligado", "✖ Off"), !pending,
						state == 1 ? C_GREEN : C_RED,
						() -> landRequest(LandPayloads.Action.UPGRADE_TOGGLE, selected.x(), selected.z(), target));
			}
			String description = switch (type) {
				case LIGHTING -> Lang.t("Monstros não nascem aqui, nem no escuro.\nGeradores (spawners) continuam funcionando.",
						"Monsters don't spawn here, even in the dark.\nMob spawners still work.");
				case WELCOME -> Lang.t("Mensagem para quem entra na propriedade,\nseguida do seu nome.",
						"A message for whoever enters the estate,\nfollowed by your name.");
				case TRAVEL -> Lang.t("Viaje para cá a partir de qualquer Caixa.\nVale para você, amigos e empresa.",
						"Travel here from any Cash Machine.\nFor you, your friends and company.");
			};
			String[] lines = description.split("\n");
			for (int l = 0; l < lines.length; l++) {
				com.cmsj.client.ScrollText.draw(g, font, lines[l], rw - 14, rx + 8, cy + 18 + l * 10, C_MUTED, false);
			}
			int ly = cy + 40;
			if (type == com.cmsj.land.LandUpgrades.Type.WELCOME) {
				welcomeBox.setVisible(state != 0);
				if (state != 0) {
					String key = estateKey(selected) + "|" + selected.welcome();
					if (!key.equals(welcomeFor)) {
						welcomeFor = key;
						welcomeBox.setValue(selected.welcome());
					}
					welcomeBox.setX(rx + 8);
					welcomeBox.setY(ly);
					welcomeBox.setWidth(rw - 16 - 56);
					miniButton(g, mx, my, rx + rw - 57, ly + 1, 52, Lang.t("Salvar", "Save"), !pending && !welcomeBox.getValue().isBlank()
							&& !welcomeBox.getValue().strip().equals(selected.welcome()), C_GREEN, this::saveWelcome);
				}
			} else if (type == com.cmsj.land.LandUpgrades.Type.TRAVEL && state != 0) {
				g.text(font, selected.pointSet() ? Lang.t("Ponto definido", "Point set") : Lang.t("Falta definir o ponto", "Point not set yet"),
						rx + 8, ly + 2, selected.pointSet() ? C_GREEN : C_RED, false);
				miniButton(g, mx, my, bx, ly + 1, bw, Lang.t("Definir aqui", "Set here"), !pending && selected.here(), C_BLUE,
						() -> landRequest(LandPayloads.Action.TRAVEL_SET, selected.x(), selected.z(), selected.dimension()));
				if (mx >= bx && mx < bx + bw && my >= ly && my < ly + 12) {
					tooltips.add(() -> g.setComponentTooltipForNextFrame(font, List.of(
							Component.literal(Lang.t("O ponto fica onde você está.", "The point goes where you stand.")).withColor(tip(C_TEXT)),
							Component.literal(Lang.t("Precisa estar dentro desta propriedade.", "You must be inside this estate.")).withColor(tip(C_MUTED))), mx, my));
				}
			}
		}
		com.cmsj.client.ScrollText.draw(g, font, Lang.t("Terrenos encostados pagam uma vez só.", "Touching plots pay only once."), rw - 4, rx + 2, y1 - 10, C_DISABLED, false);
	}

	private void drawTravel(GuiGraphicsExtractor g, int mx, int my, int y0, int y1, List<Runnable> tooltips) {
		LandPayloads.LandView land = data.land();
		var travels = land.travels();
		int x0 = left + 8;
		int fullW = W - 16;
		g.fill(x0, y0, x0 + fullW, y1, C_PANEL);
		g.text(font, Lang.t("Pontos de viagem", "Travel points"), x0 + 6, y0 + 5, C_ACCENT, false);
		if (travels.isEmpty()) {
			g.text(font, Lang.t("Nenhum destino ainda. Compre o Ponto de viagem na aba Melhorias,", "No destinations yet. Buy the Travel point in the Upgrades tab,"),
					x0 + 6, y0 + 22, C_MUTED, false);
			g.text(font, Lang.t("ou peça a um amigo que tenha um para adicionar você.", "or ask a friend who has one to add you."), x0 + 6, y0 + 33, C_MUTED, false);
			return;
		}
		String hint = land.nearCaixa() ? Lang.t("● Caixa por perto", "● Cash Machine nearby") : Lang.t("● Fique perto de um Caixa para viajar", "● Stand near a Cash Machine to travel");
		g.text(font, hint, x0 + fullW - 6 - font.width(hint), y0 + 5, land.nearCaixa() ? C_GREEN : C_RED, false);
		int rowH = 24;
		int listY = y0 + 18;
		int visible = (y1 - listY - 2) / rowH;
		int maxScroll = Math.max(0, travels.size() - visible);
		travelScroll = Math.clamp(travelScroll, 0, maxScroll);
		long money = data.bank().account() + data.balance();
		for (int i = 0; i < visible && travelScroll + i < travels.size(); i++) {
			LandPayloads.TravelRow t = travels.get(travelScroll + i);
			int ry = listY + i * rowH;
			g.fill(x0 + 4, ry, x0 + fullW - 6, ry + rowH - 2, C_PANEL_2);
			int bw = 110;
			int bx = x0 + fullW - 10 - bw;
			String title = t.name().isEmpty() ? (t.mine() ? Lang.t("Minha propriedade", "My estate") : Lang.t("Propriedade de ", "Estate of ") + t.owner()) : t.name();
			com.cmsj.client.ScrollText.draw(g, font, title, bx - x0 - 14, x0 + 8, ry + 2, t.mine() ? C_TEXT : C_BLUE, false);
			String where = t.blockX() + ", " + t.blockZ() + " • " + dimensionName(t.dimension()) + (t.mine() ? "" : " • " + t.owner());
			com.cmsj.client.ScrollText.draw(g, font, where, bx - x0 - 14, x0 + 8, ry + 12, C_MUTED, false);
			miniButton(g, mx, my, bx, ry + 5, bw, Lang.t("Viajar ", "Travel ") + Economy.format(t.price()),
					!pending && land.nearCaixa() && money >= t.price(), C_GREEN, () -> {
						travelling = true;
						landRequest(LandPayloads.Action.TRAVEL_GO, t.x(), t.z(), t.dimension());
					});
		}
		if (maxScroll > 0) {
			int trackX = x0 + fullW - 4;
			int trackH = visible * rowH - 2;
			int thumbH = Math.max(10, trackH * visible / travels.size());
			int thumbY = listY + (trackH - thumbH) * travelScroll / maxScroll;
			g.fill(trackX, listY, trackX + 2, listY + trackH, C_PANEL_2);
			g.fill(trackX, thumbY, trackX + 2, thumbY + thumbH, C_BORDER);
		}
	}

	private static boolean ownsPlot(LandPayloads.LandView land, int x, int z) {
		for (LandPayloads.PlotRow p : land.plots()) {
			if (p.x() == x && p.z() == z && p.dimension().equals(land.dimension())) {
				return true;
			}
		}
		return false;
	}

	private void addFriend() {
		String name = friendBox.getValue().trim();
		if (!pending && !name.isEmpty()) {
			landRequest(LandPayloads.Action.TRUST, 0, 0, name);
			friendBox.setValue("");
		}
	}

	// ---------------------------------------------------------------- impostos

	private void drawTaxes(GuiGraphicsExtractor g, int mx, int my, int y0, int y1, List<Runnable> tooltips) {
		var settings = com.cmsj.data.EconomySettings.taxes();
		var tax = data.tax();
		int x0 = left + 8;
		int lw = 222;
		g.fill(x0, y0, x0 + lw, y1, C_PANEL);
		g.text(font, Lang.t("Banco Central", "Central Bank"), x0 + 6, y0 + 5, C_ACCENT, false);
		if (!settings.enabled()) {
			g.text(font, Lang.t("Impostos desligados neste mundo.", "Taxes are off in this world."), x0 + 6, y0 + 20, C_MUTED, false);
			return;
		}
		double growth = tax.lastGrowth();
		boolean hot = growth > settings.targetGrowth();
		labelValue(g, x0 + 6, y0 + 18, lw - 12, Lang.t("Inflação (ontem)", "Inflation (yesterday)"),
				tax.history().isEmpty() ? "—" : signedPct(growth), tax.history().isEmpty() ? C_MUTED : hot ? C_RED : C_GREEN);
		labelValue(g, x0 + 6, y0 + 29, lw - 12, Lang.t("Meta", "Target"), Lang.t("até ", "up to ") + rate(settings.targetGrowth())
				+ Lang.t("/dia", "/day"), C_MUTED);
		String decision = tax.lastMove() > 0 ? Lang.t("▲ Impostos subiram", "▲ Taxes went up")
				: tax.lastMove() < 0 ? Lang.t("▼ Impostos caíram", "▼ Taxes went down") : Lang.t("= Impostos mantidos", "= Taxes unchanged");
		g.text(font, decision, x0 + 6, y0 + 41, tax.lastMove() > 0 ? C_RED : tax.lastMove() < 0 ? C_GREEN : C_MUTED, false);

		// Pressão: quão perto do máximo estão as alíquotas.
		String pressure = Lang.t("Pressão ", "Pressure ") + Math.round(tax.pressure() * 100) + "%";
		g.text(font, pressure, x0 + 6, y0 + 53, C_MUTED, false);
		int barX = x0 + 10 + font.width(pressure);
		g.fill(barX, y0 + 55, x0 + lw - 6, y0 + 59, C_PANEL_2);
		g.fill(barX, y0 + 55, barX + (int) ((x0 + lw - 6 - barX) * Math.clamp(tax.pressure(), 0, 1)), y0 + 59,
				tax.pressure() > 0.66 ? C_RED : tax.pressure() > 0.33 ? C_GOLD : C_GREEN);
		if (mx >= x0 && mx < x0 + lw && my >= y0 + 51 && my < y0 + 61) {
			tooltips.add(() -> g.setComponentTooltipForNextFrame(font, List.of(
					Component.literal(Lang.t("Pressão dos impostos", "Tax pressure")).withColor(tip(C_GOLD)),
					Component.literal(Lang.t("Todo dia o Banco Central mede quanto o dinheiro", "Every day the Central Bank measures how much")).withColor(tip(C_MUTED)),
					Component.literal(Lang.t("por jogador cresceu. Acima da meta, sobe um", "money per player grew. Above target it goes up")).withColor(tip(C_MUTED)),
					Component.literal(Lang.t("degrau; abaixo da metade da meta, desce.", "a step; below half the target, it goes down.")).withColor(tip(C_MUTED)),
					Component.literal(Lang.t("Todas as alíquotas seguem a pressão.", "Every tax rate follows the pressure.")).withColor(tip(C_MUTED))), mx, my));
		}

		// Gráfico: crescimento de cada dia (barras) e a meta (linha).
		int cx = x0 + 6;
		int cw = lw - 12;
		int cy = y0 + 66;
		int ch = 46;
		g.fill(cx, cy, cx + cw, cy + ch, C_PANEL_2);
		List<Float> history = tax.history();
		double scale = Math.max(settings.targetGrowth() * 2, 0.01);
		for (float v : history) {
			scale = Math.max(scale, Math.abs(v));
		}
		int mid = cy + ch / 2;
		g.fill(cx, mid, cx + cw, mid + 1, C_BORDER);
		int targetY = mid - (int) (settings.targetGrowth() / scale * (ch / 2 - 2));
		for (int x = cx; x < cx + cw; x += 4) {
			g.fill(x, targetY, x + 2, targetY + 1, C_GOLD);
		}
		if (history.isEmpty()) {
			Theme.centered(g, font, Lang.t("Primeira medição amanhã", "First reading tomorrow"), cx + cw / 2, mid - 12, C_DISABLED);
		}
		int slots = 14;
		int bw = cw / slots;
		for (int i = 0; i < history.size(); i++) {
			float v = history.get(i);
			int bx = cx + (slots - history.size() + i) * bw + 1;
			int h = (int) Math.round(Math.abs(v) / scale * (ch / 2 - 2));
			int color = v > settings.targetGrowth() ? C_RED : v < 0 ? C_BLUE : C_GREEN;
			if (v >= 0) {
				g.fill(bx, mid - h, bx + bw - 2, mid, color);
			} else {
				g.fill(bx, mid + 1, bx + bw - 2, mid + 1 + h, color);
			}
			if (mx >= bx && mx < bx + bw - 1 && my >= cy && my < cy + ch) {
				int daysAgo = history.size() - i;
				tooltips.add(() -> g.setComponentTooltipForNextFrame(font, List.of(
						Component.literal(Lang.t("Há " + daysAgo + " dia(s)", daysAgo + " day(s) ago")).withColor(tip(C_MUTED)),
						Component.literal(Lang.t("Dinheiro por jogador: ", "Money per player: ") + signedPct(v)).withColor(tip(color))), mx, my));
			}
		}

		int iy = cy + ch + 5;
		labelValue(g, x0 + 6, iy, lw - 12, Lang.t("Dinheiro por jogador", "Money per player"), Economy.format(tax.perCapita()), C_TEXT);
		labelValue(g, x0 + 6, iy + 11, lw - 12, Lang.t("Jogadores ativos (7 dias)", "Active players (7 days)"),
				String.valueOf(tax.activePlayers()), C_MUTED);
		String index = String.format(java.util.Locale.ROOT, "×%.2f", tax.priceIndex());
		labelValue(g, x0 + 6, iy + 22, lw - 12, Lang.t("Correção monetária", "Price indexation"),
				settings.indexation().enabled() ? index : Lang.t("desligada", "off"), tax.priceIndex() > 1.001 ? C_GOLD : C_MUTED);
		if (mx >= x0 && mx < x0 + lw && my >= iy + 21 && my < iy + 31) {
			tooltips.add(() -> g.setComponentTooltipForNextFrame(font, List.of(
					Component.literal(Lang.t("Correção monetária", "Price indexation")).withColor(tip(C_GOLD)),
					Component.literal(Lang.t("Terrenos, licenças e abrir empresa custam", "Plots, licenses and opening a company cost")).withColor(tip(C_MUTED)),
					Component.literal(Lang.t("esse múltiplo do preço base. Acompanha o", "this multiple of the base price. It follows")).withColor(tip(C_MUTED)),
					Component.literal(Lang.t("dinheiro por jogador, devagar.", "money per player, slowly.")).withColor(tip(C_MUTED))), mx, my));
		}
		labelValue(g, x0 + 6, iy + 33, lw - 12, Lang.t("Arrecadado hoje / ontem", "Collected today / yesterday"),
				Economy.format(tax.collectedToday()) + " / " + Economy.format(tax.collectedYesterday()), C_MUTED);

		// Alíquotas e o jogador.
		int rx = x0 + lw + 6;
		int rw = W - 16 - lw - 6;
		g.fill(rx, y0, rx + rw, y1, C_PANEL);
		g.text(font, Lang.t("Alíquotas de hoje", "Today's rates"), rx + 6, y0 + 5, C_ACCENT, false);
		var income = settings.income();
		labelValue(g, rx + 6, y0 + 18, rw - 12, Lang.t("Vendas ao mercado", "Market sales"), rate2(com.cmsj.tax.TaxState.salesTax), C_TEXT);
		labelValue(g, rx + 6, y0 + 29, rw - 12, Lang.t("IR até ", "Income to ") + Economy.format(income.bracket2()),
				rate2(com.cmsj.tax.TaxState.incomeRate), C_TEXT);
		labelValue(g, rx + 6, y0 + 40, rw - 12, Lang.t("IR acima", "Income above"), rate2(com.cmsj.tax.TaxState.incomeRate * 2), C_TEXT);
		labelValue(g, rx + 6, y0 + 51, rw - 12, Lang.t("Empresas", "Companies"), rate2(com.cmsj.tax.TaxState.companyTax), C_TEXT);
		labelValue(g, rx + 6, y0 + 62, rw - 12, Lang.t("Fortuna (dia)", "Wealth (day)"),
				settings.wealth().enabled() ? rate2(com.cmsj.tax.TaxState.wealthTax) : Lang.t("desligado", "off"), C_TEXT);
		labelValue(g, rx + 6, y0 + 73, rw - 12, Lang.t("Juros renda fixa", "Fixed income rate"),
				String.format(java.util.Locale.ROOT, "×%.2f", com.cmsj.tax.TaxState.rateFactor), C_TEXT);
		if (mx >= rx && mx < rx + rw && my >= y0 + 16 && my < y0 + 84) {
			tooltips.add(() -> g.setComponentTooltipForNextFrame(font, List.of(
					Component.literal(Lang.t("Como funciona", "How it works")).withColor(tip(C_GOLD)),
					Component.literal(Lang.t("Vendas: descontado ao vender ao mercado.", "Sales: taken when selling to the market.")).withColor(tip(C_MUTED)),
					Component.literal(Lang.t("IR: lojas, contratos e dividendos do dia.", "Income: the day's shops, contracts and dividends.")).withColor(tip(C_MUTED)),
					Component.literal(Lang.t("Isento até " + Economy.format(income.exempt()) + " por dia; a faixa de cima paga o dobro.",
							"Exempt up to " + Economy.format(income.exempt()) + " a day; the top bracket pays double.")).withColor(tip(C_MUTED)),
					Component.literal(Lang.t("Empresas: sobre o que clientes NPC pagam.", "Companies: on what NPC customers pay.")).withColor(tip(C_MUTED)),
					Component.literal(Lang.t("Fortuna: saldo da conta acima de " + Economy.format(settings.wealth().threshold()) + ".",
							"Wealth: account balance above " + Economy.format(settings.wealth().threshold()) + ".")).withColor(tip(C_MUTED)),
					Component.literal(Lang.t("O imposto sai da economia: segura a inflação.", "Taxes leave the economy: that holds inflation.")).withColor(tip(C_GREEN))),
					mx, my));
		}

		g.fill(rx + 4, y0 + 88, rx + rw - 4, y0 + 89, C_BORDER);
		g.text(font, Lang.t("Você hoje", "You today"), rx + 6, y0 + 93, C_ACCENT, false);
		long mine = tax.myIncomeToday();
		String bracket = mine <= income.exempt() ? Lang.t("isento", "exempt")
				: mine <= income.bracket2() ? Lang.t("1ª faixa", "1st bracket") : Lang.t("2ª faixa", "2nd bracket");
		labelValue(g, rx + 6, y0 + 105, rw - 12, Lang.t("Renda tributável", "Taxable income"), Economy.format(mine), C_TEXT);
		labelValue(g, rx + 6, y0 + 116, rw - 12, Lang.t("Faixa do IR", "Income bracket"), bracket,
				mine <= income.exempt() ? C_GREEN : C_GOLD);
		labelValue(g, rx + 6, y0 + 127, rw - 12, Lang.t("Impostos pagos hoje", "Taxes paid today"), Economy.format(tax.myTaxToday()), C_RED);
		labelValue(g, rx + 6, y0 + 138, rw - 12, Lang.t("Total já pago", "Total paid"), Economy.format(tax.myTaxTotal()), C_MUTED);
		long freeLeft = Math.max(0, income.exempt() - mine);
		com.cmsj.client.ScrollText.draw(g, font, freeLeft > 0
				? Lang.t("Ainda " + Economy.format(freeLeft) + " isentos hoje.", Economy.format(freeLeft) + " still tax-free today.")
				: Lang.t("A isenção volta na virada do dia.", "The exemption resets at the start of the day."),
				rw - 12, rx + 6, y0 + 152, C_DISABLED, false);
	}

	private static String signedPct(double fraction) {
		return (fraction >= 0 ? "+" : "") + String.format(PT_BR, "%.1f%%", fraction * 100);
	}

	private static String rate2(double fraction) {
		return String.format(PT_BR, "%.1f%%", fraction * 100).replace(",0%", "%");
	}

	// ---------------------------------------------------------------- empresa

	private static final int FIRM_LIST_W = 236;
	private static final int FIRM_TAB_SHOPS = 0;
	private static final int FIRM_TAB_PLOTS = 1;
	private static final int FIRM_TAB_MEMBERS = 2;
	private static final int FIRM_TAB_REPORT = 3;
	private static final int FIRM_TAB_SALARY = 4;
	private static final int FIRM_TAB_LOAN = 5;
	private static final int FIRM_TAB_STOCK = 6;
	private static final int FIRM_TAB_LEVEL = 7;
	/** Parte das ações oferecida no IPO (%). */
	private int firmFloatPct = 25;
	private EditBox firmNameBox;
	private int firmCategory = -1;
	/** Sub-área escolhida no formulário de abrir. */
	private int firmSub = -1;
	/** No formulário, os cliques nas categorias escolhem a sub-área. */
	private boolean firmPickSub;
	/** Painel de trocar a sub-área (no lugar da lista) e a categoria escolhida nele. */
	private boolean firmSubPicker;
	private int firmSubChoice = -1;
	private int firmTab = FIRM_TAB_SHOPS;
	private int firmScroll;
	private int shopScroll;
	/** Até quando o botão de fechar/sair espera a confirmação (segundo clique). */
	private long firmConfirmUntil;

	private void firmRequest(FirmPayloads.Action action, long amount, int value, int x, int z, String text) {
		pending = true;
		ClientPlayNetworking.send(new FirmPayloads.Request(action, amount, value, x, z, text));
	}

	/** Formulário de contrato: para quem (null = fechado) e os termos escolhidos. */
	private String offerName;
	private int offerRole;
	private int offerDays;
	private int offerCommission;
	private EditBox offerSalaryBox;
	private EditBox offerPenaltyBox;
	/** Proposta de contrato novo deixada para depois (os termos dela). */
	private String renewalLater = "";
	/** Registro de itens no lugar do relatório. */
	private boolean firmLog;
	/** Membro com contrato que espera o segundo clique para ser demitido. */
	private String kickConfirm = "";
	private long kickConfirmUntil;

	private static final int[] OFFER_DAYS = {0, 7, 14, 30};
	private static final int[] OFFER_COMMISSIONS = {0, 5, 10, 20};

	private void openOffer(String name, int role, com.cmsj.firm.FirmData.Contract c) {
		offerName = name;
		offerRole = role == com.cmsj.firm.FirmData.MANAGER ? role : com.cmsj.firm.FirmData.EMPLOYEE;
		offerDays = 0;
		for (int d : OFFER_DAYS) {
			if (c.daysLeft() > 0 && offerDays < c.daysLeft()) {
				offerDays = d; // o prazo do contrato atual, arredondado para cima
			}
		}
		offerCommission = c.commission();
		offerSalaryBox.setValue(c.salary() < 0 ? "" : moneyField(c.salary()));
		offerPenaltyBox.setValue(c.penalty() <= 0 ? "" : moneyField(c.penalty()));
	}

	private static String moneyField(long cents) {
		return cents / 100 + (cents % 100 == 0 ? "" : String.format(",%02d", cents % 100));
	}

	/** Termos do contrato em linhas curtas. */
	private static List<String> contractLines(com.cmsj.firm.FirmData.Contract c, long salary) {
		List<String> out = new ArrayList<>();
		out.add(Lang.t("Salário: ", "Salary: ") + Economy.format(salary) + Lang.t("/dia", "/day") + (c.salary() < 0 ? Lang.t(" (do cargo)", " (by role)") : ""));
		out.add(Lang.t("Prazo: ", "Term: ") + (c.daysLeft() == 0 ? Lang.t("sem prazo", "open-ended") : c.daysLeft() + Lang.t(" dias", " days")));
		out.add(Lang.t("Comissão: ", "Commission: ") + (c.commission() == 0 ? Lang.t("nenhuma", "none") : c.commission() + Lang.t("% do que repuser", "% of what you stock")));
		out.add(Lang.t("Multa: ", "Penalty: ") + (c.hasPenalty() ? Economy.format(c.penalty()) : Lang.t("nenhuma", "none")));
		return out;
	}

	private boolean showRenewal(FirmPayloads.FirmView firm) {
		return firm.firmId() >= 0 && !firm.receivedInvites().isEmpty()
				&& !renewalLater.equals(firm.receivedInvites().getFirst().contract().terms());
	}

	/** Opções em fila; a escolhida fica acesa. */
	private void offerChoices(GuiGraphicsExtractor g, int mx, int my, int x, int y, int w, String[] labels, int chosen,
			java.util.function.IntConsumer pick) {
		int cw = (w - 2 * (labels.length - 1)) / labels.length;
		for (int i = 0; i < labels.length; i++) {
			int index = i;
			miniButton(g, mx, my, x + i * (cw + 2), y, cw, labels[i], true, i == chosen ? C_GREEN : C_BORDER, () -> pick.accept(index));
		}
	}

	private static int indexOf(int[] values, int value) {
		for (int i = 0; i < values.length; i++) {
			if (values[i] == value) {
				return i;
			}
		}
		return -1;
	}

	/** CEO/COO: monta a proposta de contrato (no lugar da lista). */
	private void drawOffer(GuiGraphicsExtractor g, int mx, int my, int x0, int py, int y1, FirmPayloads.FirmView firm) {
		var finance = firm.finance();
		g.fill(x0, py, x0 + FIRM_LIST_W, y1, C_PANEL);
		int px = x0 + 6;
		int vx = x0 + 62;
		int vw = FIRM_LIST_W - 68;
		com.cmsj.client.ScrollText.draw(g, font, Lang.t("Contrato para ", "Contract for ") + offerName, FIRM_LIST_W - 12, px, py + 5, C_GOLD, false);
		g.text(font, Lang.t("Cargo", "Role"), px, py + 22, C_MUTED, false);
		offerChoices(g, mx, my, vx, py + 20, vw, new String[] {firmRole(com.cmsj.firm.FirmData.EMPLOYEE), firmRole(com.cmsj.firm.FirmData.MANAGER)},
				offerRole == com.cmsj.firm.FirmData.MANAGER ? 1 : 0,
				i -> offerRole = i == 1 ? com.cmsj.firm.FirmData.MANAGER : com.cmsj.firm.FirmData.EMPLOYEE);
		g.text(font, Lang.t("Salário/dia", "Pay/day"), px, py + 40, C_MUTED, false);
		long role = offerRole == com.cmsj.firm.FirmData.MANAGER ? finance.salaryManager() : finance.salaryEmployee();
		if (offerSalaryBox.getValue().isBlank()) {
			com.cmsj.client.ScrollText.draw(g, font, Lang.t("cargo: ", "role: ") + Economy.format(role), vw - 86, vx + 86, py + 40, C_DISABLED, false);
		}
		g.text(font, Lang.t("Prazo", "Term"), px, py + 58, C_MUTED, false);
		offerChoices(g, mx, my, vx, py + 56, vw, new String[] {Lang.t("Livre", "Open"), "7 d", "14 d", "30 d"}, indexOf(OFFER_DAYS, offerDays),
				i -> offerDays = OFFER_DAYS[i]);
		g.text(font, Lang.t("Comissão", "Commis."), px, py + 76, C_MUTED, false);
		offerChoices(g, mx, my, vx, py + 74, vw, new String[] {"0%", "5%", "10%", "20%"}, indexOf(OFFER_COMMISSIONS, offerCommission),
				i -> offerCommission = OFFER_COMMISSIONS[i]);
		g.text(font, Lang.t("Multa", "Penalty"), px, py + 94, C_MUTED, false);
		if (offerDays == 0) {
			g.text(font, Lang.t("só com prazo", "needs a term"), vx, py + 94, C_DISABLED, false);
		}
		String[] help = {
				Lang.t("Comissão: % das vendas do que a pessoa", "Commission: % of sales of what they"),
				Lang.t("repuser nas lojas. Multa: paga por quem", "stock in shops. Penalty: paid by whoever"),
				Lang.t("encerrar antes do prazo (você ou ela).", "ends it early (you or them).")};
		for (int i = 0; i < help.length; i++) {
			g.text(font, help[i], px, py + 111 + i * 10, C_DISABLED, false);
		}
		int half = (FIRM_LIST_W - 15) / 2;
		miniButton(g, mx, my, px, y1 - 15, half, Lang.t("Cancelar", "Cancel"), true, C_RED, () -> offerName = null);
		miniButton(g, mx, my, px + half + 3, y1 - 15, half, Lang.t("Enviar proposta", "Send offer"), !pending, C_GREEN, () -> {
			long salary = offerSalaryBox.getValue().isBlank() ? -1 : parseMoney(offerSalaryBox.getValue());
			var c = new com.cmsj.firm.FirmData.Contract(offerRole, salary, offerDays, offerCommission,
					offerDays == 0 ? 0 : parseMoney(offerPenaltyBox.getValue()));
			firmRequest(FirmPayloads.Action.PROPOSE, 0, 0, 0, 0, offerName + "|" + c.terms());
			offerName = null;
			friendBox.setValue("");
		});
	}

	/** Membro: contrato novo proposto pela empresa. */
	private void drawRenewal(GuiGraphicsExtractor g, int mx, int my, int x0, int py, int y1, FirmPayloads.FirmView firm) {
		g.fill(x0, py, x0 + FIRM_LIST_W, y1, C_PANEL);
		var offer = firm.receivedInvites().getFirst();
		g.text(font, Lang.t("Proposta de contrato novo", "New contract offer"), x0 + 6, py + 5, C_ACCENT, false);
		g.text(font, Lang.t("Cargo: ", "Role: ") + firmRole(offer.contract().role()), x0 + 6, py + 20, firmRoleColor(offer.contract().role()), false);
		int y = py + 32;
		for (String line : contractLines(offer.contract(), offer.salary())) {
			g.text(font, line, x0 + 6, y, C_TEXT, false);
			y += 12;
		}
		g.text(font, Lang.t("Substitui o seu contrato atual.", "Replaces your current contract."), x0 + 6, y + 4, C_DISABLED, false);
		int third = (FIRM_LIST_W - 18) / 3;
		String terms = offer.contract().terms();
		miniButton(g, mx, my, x0 + 6, y + 20, third, Lang.t("Aceitar", "Accept"), !pending, C_GREEN,
				() -> firmRequest(FirmPayloads.Action.ACCEPT, 0, firm.firmId(), 0, 0, terms));
		miniButton(g, mx, my, x0 + 9 + third, y + 20, third, Lang.t("Recusar", "Decline"), !pending, C_RED,
				() -> firmRequest(FirmPayloads.Action.DECLINE, 0, firm.firmId(), 0, 0, ""));
		miniButton(g, mx, my, x0 + 12 + 2 * third, y + 20, third, Lang.t("Depois", "Later"), true, C_BORDER, () -> renewalLater = terms);
	}

	/** Registro de quem colocou e tirou itens das lojas da empresa. */
	private void drawFirmLog(GuiGraphicsExtractor g, int mx, int my, int px, int y, int w, int y1, FirmPayloads.FirmView firm,
			List<Runnable> tooltips) {
		int rowH = 21;
		int listY = y + 15;
		int visible = Math.max(1, (y1 - 2 - listY) / rowH);
		int max = Math.max(0, firm.log().size() - visible);
		firmScroll = Math.clamp(firmScroll, 0, max);
		if (firm.log().isEmpty()) {
			g.text(font, Lang.t("Ninguém mexeu nas lojas ainda.", "Nobody touched the shops yet."), px, listY + 4, C_DISABLED, false);
		}
		for (int i = 0; i < visible && firmScroll + i < firm.log().size(); i++) {
			FirmPayloads.LogRow row = firm.log().get(firmScroll + i);
			int ry = listY + i * rowH;
			g.fill(px - 2, ry, px + w + 2, ry + rowH - 1, C_PANEL_2);
			ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(row.item())));
			g.item(stack, px, ry + 2);
			String when = row.hoursAgo() == 0 ? Lang.t("agora", "now") : Lang.t("há ", "") + row.hoursAgo() + Lang.t(" h", " h ago");
			String amount = (row.amount() > 0 ? "+" : "") + row.amount();
			g.text(font, amount, px + 20, ry + 2, row.amount() > 0 ? C_GREEN : C_RED, false);
			com.cmsj.client.ScrollText.draw(g, font, stack.getHoverName().getString(), w - 30 - font.width(amount) - font.width(when),
					px + 24 + font.width(amount), ry + 2, C_TEXT, false);
			g.text(font, when, px + w - font.width(when), ry + 2, C_DISABLED, false);
			com.cmsj.client.ScrollText.draw(g, font, row.name() + " • " + row.where(), w - 20, px + 20, ry + 11, C_MUTED, false);
		}
		if (max > 0) {
			int trackH = visible * rowH - 1;
			int thumbH = Math.max(10, trackH * visible / firm.log().size());
			int thumbY = listY + (trackH - thumbH) * firmScroll / max;
			g.fill(px + w + 3, thumbY, px + w + 5, thumbY + thumbH, C_BORDER);
		}
	}

	private static String firmRole(int role) {
		return switch (role) {
			case com.cmsj.firm.FirmData.OWNER -> "CEO";
			case com.cmsj.firm.FirmData.COO -> "COO";
			case com.cmsj.firm.FirmData.MANAGER -> Lang.t("Gerente", "Manager");
			default -> Lang.t("Funcionário", "Employee");
		};
	}

	private static int firmRoleColor(int role) {
		return com.cmsj.firm.FirmData.isOwner(role) ? C_GOLD : role == com.cmsj.firm.FirmData.MANAGER ? C_BLUE : C_MUTED;
	}

	private static MarketCategory firmSpecialty(String name) {
		try {
			return MarketCategory.valueOf(name);
		} catch (IllegalArgumentException e) {
			return MarketCategory.MISC;
		}
	}

	private String firmBonusText() {
		var s = com.cmsj.data.EconomySettings.firms();
		String extra = s.customerBonus() > 0
				? Lang.t(" e +" + s.customerBonus() + " cliente/h em todas as lojas", " and +" + s.customerBonus() + " customer/h in every shop")
				: "";
		return Lang.t("Lojas da empresa vendem +" + rate(s.specialtyBonus()) + " na área principal (que sai 2x mais) e +"
						+ rate(s.subSpecialtyBonus()) + " na sub-área" + extra + ".",
				"Company shops earn +" + rate(s.specialtyBonus()) + " on the main area (which sells 2x as often) and +"
						+ rate(s.subSpecialtyBonus()) + " on the sub-area" + extra + ".");
	}

	/**
	 * Grade 3×3 das categorias: a área principal fica dourada (★), a sub-área azul (☆) e a escolha em
	 * andamento com contorno claro. {@code locked} não pode ser clicada.
	 */
	private void categoryChips(GuiGraphicsExtractor g, int mx, int my, int x, int y, int w, int main, int sub, int choice,
			int locked, java.util.function.IntConsumer onClick) {
		MarketCategory[] categories = MarketCategory.values();
		int chipW = (w - 6) / 3;
		for (int i = 0; i < categories.length; i++) {
			MarketCategory category = categories[i];
			int cx = x + (i % 3) * (chipW + 3);
			int cy = y + (i / 3) * 16;
			boolean isMain = main == i;
			boolean isSub = sub == i;
			boolean hover = i != locked && mx >= cx && mx < cx + chipW && my >= cy && my < cy + 14;
			int bg = isMain ? shade(C_GOLD, 0.45) : isSub ? shade(C_BLUE, 0.45) : hover ? C_HOVER : C_PANEL_2;
			g.fill(cx, cy, cx + chipW, cy + 14, bg);
			if (isMain || isSub) {
				g.fill(cx, cy + 13, cx + chipW, cy + 14, isMain ? C_GOLD : C_BLUE);
			}
			if (choice == i) {
				g.fill(cx, cy, cx + chipW, cy + 1, C_TEXT);
				g.fill(cx, cy + 13, cx + chipW, cy + 14, C_TEXT);
			}
			g.item(new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(category.icon))), cx + 1, cy - 1);
			String mark = isMain ? "★ " : isSub ? "☆ " : "";
			com.cmsj.client.ScrollText.draw(g, font, mark + category.label(), chipW - 20, cx + 18, cy + 3,
					isMain || isSub || choice == i ? C_TEXT : i == locked ? C_DISABLED : C_MUTED, false);
			if (i != locked) {
				int index = i;
				building.add(new Hotspot(cx, cy, chipW, 14, () -> onClick.accept(index)));
			}
		}
	}

	private void drawFirm(GuiGraphicsExtractor g, int mx, int my, int y0, int y1, List<Runnable> tooltips) {
		placeWidgets();
		if (data.firm().firmId() < 0) {
			drawFirmCreate(g, mx, my, y0, y1, tooltips);
		} else {
			drawFirmDashboard(g, mx, my, y0, y1, tooltips);
		}
	}

	/** Sem empresa: formulário de abrir e os convites recebidos. */
	private void drawFirmCreate(GuiGraphicsExtractor g, int mx, int my, int y0, int y1, List<Runnable> tooltips) {
		var settings = com.cmsj.data.EconomySettings.firms();
		FirmPayloads.FirmView firm = data.firm();
		int x0 = left + 8;
		int lw = 262;
		g.fill(x0, y0, x0 + lw, y1, C_PANEL);
		g.text(font, Lang.t("Abrir uma empresa", "Open a company"), x0 + 6, y0 + 5, C_ACCENT, false);
		g.text(font, Lang.t("Nome", "Name"), x0 + 6, y0 + 22, C_MUTED, false);
		int tabX = x0 + 6;
		tabX += subTab(g, mx, my, tabX, y0 + 37, "★ " + Lang.t("Área ", "Main ") + "+" + rate(settings.specialtyBonus()), !firmPickSub,
				() -> firmPickSub = false) + 2;
		subTab(g, mx, my, tabX, y0 + 37, "☆ " + Lang.t("Sub-área ", "Sub-area ") + "+" + rate(settings.subSpecialtyBonus()), firmPickSub,
				() -> firmPickSub = true);
		categoryChips(g, mx, my, x0 + 6, y0 + 52, lw - 12, firmCategory, firmSub, -1, -1, index -> {
			if (firmPickSub) {
				firmSub = index;
				if (firmCategory == index) {
					firmCategory = -1;
				}
			} else {
				firmCategory = index;
				if (firmSub == index) {
					firmSub = -1;
				}
				if (firmSub < 0) {
					firmPickSub = true; // próximo passo: a sub-área
				}
			}
		});
		int ty = y0 + 52 + 3 * 16 + 2;
		com.cmsj.client.ScrollText.draw(g, font, firmBonusText(), lw - 12, x0 + 6, ty, C_GREEN, false);

		long money = data.bank().account() + data.balance();
		int level = data.career().level();
		boolean levelOk = level >= settings.minCareerLevel();
		boolean moneyOk = money >= settings.openCost();
		labelValue(g, x0 + 6, ty + 16, lw - 12, Lang.t("Custo", "Cost"), Economy.format(settings.openCost()), moneyOk ? C_GOLD : C_RED);
		labelValue(g, x0 + 6, ty + 27, lw - 12, Lang.t("Nível de carreira", "Career level"),
				settings.minCareerLevel() + Lang.t(" (você: ", " (you: ") + level + ")", levelOk ? C_GREEN : C_RED);
		String name = firmNameBox == null ? "" : firmNameBox.getValue().trim();
		boolean nameOk = com.cmsj.firm.FirmEngine.cleanName(name) != null;
		boolean can = !pending && levelOk && moneyOk && nameOk && firmCategory >= 0 && firmSub >= 0;
		bigButton(g, mx, my, x0 + 6, ty + 42, lw - 12, Lang.t("Abrir empresa", "Open company"), can, C_GREEN,
				() -> firmRequest(FirmPayloads.Action.CREATE, 0, firmCategory, firmSub, 0, firmNameBox.getValue()));
		String why = !levelOk ? Lang.t("Libera no nível " + settings.minCareerLevel() + " da carreira.",
				"Unlocks at career level " + settings.minCareerLevel() + ".")
				: !moneyOk ? Lang.t("Falta dinheiro (conta + bolso).", "Not enough money (account + pocket).")
				: !nameOk ? Lang.t("Nome: " + com.cmsj.firm.FirmEngine.NAME_MIN + " a " + com.cmsj.firm.FirmEngine.NAME_MAX
						+ " letras ou números.", "Name: " + com.cmsj.firm.FirmEngine.NAME_MIN + " to "
						+ com.cmsj.firm.FirmEngine.NAME_MAX + " letters or digits.")
				: firmCategory < 0 ? Lang.t("Escolha a área principal (★).", "Pick the main area (★).")
				: firmSub < 0 ? Lang.t("Escolha a sub-área (☆).", "Pick the sub-area (☆).")
				: Lang.t("Sai da conta e, se faltar, do bolso.", "From your account, then your pocket.");
		com.cmsj.client.ScrollText.draw(g, font, why, lw - 12, x0 + 6, ty + 62, can ? C_MUTED : C_RED, false);

		// Convites e o que a empresa faz.
		int rx = x0 + lw + 6;
		int rw = W - 16 - lw - 6;
		g.fill(rx, y0, rx + rw, y1, C_PANEL);
		g.text(font, Lang.t("Convites ", "Invites ") + firm.receivedInvites().size(), rx + 6, y0 + 5, C_ACCENT, false);
		int iy = y0 + 18;
		for (int i = 0; i < firm.receivedInvites().size() && iy + 80 < y1; i++) {
			FirmPayloads.InviteRow invite = firm.receivedInvites().get(i);
			int firmId = Integer.parseInt(invite.id());
			g.fill(rx + 4, iy, rx + rw - 4, iy + 77, C_PANEL_2);
			com.cmsj.client.ScrollText.draw(g, font, invite.name(), rw - 16, rx + 8, iy + 3, C_TEXT, false);
			List<String> terms = new ArrayList<>(contractLines(invite.contract(), invite.salary()));
			terms.addFirst(Lang.t("Cargo: ", "Role: ") + firmRole(invite.contract().role()));
			for (int t = 0; t < terms.size(); t++) {
				com.cmsj.client.ScrollText.draw(g, font, terms.get(t), rw - 16, rx + 8, iy + 13 + t * 10, C_MUTED, false);
			}
			miniButton(g, mx, my, rx + 8, iy + 64, 56, Lang.t("Aceitar", "Accept"), !pending, C_GREEN,
					() -> firmRequest(FirmPayloads.Action.ACCEPT, 0, firmId, 0, 0, invite.contract().terms()));
			miniButton(g, mx, my, rx + 68, iy + 64, 56, Lang.t("Recusar", "Decline"), !pending, C_RED,
					() -> firmRequest(FirmPayloads.Action.DECLINE, 0, firmId, 0, 0, ""));
			iy += 80;
		}
		if (firm.receivedInvites().isEmpty()) {
			g.text(font, Lang.t("Nenhum convite.", "No invites."), rx + 6, iy, C_DISABLED, false);
			iy += 16;
		}
		g.fill(rx + 4, iy, rx + rw - 4, iy + 1, C_BORDER);
		String[] perks = {
				Lang.t("• Caixa próprio da empresa", "• The company's own cash"),
				Lang.t("• Lojas pagam no caixa", "• Shops pay into the cash"),
				Lang.t("• Terrenos para a equipe", "• Plots the team builds on"),
				Lang.t("• Sócios: dono, gerente", "• Members: owner, manager"),
				Lang.t("  e funcionário", "  and employee"),
				Lang.t("• Bônus no seu produto", "• Bonus on your product")};
		for (int i = 0; i < perks.length && iy + 6 + i * 11 < y1 - 8; i++) {
			g.text(font, perks[i], rx + 6, iy + 6 + i * 11, C_MUTED, false);
		}
	}

	/** Com empresa: listas de lojas, terrenos e membros, caixa e IPTU. */
	private void drawFirmDashboard(GuiGraphicsExtractor g, int mx, int my, int y0, int y1, List<Runnable> tooltips) {
		var settings = com.cmsj.data.EconomySettings.firms();
		var landSettings = com.cmsj.data.EconomySettings.land();
		FirmPayloads.FirmView firm = data.firm();
		boolean owner = com.cmsj.firm.FirmData.isOwner(firm.myRole());
		boolean boss = com.cmsj.firm.FirmData.isBoss(firm.myRole());
		int x0 = left + 8;
		MarketCategory specialty = firmSpecialty(firm.specialty());

		// Cabeçalho.
		g.fill(x0, y0, x0 + W - 16, y0 + 16, C_PANEL);
		g.text(font, firm.name(), x0 + 6, y0 + 4, C_GOLD, false);
		int hx = x0 + 10 + font.width(firm.name());
		g.text(font, firm.ticker(), hx, y0 + 4, C_DISABLED, false);
		hx += font.width(firm.ticker()) + 8;
		g.text(font, firmRole(firm.myRole()), hx, y0 + 4, firmRoleColor(firm.myRole()), false);
		hx += font.width(firmRole(firm.myRole())) + 8;
		String levelTag = Lang.t("Nv ", "Lv ") + firm.finance().level();
		g.text(font, levelTag, hx, y0 + 4, C_GOLD, false);
		building.add(new Hotspot(hx - 2, y0, font.width(levelTag) + 4, 16, () -> {
			firmSubPicker = false;
			firmTab = FIRM_TAB_LEVEL;
		}));
		boolean hasSub = !firm.subSpecialty().isEmpty();
		MarketCategory sub = hasSub ? firmSpecialty(firm.subSpecialty()) : null;
		int firmLevel = firm.finance().level();
		String subText = hasSub ? sub.label() + " +" + rate(settings.subSpecialtyBonus() + com.cmsj.firm.FirmLevels.subAt(firmLevel))
				: owner ? Lang.t("escolher sub-área", "pick sub-area") : Lang.t("sem sub-área", "no sub-area");
		int subW = font.width(subText) + (hasSub ? 18 : 0);
		int subX = x0 + W - 16 - 6 - subW;
		if (hasSub) {
			g.item(new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(sub.icon))), subX, y0);
		}
		boolean subHover = mx >= subX - 2 && mx < x0 + W - 16 && my >= y0 && my < y0 + 16;
		if (owner && (subHover || firmSubPicker)) {
			g.fill(subX - 2, y0 + 14, x0 + W - 16 - 4, y0 + 15, C_BLUE);
		}
		g.text(font, subText, subX + (hasSub ? 18 : 0), y0 + 4, hasSub ? C_BLUE : owner ? C_GOLD : C_DISABLED, false);
		if (owner) {
			building.add(new Hotspot(subX - 2, y0, x0 + W - 16 - subX + 2, 16, () -> {
				firmSubPicker = !firmSubPicker;
				firmSubChoice = -1;
			}));
		}
		String spec = specialty.label() + " +" + rate(settings.specialtyBonus() + com.cmsj.firm.FirmLevels.specialtyAt(firmLevel));
		int sx = subX - 10 - font.width(spec) - 18;
		g.item(new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(specialty.icon))), sx, y0);
		g.text(font, spec, sx + 18, y0 + 4, C_GREEN, false);
		if (mx >= sx && mx < subX - 4 && my >= y0 && my < y0 + 16) {
			tooltips.add(() -> g.setComponentTooltipForNextFrame(font, List.of(
					Component.literal("★ " + Lang.t("Área principal: ", "Main area: ") + specialty.label()).withColor(tip(C_GOLD)),
					Component.literal(firmBonusText()).withColor(tip(C_MUTED))), mx, my));
		} else if (subHover) {
			long price = hasSub ? settings.subChangeCost() : 0;
			List<Component> lines = new ArrayList<>();
			lines.add(Component.literal("☆ " + Lang.t("Sub-área", "Sub-area") + (hasSub ? ": " + sub.label() : "")).withColor(tip(C_BLUE)));
			lines.add(Component.literal(Lang.t("Lojas vendem +" + rate(settings.subSpecialtyBonus()) + " nesses produtos.",
					"Shops earn +" + rate(settings.subSpecialtyBonus()) + " on these products.")).withColor(tip(C_MUTED)));
			if (owner) {
				lines.add(Component.literal(price > 0
						? Lang.t("Clique para trocar: " + Economy.format(price) + " do caixa.", "Click to change: " + Economy.format(price) + " from the cash.")
						: Lang.t("Clique para escolher (grátis).", "Click to pick (free).")).withColor(tip(C_GOLD)));
			}
			tooltips.add(() -> g.setComponentTooltipForNextFrame(font, lines, mx, my));
		}

		int py = y0 + 20;
		if (owner && firmSubPicker) {
			drawFirmSubPicker(g, mx, my, x0, py, y1, firm);
		} else if (owner && offerName != null) {
			drawOffer(g, mx, my, x0, py, y1, firm);
		} else if (showRenewal(firm)) {
			drawRenewal(g, mx, my, x0, py, y1, firm);
		} else {
			drawFirmLists(g, mx, my, x0, py, y1, firm, owner, boss, tooltips);
		}

		// Caixa.
		int rx = x0 + FIRM_LIST_W + 6;
		int rw = W - 16 - FIRM_LIST_W - 6;
		g.fill(rx, py, rx + rw, y1, C_PANEL);
		g.text(font, Lang.t("Caixa", "Cash"), rx + 6, py + 5, C_ACCENT, false);
		labelValue(g, rx + 6, py + 17, rw - 12, Lang.t("Saldo", "Balance"), Economy.format(firm.cash()), C_GREEN);
		labelValue(g, rx + 6, py + 28, rw - 12, Lang.t("Vendas (24 h)", "Sales (24 h)"), Economy.format(firm.revenueToday()), C_TEXT);
		labelValue(g, rx + 6, py + 39, rw - 12, Lang.t("Vendas (total)", "Sales (total)"), Economy.format(firm.revenueTotal()), C_MUTED);
		long typed = parseMoney(amountBox.getValue());
		int bw = 44;
		miniButton(g, mx, my, rx + rw - 6 - bw * 2 - 3, py + 53, bw, Lang.t("Aportar", "Deposit"), !pending && typed > 0, C_GREEN,
				() -> firmRequest(FirmPayloads.Action.DEPOSIT, parseMoney(amountBox.getValue()), 0, 0, 0, ""));
		int wx = rx + rw - 6 - bw;
		miniButton(g, mx, my, wx, py + 53, bw, Lang.t("Sacar", "Withdraw"), !pending && owner && typed > 0, C_GOLD,
				() -> firmRequest(FirmPayloads.Action.WITHDRAW, parseMoney(amountBox.getValue()), 0, 0, 0, ""));
		if (mx >= wx && mx < wx + bw && my >= py + 53 && my < py + 64) {
			tooltips.add(() -> g.setComponentTooltipForNextFrame(font, List.of(
					Component.literal(Lang.t("Sacar para a sua conta", "Withdraw to your account")).withColor(tip(C_GOLD)),
					Component.literal(Lang.t("Só o dono. Taxa de " + rate(settings.withdrawFee()) + ".",
							"Owner only. " + rate(settings.withdrawFee()) + " fee.")).withColor(tip(C_MUTED))), mx, my));
		}

		// IPTU da empresa.
		g.fill(rx + 4, py + 70, rx + rw - 4, py + 71, C_BORDER);
		g.text(font, Lang.t("IPTU da empresa", "Company land tax"), rx + 6, py + 75, C_ACCENT, false);
		labelValue(g, rx + 6, py + 87, rw - 12, Lang.t("Por dia", "Per day"), Economy.format(landSettings.dailyTax() * firm.firmPlots()), C_TEXT);
		if (firm.landOwed() > 0) {
			labelValue(g, rx + 6, py + 98, rw - 12, Lang.t("Atrasado", "Overdue"), Economy.format(firm.landOwed()), C_RED);
			miniButton(g, mx, my, rx + rw - 58, py + 110, 52, Lang.t("Pagar", "Pay"), !pending && boss && firm.cash() > 0, C_GREEN,
					() -> firmRequest(FirmPayloads.Action.PAY_TAX, 0, 0, 0, 0, ""));
			com.cmsj.client.ScrollText.draw(g, font, Lang.t("Sem pagar, um terreno sai da empresa.", "Unpaid: a plot leaves the company."),
					rw - 70, rx + 6, py + 112, C_RED, false);
		} else {
			labelValue(g, rx + 6, py + 98, rw - 12, Lang.t("Próxima cobrança", "Next bill"),
					firm.firmPlots() == 0 ? "—" : hoursText(firm.hoursToTax()), C_MUTED);
			com.cmsj.client.ScrollText.draw(g, font, Lang.t("Sai do caixa, com algum membro online.", "From the cash, while a member is online."),
					rw - 12, rx + 6, py + 111, C_DISABLED, false);
		}

		// Sair ou fechar (com confirmação).
		g.fill(rx + 4, py + 126, rx + rw - 4, py + 127, C_BORDER);
		boolean ceo = firm.myRole() == com.cmsj.firm.FirmData.OWNER;
		boolean confirming = System.currentTimeMillis() < firmConfirmUntil;
		String exit = confirming ? Lang.t("Clique de novo para confirmar", "Click again to confirm")
				: ceo ? Lang.t("Fechar empresa", "Close company") : Lang.t("Sair da empresa", "Leave company");
		bigButton(g, mx, my, rx + 6, y1 - 22, rw - 12, exit, !pending, C_RED, () -> {
			if (System.currentTimeMillis() < firmConfirmUntil) {
				firmConfirmUntil = 0;
				firmRequest(ceo ? FirmPayloads.Action.CLOSE : FirmPayloads.Action.LEAVE, 0, 0, 0, 0, "");
			} else {
				firmConfirmUntil = System.currentTimeMillis() + 3000;
			}
		});
		if (ceo) {
			com.cmsj.client.ScrollText.draw(g, font, Lang.t("O caixa vai para a sua conta.", "The cash goes to your account."),
					rw - 12, rx + 6, py + 132, C_DISABLED, false);
		} else {
			firm.members().stream().filter(m -> m.me() && m.contract().hasPenalty()).findFirst().ifPresent(m ->
					com.cmsj.client.ScrollText.draw(g, font, Lang.t("Sair agora: multa de ", "Leaving now: penalty of ") + Economy.format(m.contract().penalty()),
							rw - 12, rx + 6, py + 132, C_RED, false));
		}
	}

	/** Abas da fase 2: relatório, salários, empréstimo e bolsa (no lugar da lista). */
	private void drawFirmFinance(GuiGraphicsExtractor g, int mx, int my, int x0, int y, int y1, FirmPayloads.FirmView firm,
			boolean owner, boolean boss, List<Runnable> tooltips) {
		var fs = com.cmsj.data.EconomySettings.firms().finance();
		FirmPayloads.FinanceView f = firm.finance();
		int px = x0 + 6;
		int w = FIRM_LIST_W - 12;
		long typed = parseMoney(amountBox.getValue());
		switch (firmTab) {
			case FIRM_TAB_REPORT -> {
				if (boss) {
					String swap = firmLog ? Lang.t("Vendas", "Sales") : Lang.t("Itens", "Items");
					miniButton(g, mx, my, px + w - 44, y, 44, swap, true, C_BLUE, () -> {
						firmLog = !firmLog;
						firmScroll = 0;
					});
				}
				if (boss && firmLog) {
					g.text(font, Lang.t("Quem pôs e tirou itens", "Who added and took items"), px, y + 2, C_ACCENT, false);
					drawFirmLog(g, mx, my, px, y, w, y1, firm, tooltips);
					return;
				}
				g.text(font, Lang.t("Vendas por hora (24 h)", "Sales per hour (24 h)"), px, y + 2, C_ACCENT, false);
				List<Long> all = f.hourly();
				List<Long> hours = all.subList(Math.max(0, all.size() - 24), all.size());
				int ch = 48;
				int cy = y + 13;
				g.fill(px, cy, px + w, cy + ch, C_PANEL_2);
				long max = 1;
				long best = 0;
				for (long v : hours) {
					max = Math.max(max, v);
					best = Math.max(best, v);
				}
				if (hours.isEmpty()) {
					g.text(font, Lang.t("Ainda sem vendas registradas.", "No sales recorded yet."), px + 4, cy + 20, C_DISABLED, false);
				}
				int bw = Math.max(2, w / 24);
				for (int i = 0; i < hours.size(); i++) {
					long v = hours.get(i);
					int bx = px + w - (hours.size() - i) * bw;
					int bh = (int) Math.round((ch - 2) * (double) v / max);
					boolean last = i == hours.size() - 1;
					boolean hover = mx >= bx && mx < bx + bw && my >= cy && my < cy + ch;
					g.fill(bx + 1, cy + ch - 1 - bh, bx + bw - 1, cy + ch - 1, hover ? C_TEXT : last ? C_GOLD : C_GREEN);
					if (hover) {
						int ago = hours.size() - 1 - i;
						String when = ago == 0 ? Lang.t("Hora atual (em andamento)", "Current hour (in progress)")
								: Lang.t("Há " + ago + " h", ago + " h ago");
						tooltips.add(() -> g.setComponentTooltipForNextFrame(font, List.of(Component.literal(when).withColor(tip(C_MUTED)),
								Component.literal(Economy.format(v)).withColor(tip(C_GOLD))), mx, my));
					}
				}
				int ry = cy + ch + 4;
				labelValue(g, px, ry, w, Lang.t("Vendas (24 h)", "Sales (24 h)"), Economy.format(firm.revenueToday()), C_TEXT);
				labelValue(g, px, ry + 10, w, Lang.t("Melhor hora", "Best hour"), Economy.format(best), C_GREEN);
				g.text(font, Lang.t("Ranking das lojas (24 h)", "Shop ranking (24 h)"), px, ry + 24, C_ACCENT, false);
				List<FirmPayloads.ShopRow> shops = new ArrayList<>();
				for (FirmPayloads.ShopRow s : firm.shops()) {
					if (s.linked()) {
						shops.add(s);
					}
				}
				shops.sort(Comparator.comparingLong(s -> -s.today()));
				if (shops.isEmpty()) {
					g.text(font, Lang.t("Nenhuma loja vinculada.", "No linked shops."), px, ry + 36, C_DISABLED, false);
				}
				for (int i = 0; i < shops.size() && ry + 36 + i * 10 < y1 - 10; i++) {
					FirmPayloads.ShopRow s = shops.get(i);
					int rowY = ry + 36 + i * 10;
					String value = Economy.format(s.today());
					g.text(font, "#" + (i + 1), px, rowY, i == 0 ? C_GOLD : C_MUTED, false);
					com.cmsj.client.ScrollText.draw(g, font, s.where() + " • " + s.ownerName(), w - 22 - font.width(value) - 4, px + 18,
							rowY, C_TEXT, false);
					g.text(font, value, px + w - font.width(value), rowY, C_GREEN, false);
				}
			}
			case FIRM_TAB_SALARY -> {
				int managers = 0;
				int employees = 0;
				for (FirmPayloads.MemberRow m : firm.members()) {
					if (m.role() == com.cmsj.firm.FirmData.MANAGER) {
						managers++;
					} else if (m.role() == com.cmsj.firm.FirmData.EMPLOYEE) {
						employees++;
					}
				}
				g.text(font, Lang.t("Salários diários", "Daily salaries"), px, y + 2, C_ACCENT, false);
				int[] roles = {com.cmsj.firm.FirmData.MANAGER, com.cmsj.firm.FirmData.EMPLOYEE};
				long[] values = {f.salaryManager(), f.salaryEmployee()};
				int[] counts = {managers, employees};
				for (int i = 0; i < 2; i++) {
					int ry = y + 16 + i * 16;
					int role = roles[i];
					g.text(font, firmRole(role) + " ×" + counts[i], px, ry + 2, firmRoleColor(role), false);
					String value = Economy.format(values[i]) + Lang.t("/dia", "/day");
					g.text(font, value, px + w - 50 - font.width(value), ry + 2, C_TEXT, false);
					miniButton(g, mx, my, px + w - 46, ry + 1, 46, Lang.t("Definir", "Set"), !pending && owner, C_GOLD,
							() -> firmRequest(FirmPayloads.Action.SET_SALARY, parseMoney(amountBox.getValue()), role, 0, 0, ""));
					if (owner && mx >= px + w - 46 && mx < px + w && my >= ry + 1 && my < ry + 12) {
						tooltips.add(() -> g.setComponentTooltipForNextFrame(font, List.of(
								Component.literal(Lang.t("Usa o valor digitado no campo do Caixa", "Uses the amount typed in the Cash box")).withColor(tip(C_GOLD)),
								Component.literal(Lang.t("Campo vazio = sem salário. Máximo " + Economy.format(fs.maxSalary()) + ".",
										"Empty box = no salary. Max " + Economy.format(fs.maxSalary()) + ".")).withColor(tip(C_MUTED))), mx, my));
					}
				}
				long total = firm.payroll();
				int ry = y + 52;
				labelValue(g, px, ry, w, Lang.t("Folha por dia", "Payroll per day"), Economy.format(total), total > firm.cash() ? C_RED : C_TEXT);
				labelValue(g, px, ry + 10, w, Lang.t("Dias que o caixa cobre", "Days the cash covers"),
						total <= 0 ? "—" : String.valueOf(firm.cash() / total), C_MUTED);
				if (f.owedSalary() > 0) {
					labelValue(g, px, ry + 20, w, Lang.t("A empresa te deve", "The company owes you"), Economy.format(f.owedSalary()), C_RED);
				}
				String[] help = {
						Lang.t("Pago à meia-noite do mercado, do caixa", "Paid at market midnight from the cash"),
						Lang.t("direto na conta de cada membro.", "straight to each member's account."),
						Lang.t("Se faltar caixa, a empresa fica devendo", "If the cash runs short the company owes it"),
						Lang.t("e paga isso primeiro no dia seguinte.", "and pays it first the next day."),
						Lang.t("O dono não recebe salário: ele saca.", "The owner gets no salary: they withdraw.")};
				var mine = firm.members().stream().filter(FirmPayloads.MemberRow::me).findFirst().orElse(null);
				if (mine != null && !owner) {
					// O meu contrato no lugar da explicação.
					List<String> lines = new ArrayList<>(contractLines(mine.contract(), mine.salary()));
					lines.addFirst(Lang.t("Seu contrato", "Your contract"));
					if (mine.commissionTotal() > 0) {
						lines.add(Lang.t("Comissões recebidas: ", "Commissions earned: ") + Economy.format(mine.commissionTotal()));
					}
					help = lines.toArray(new String[0]);
				}
				for (int i = 0; i < help.length; i++) {
					g.text(font, help[i], px, mine == null || owner ? ry + 36 + i * 10 : ry + 31 + i * 9, mine == null || owner ? C_DISABLED : i == 0 ? C_GOLD : C_TEXT, false);
				}
			}
			case FIRM_TAB_LOAN -> {
				g.text(font, Lang.t("Empréstimo empresarial", "Business loan"), px, y + 2, C_ACCENT, false);
				long available = Math.max(0, f.loanLimit() - f.loanDebt());
				labelValue(g, px, y + 15, w, Lang.t("Dívida", "Debt"), Economy.format(f.loanDebt()), f.loanDebt() > 0 ? C_RED : C_MUTED);
				labelValue(g, px, y + 25, w, Lang.t("Limite livre", "Available"), Economy.format(available), C_GREEN);
				labelValue(g, px, y + 35, w, Lang.t("Juros", "Interest"),
						com.cmsj.firm.FirmFinanceEngine.pct(fs.loanDailyRate()) + Lang.t(" ao dia", " a day"), C_TEXT);
				labelValue(g, px, y + 45, w, Lang.t("Parcelas restantes", "Installments left"),
						f.loanDebt() > 0 ? f.loanDaysLeft() + Lang.t(" dias", " days") : "—", C_MUTED);
				if (f.loanOverdue() > 0) {
					labelValue(g, px, y + 55, w, Lang.t("Atrasado", "Overdue"), f.loanOverdue() + Lang.t(" dia(s)", " day(s)"), C_RED);
				}
				int by = y + 68;
				int half = (w - 3) / 2;
				miniButton(g, mx, my, px, by, half, Lang.t("Pegar", "Borrow"), !pending && owner && typed > 0 && typed <= available
						&& f.loanOverdue() == 0, C_GREEN, () -> firmRequest(FirmPayloads.Action.LOAN_TAKE, parseMoney(amountBox.getValue()), 0, 0, 0, ""));
				String payLabel = typed > 0 ? Lang.t("Pagar", "Pay") : Lang.t("Quitar tudo", "Pay all");
				miniButton(g, mx, my, px + half + 3, by, half, payLabel, !pending && boss && f.loanDebt() > 0 && firm.cash() > 0, C_GOLD,
						() -> firmRequest(FirmPayloads.Action.LOAN_PAY, parseMoney(amountBox.getValue()), 0, 0, 0, ""));
				String[] help = {
						Lang.t("Digite o valor no campo do Caixa.", "Type the amount in the Cash box."),
						Lang.t("O banco empresta até " + fs.loanLimitDays() + "× as vendas", "The bank lends up to " + fs.loanLimitDays() + "× the"),
						Lang.t("das últimas 24 h. O dinheiro vai ao caixa.", "last 24 h of sales, into the cash."),
						Lang.t("Parcelas saem do caixa à meia-noite, em", "Installments leave the cash at midnight"),
						Lang.t(fs.loanDays() + " dias. Com dívida, não dá para sacar;", "over " + fs.loanDays() + " days. No withdrawals while in"),
						Lang.t("atrasou, os dividendos também param.", "debt; overdue also stops dividends.")};
				for (int i = 0; i < help.length; i++) {
					g.text(font, help[i], px, by + 18 + i * 10, C_DISABLED, false);
				}
			}
			case FIRM_TAB_LEVEL -> drawFirmLevels(g, mx, my, px, y, w, y1, firm, tooltips);
			default -> drawFirmStock(g, mx, my, px, y, w, y1, firm, owner, tooltips);
		}
	}

	/** Aba Marcos: nível da empresa, metas do próximo e melhorias. */
	private void drawFirmLevels(GuiGraphicsExtractor g, int mx, int my, int px, int y, int w, int y1, FirmPayloads.FirmView firm,
			List<Runnable> tooltips) {
		var levels = com.cmsj.firm.FirmLevels.LEVELS;
		int level = Math.clamp(firm.finance().level(), 1, levels.size());
		var current = levels.get(level - 1);
		g.text(font, Lang.t("Nível ", "Level ") + level + " • " + current.name(), px, y + 2, C_ACCENT, false);

		// Trilha dos 10 níveis (passe o mouse para ver cada um).
		int dot = Math.min(20, (w - 2) / levels.size());
		for (int i = 0; i < levels.size(); i++) {
			int dx = px + i * dot;
			int dy = y + 13;
			boolean done = i < level;
			boolean hover = mx >= dx && mx < dx + dot - 2 && my >= dy && my < dy + 10;
			g.fill(dx, dy, dx + dot - 2, dy + 10, hover ? C_HOVER : done ? shade(C_GOLD, 0.55) : C_PANEL_2);
			Theme.centered(g, font, String.valueOf(i + 1), dx + (dot - 2) / 2, dy + 1, done ? C_TEXT : C_DISABLED);
			if (hover) {
				var l = levels.get(i);
				List<Component> lines = new ArrayList<>();
				lines.add(Component.literal(Lang.t("Nível ", "Level ") + (i + 1) + ": " + l.name()).withColor(tip(C_GOLD)));
				if (i > 0) {
					lines.add(Component.literal(Lang.t("Meta: ", "Goal: ") + Economy.format(l.revenue()) + Lang.t(" em vendas, ", " in sales, ")
							+ l.shops() + Lang.t(" lojas, ", " shops, ")
							+ l.plots() + Lang.t(" terrenos", " plots")).withColor(tip(C_MUTED)));
				}
				for (String perk : l.perks()) {
					lines.add(Component.literal("• " + perk).withColor(tip(C_GREEN)));
				}
				tooltips.add(() -> g.setComponentTooltipForNextFrame(font, lines, mx, my));
			}
		}

		int ry = y + 28;
		if (level >= levels.size()) {
			g.text(font, Lang.t("Nível máximo! A empresa é um império.", "Max level! The company is an empire."), px, ry, C_GREEN, false);
			ry += 14;
		} else {
			var next = levels.get(level);
			g.text(font, Lang.t("Próximo: ", "Next: ") + next.name(), px, ry, C_TEXT, false);
			long shops = firm.shops().stream().filter(FirmPayloads.ShopRow::linked).count();
			String[] labels = {Lang.t("Vendas totais", "Total sales"), Lang.t("Lojas vinculadas", "Linked shops"),
					Lang.t("Terrenos vinculados", "Linked plots")};
			long[] have = {firm.revenueTotal(), shops, firm.firmPlots()};
			long[] need = {next.revenue(), next.shops(), next.plots()};
			for (int i = 0; i < need.length; i++) {
				int ly = ry + 11 + i * 13;
				boolean ok = have[i] >= need[i];
				String value = i == 0 ? Economy.format(have[i]) + " / " + Economy.format(need[i]) : have[i] + " / " + need[i];
				g.text(font, (ok ? "✔ " : "• ") + labels[i], px, ly, ok ? C_GREEN : C_MUTED, false);
				g.text(font, value, px + w - font.width(value), ly, ok ? C_GREEN : C_TEXT, false);
				int fill = need[i] <= 0 ? w : (int) Math.min(w, w * (double) have[i] / need[i]);
				g.fill(px, ly + 9, px + w, ly + 10, C_PANEL_2);
				g.fill(px, ly + 9, px + fill, ly + 10, ok ? C_GREEN : C_GOLD);
			}
			ry += 11 + need.length * 13 + 2;
			g.text(font, Lang.t("Ao subir:", "On level up:"), px, ry, C_ACCENT, false);
			List<String> perks = next.perks();
			for (int i = 0; i < perks.size() && ry + 10 + i * 10 < y1 - 4; i++) {
				com.cmsj.client.ScrollText.draw(g, font, "• " + perks.get(i), w, px, ry + 10 + i * 10, C_GREEN, false);
			}
			ry += 10 + perks.size() * 10 + 4;
		}
		// Melhorias já conquistadas, somadas.
		double spec = 0, sub = 0, fee = 0, loan = 0;
		int customers = 0, slots = 0;
		for (int i = 0; i < level; i++) {
			var l = levels.get(i);
			spec += l.specialty();
			sub += l.sub();
			fee += l.feeCut();
			loan += l.loan();
			customers += l.customers();
			slots += l.slots();
		}
		if (ry < y1 - 12) {
			String sum = Lang.t("Ganho até aqui: ", "Earned so far: ") + "+" + rate(spec) + " / +" + rate(sub) + ", +" + customers
					+ Lang.t(" cliente/h, +", " customer/h, +") + slots + Lang.t(" vagas", " slots")
					+ (fee > 0 ? ", -" + rate(fee) + Lang.t(" saque", " fee") : "")
					+ (loan > 0 ? ", +" + (int) loan + Lang.t("× empréstimo", "× loan") : "");
			com.cmsj.client.ScrollText.draw(g, font, sum, w, px, ry, C_DISABLED, false);
		}
	}

	private void drawFirmStock(GuiGraphicsExtractor g, int mx, int my, int px, int y, int w, int y1, FirmPayloads.FirmView firm,
			boolean owner, List<Runnable> tooltips) {
		var fs = com.cmsj.data.EconomySettings.firms().finance();
		FirmPayloads.FinanceView f = firm.finance();
		if (!f.listed()) {
			g.text(font, Lang.t("Abrir capital (IPO)", "Go public (IPO)"), px, y + 2, C_ACCENT, false);
			long fee = com.cmsj.tax.TaxState.index(fs.ipoFee());
			boolean salesOk = firm.revenueTotal() >= fs.ipoMinRevenue();
			labelValue(g, px, y + 15, w, Lang.t("Vendas totais exigidas", "Total sales required"), Economy.format(fs.ipoMinRevenue()),
					salesOk ? C_GREEN : C_RED);
			labelValue(g, px, y + 25, w, Lang.t("Custo (do caixa)", "Cost (from cash)"), Economy.format(fee), firm.cash() >= fee ? C_TEXT : C_RED);
			labelValue(g, px, y + 35, w, Lang.t("Preço inicial por ação", "Starting share price"), Economy.formatPrice(f.sharePrice()), C_GOLD);
			g.text(font, Lang.t("Oferecer", "Offer"), px, y + 50, C_TEXT, false);
			smallButton(g, mx, my, px + 50, y + 47, 14, "-", owner, () -> firmFloatPct = Math.max(1, firmFloatPct - 5));
			String pct = firmFloatPct + "%";
			Theme.centered(g, font, pct, px + 84, y + 50, C_GOLD);
			smallButton(g, mx, my, px + 104, y + 47, 14, "+", owner, () -> firmFloatPct = Math.min(fs.maxFloat(), firmFloatPct + 5));
			long shares = (long) fs.totalShares() * firmFloatPct / 100;
			String sharesText = shares + Lang.t(" ações", " shares");
			g.text(font, sharesText, px + w - font.width(sharesText), y + 50, C_MUTED, false);
			bigButton(g, mx, my, px, y + 66, w, Lang.t("Abrir capital", "Go public"), !pending && owner && salesOk && firm.cash() >= fee,
					C_GREEN, () -> firmRequest(FirmPayloads.Action.IPO, 0, firmFloatPct, 0, 0, ""));
			String[] help = {
					Lang.t("As ações entram em Finanças › Ações. Quem", "Shares appear in Finance › Stocks. Buyers'"),
					Lang.t("compra paga o caixa da empresa.", "money goes to the company cash."),
					Lang.t("Preço = (caixa - dívida + " + fs.valuationDays() + " dias de vendas)", "Price = (cash - debt + " + fs.valuationDays() + " days of sales)"),
					Lang.t("÷ " + fs.totalShares() + " ações. Você fica no controle.", "÷ " + fs.totalShares() + " shares. You keep control.")};
			for (int i = 0; i < help.length; i++) {
				g.text(font, help[i], px, y + 90 + i * 10, C_DISABLED, false);
			}
			return;
		}
		int stockId = com.cmsj.firm.FirmFinanceEngine.STOCK_BASE - firm.firmId();
		MarketPayloads.CompanyRow row = company(stockId);
		g.text(font, firm.ticker() + Lang.t(" na bolsa", " on the exchange"), px, y + 2, C_GOLD, false);
		String price = Economy.formatPrice(f.sharePrice());
		g.text(font, price, px + w - font.width(price), y + 2, C_GOLD, !isLight());
		if (row != null) {
			drawSeries(g, mx, my, row.history(), (float) f.sharePrice(), px, y + 13, w, 36);
		}
		int ry = y + 53;
		labelValue(g, px, ry, w, Lang.t("Vendidas / oferecidas", "Sold / offered"), f.soldShares() + " / " + f.floatShares(), C_TEXT);
		labelValue(g, px, ry + 10, w, Lang.t("Valor de mercado", "Market value"),
				Economy.format(Math.round(f.sharePrice() * fs.totalShares())), C_BLUE);
		labelValue(g, px, ry + 20, w, Lang.t("Dividendos pagos", "Dividends paid"), Economy.format(f.dividendsPaid()), C_MUTED);
		// Investidores NPC: quantas ações têm, o humor e o que fizeram na última hora.
		float mood = f.sentiment();
		String moodText = mood > 0.25f ? Lang.t("otimistas", "bullish") : mood < -0.25f ? Lang.t("pessimistas", "bearish")
				: Lang.t("neutros", "neutral");
		String npcText = f.npcShares() + Lang.t(" ações, ", " shares, ") + moodText
				+ (f.lastNpcTrade() > 0 ? " ▲" + f.lastNpcTrade() : f.lastNpcTrade() < 0 ? " ▼" + (-f.lastNpcTrade()) : "");
		labelValue(g, px, ry + 30, w, Lang.t("Investidores NPC", "NPC investors"), npcText,
				mood > 0.25f ? C_GREEN : mood < -0.25f ? C_RED : C_MUTED);
		if (mx >= px && mx < px + w && my >= ry + 30 && my < ry + 40) {
			tooltips.add(() -> g.setComponentTooltipForNextFrame(font, List.of(
					Component.literal(Lang.t("Investidores NPC", "NPC investors")).withColor(tip(C_GOLD)),
					Component.literal(Lang.t("A cada hora compram (dinheiro entra no caixa)", "Every hour they buy (money goes into the cash)")).withColor(tip(C_MUTED)),
					Component.literal(Lang.t("ou vendem (a empresa paga com o caixa).", "or sell (the company pays from the cash).")).withColor(tip(C_MUTED)),
					Component.literal(Lang.t("Gostam de vendas subindo e dividendos altos;", "They like rising sales and high dividends;")).withColor(tip(C_GREEN)),
					Component.literal(Lang.t("fogem de vendas caindo e empréstimo atrasado.", "they flee falling sales and overdue loans.")).withColor(tip(C_RED)),
					Component.literal(Lang.t("▲/▼: o que fizeram na última hora.", "▲/▼: what they did last hour.")).withColor(tip(C_DISABLED))), mx, my));
		}
		ry += 10;
		g.text(font, Lang.t("Dividendos", "Dividends"), px, ry + 35, C_TEXT, false);
		smallButton(g, mx, my, px + 60, ry + 32, 14, "-", owner && !pending,
				() -> firmRequest(FirmPayloads.Action.SET_PAYOUT, 0, Math.max(0, f.payout() - 5), 0, 0, ""));
		Theme.centered(g, font, f.payout() + "%", px + 92, ry + 35, C_GOLD);
		smallButton(g, mx, my, px + 110, ry + 32, 14, "+", owner && !pending,
				() -> firmRequest(FirmPayloads.Action.SET_PAYOUT, 0, Math.min(fs.maxPayout(), f.payout() + 5), 0, 0, ""));
		String perDay = Lang.t("das vendas/dia", "of daily sales");
		g.text(font, perDay, px + w - font.width(perDay), ry + 35, C_MUTED, false);
		long next = Math.round(f.lastDayRevenue() * f.payout() / 100.0 * f.soldShares() / fs.totalShares());
		labelValue(g, px, ry + 50, w, Lang.t("Próximo pagamento (aprox.)", "Next payout (approx.)"), Economy.format(next), C_GREEN);
		String[] help = {
				Lang.t("Pagos do caixa à meia-noite, sobre as vendas", "Paid from the cash at midnight, on the"),
				Lang.t("do dia, só às ações do público.", "day's sales, to public shares only."),
				Lang.t("Quem vende ações recebe do caixa.", "Sellers are paid from the cash."),
				Lang.t("Fechar a empresa recompra todas.", "Closing the company buys them all back.")};
		for (int i = 0; i < help.length; i++) {
			if (ry + 64 + i * 10 < y1 - 8) {
				g.text(font, help[i], px, ry + 64 + i * 10, C_DISABLED, false);
			}
		}
	}

	/** Abas Lojas / Terrenos / Membros do painel da empresa. */
	private void drawFirmLists(GuiGraphicsExtractor g, int mx, int my, int x0, int py, int y1, FirmPayloads.FirmView firm,
			boolean owner, boolean boss, List<Runnable> tooltips) {
		// Lista (abas internas).
		g.fill(x0, py, x0 + FIRM_LIST_W, y1, C_PANEL);
		int tx = x0 + 4;
		tx += subTab(g, mx, my, tx, py + 3, Lang.t("Lojas ", "Shops ") + firmShopSlots(),
				firmTab == FIRM_TAB_SHOPS, () -> {
					firmTab = FIRM_TAB_SHOPS;
					firmScroll = 0;
				}) + 2;
		tx += subTab(g, mx, my, tx, py + 3, Lang.t("Terrenos ", "Plots ") + firm.firmPlots(), firmTab == FIRM_TAB_PLOTS, () -> {
			firmTab = FIRM_TAB_PLOTS;
			firmScroll = 0;
		}) + 2;
		subTab(g, mx, my, tx, py + 3, Lang.t("Membros ", "Members ") + firm.members().size(), firmTab == FIRM_TAB_MEMBERS, () -> {
			firmTab = FIRM_TAB_MEMBERS;
			firmScroll = 0;
		});
		FirmPayloads.FinanceView fin = firm.finance();
		int tx2 = x0 + 4;
		tx2 += subTab(g, mx, my, tx2, py + 17, Lang.t("Relatório", "Report"), firmTab == FIRM_TAB_REPORT, () -> firmTab = FIRM_TAB_REPORT) + 2;
		tx2 += subTab(g, mx, my, tx2, py + 17, Lang.t("Salários", "Salaries") + (fin.owedSalary() > 0 ? " !" : ""),
				firmTab == FIRM_TAB_SALARY, () -> firmTab = FIRM_TAB_SALARY) + 2;
		tx2 += subTab(g, mx, my, tx2, py + 17, Lang.t("Banco", "Bank") + (fin.loanOverdue() > 0 ? " !" : ""),
				firmTab == FIRM_TAB_LOAN, () -> firmTab = FIRM_TAB_LOAN) + 2;
		tx2 += subTab(g, mx, my, tx2, py + 17, Lang.t("Bolsa", "Stocks") + (fin.listed() ? " ▲" : ""), firmTab == FIRM_TAB_STOCK,
				() -> firmTab = FIRM_TAB_STOCK) + 2;
		subTab(g, mx, my, tx2, py + 17, "★" + fin.level(), firmTab == FIRM_TAB_LEVEL, () -> firmTab = FIRM_TAB_LEVEL);
		if (firmTab >= FIRM_TAB_REPORT) {
			drawFirmFinance(g, mx, my, x0, py + 33, y1, firm, owner, boss, tooltips);
			return;
		}
		int rowH = 14;
		int listY = py + 33;
		int listBottom = firmTab == FIRM_TAB_MEMBERS ? y1 - 20 : y1 - 2;
		int visible = (listBottom - listY) / rowH;
		int rows = switch (firmTab) {
			case FIRM_TAB_SHOPS -> firm.shops().size();
			case FIRM_TAB_PLOTS -> firm.plots().size();
			default -> firm.members().size() + firm.sentInvites().size();
		};
		int maxScroll = Math.max(0, rows - visible);
		firmScroll = Math.clamp(firmScroll, 0, maxScroll);
		int rowRight = x0 + FIRM_LIST_W - 6;
		if (rows == 0) {
			String[] empty = firmTab == FIRM_TAB_SHOPS
					? new String[]{Lang.t("Nenhuma loja.", "No shops."), Lang.t("Crie lojas na aba Lojas.", "Create shops in the Shops tab.")}
					: new String[]{Lang.t("Nenhum terreno.", "No plots."), Lang.t("Compre na aba Terras.", "Buy one in the Land tab.")};
			g.text(font, empty[0], x0 + 6, listY + 4, C_DISABLED, false);
			g.text(font, empty[1], x0 + 6, listY + 15, C_DISABLED, false);
		}
		for (int i = 0; i < visible && firmScroll + i < rows; i++) {
			int index = firmScroll + i;
			int ry = listY + i * rowH;
			g.fill(x0 + 4, ry, rowRight + 2, ry + rowH - 1, C_PANEL_2);
			if (firmTab == FIRM_TAB_SHOPS) {
				FirmPayloads.ShopRow shop = firm.shops().get(index);
				g.fill(x0 + 4, ry, x0 + 6, ry + rowH - 1, shop.linked() ? C_GOLD : C_PANEL_2);
				g.text(font, shop.where(), x0 + 9, ry + 3, shop.linked() ? C_TEXT : C_MUTED, false);
				if (shop.linked() && shop.today() > 0) {
					g.text(font, Economy.format(shop.today()), x0 + 14 + font.width(shop.where()), ry + 3, C_GREEN, false);
				}
				if (shop.mine()) {
					String label = shop.linked() ? Lang.t("Desvincular", "Unlink") : Lang.t("Vincular", "Link");
					int bw = font.width(label) + 10;
					miniButton(g, mx, my, rowRight - bw, ry + 1, bw, label, !pending, shop.linked() ? C_RED : C_GREEN,
							() -> firmRequest(FirmPayloads.Action.LINK_SHOP, 0, shop.id(), 0, 0, ""));
				} else {
					String who = shop.ownerName();
					g.text(font, who, rowRight - font.width(who), ry + 3, C_DISABLED, false);
				}
			} else if (firmTab == FIRM_TAB_PLOTS) {
				FirmPayloads.PlotRow plot = firm.plots().get(index);
				g.fill(x0 + 4, ry, x0 + 6, ry + rowH - 1, plot.linked() ? C_GOLD : C_PANEL_2);
				String where = (plot.x() * 16) + ", " + (plot.z() * 16);
				g.text(font, where, x0 + 9, ry + 3, plot.linked() ? C_TEXT : C_MUTED, false);
				g.text(font, dimensionName(plot.dimension()), x0 + 13 + font.width(where), ry + 3, C_DISABLED, false);
				if (plot.mine()) {
					String label = plot.linked() ? Lang.t("Desvincular", "Unlink") : Lang.t("Vincular", "Link");
					int bw = font.width(label) + 10;
					miniButton(g, mx, my, rowRight - bw, ry + 1, bw, label, !pending, plot.linked() ? C_RED : C_GREEN,
							() -> firmRequest(FirmPayloads.Action.LINK_PLOT, 0, 0, plot.x(), plot.z(), plot.dimension()));
				} else {
					g.text(font, plot.ownerName(), rowRight - font.width(plot.ownerName()), ry + 3, C_DISABLED, false);
				}
			} else if (index < firm.members().size()) {
				FirmPayloads.MemberRow member = firm.members().get(index);
				g.fill(x0 + 8, ry + 4, x0 + 12, ry + 8, member.online() ? C_GREEN : C_DISABLED);
				g.text(font, member.name(), x0 + 16, ry + 3, C_TEXT, false);
				g.text(font, firmRole(member.role()), x0 + 20 + font.width(member.name()), ry + 3, firmRoleColor(member.role()), false);
				int bx = rowRight;
				boolean paid = !com.cmsj.firm.FirmData.isOwner(member.role());
				int nameW = 8 + font.width(member.name()) + 4 + font.width(firmRole(member.role()));
				if (paid && (boss || member.me()) && mx >= x0 + 8 && mx < x0 + 8 + nameW && my >= ry && my < ry + rowH) {
					g.fill(x0 + 16, ry + rowH - 3, x0 + 16 + font.width(member.name()), ry + rowH - 2, C_BLUE);
					List<Component> lines = new ArrayList<>();
					lines.add(Component.literal(Lang.t("Contrato de ", "Contract: ") + member.name()).withColor(tip(C_GOLD)));
					contractLines(member.contract(), member.salary()).forEach(l -> lines.add(Component.literal(l).withColor(tip(C_MUTED))));
					if (member.commissionTotal() > 0) {
						lines.add(Component.literal(Lang.t("Comissões recebidas: ", "Commissions earned: ") + Economy.format(member.commissionTotal())).withColor(tip(C_GREEN)));
					}
					if (owner) {
						lines.add(Component.literal(Lang.t("Clique para propor outro contrato", "Click to offer another contract")).withColor(tip(C_BLUE)));
					}
					tooltips.add(() -> g.setComponentTooltipForNextFrame(font, lines, mx, my));
				}
				if (owner && paid) {
					building.add(new Hotspot(x0 + 8, ry, nameW, rowH - 1, () -> openOffer(member.name(), member.role(), member.contract())));
				}
				boolean canKick = com.cmsj.firm.FirmData.isBoss(firm.myRole())
						&& com.cmsj.firm.FirmData.rank(member.role()) > com.cmsj.firm.FirmData.rank(firm.myRole());
				if (canKick) {
					bx -= 11;
					boolean confirm = kickConfirm.equals(member.uuid()) && System.currentTimeMillis() < kickConfirmUntil;
					miniButton(g, mx, my, bx, ry + 1, 11, confirm ? "!" : "x", !pending, C_RED, () -> {
						if (kickConfirm.equals(member.uuid()) && System.currentTimeMillis() < kickConfirmUntil) {
							kickConfirm = "";
							firmRequest(FirmPayloads.Action.KICK, 0, 0, 0, 0, member.uuid());
						} else {
							kickConfirm = member.uuid();
							kickConfirmUntil = System.currentTimeMillis() + 3000;
						}
					});
					if (mx >= bx && mx < bx + 11 && my >= ry && my < ry + rowH) {
						tooltips.add(() -> g.setComponentTooltipForNextFrame(font, List.of(
								Component.literal(confirm ? Lang.t("Clique de novo para demitir", "Click again to fire")
										: Lang.t("Tirar da empresa", "Remove from company")).withColor(tip(C_RED)),
								Component.literal(member.contract().hasPenalty() ? Lang.t("Multa paga pelo caixa: ", "Penalty paid from the cash: ")
										+ Economy.format(member.contract().penalty()) : Lang.t("Sem multa. Salário atrasado é pago.", "No penalty. Overdue salary is paid."))
										.withColor(tip(C_MUTED))), mx, my));
					}
				}
				if (owner && !com.cmsj.firm.FirmData.isOwner(member.role())) {
					String label = member.role() == com.cmsj.firm.FirmData.MANAGER ? Lang.t("Rebaixar", "Demote") : Lang.t("Promover", "Promote");
					int bw = font.width(label) + 10;
					bx -= bw + 3;
					miniButton(g, mx, my, bx, ry + 1, bw, label, !pending, C_BLUE,
							() -> firmRequest(FirmPayloads.Action.TOGGLE_ROLE, 0, 0, 0, 0, member.uuid()));
				}
				// Só o CEO nomeia (ou tira) o COO, o segundo dono.
				if (firm.myRole() == com.cmsj.firm.FirmData.OWNER && member.role() != com.cmsj.firm.FirmData.OWNER) {
					boolean isCoo = member.role() == com.cmsj.firm.FirmData.COO;
					String label = isCoo ? Lang.t("Tirar COO", "Remove COO") : "COO";
					int bw = font.width(label) + 10;
					bx -= bw + 3;
					miniButton(g, mx, my, bx, ry + 1, bw, label, !pending, C_GOLD,
							() -> firmRequest(FirmPayloads.Action.TOGGLE_COO, 0, 0, 0, 0, member.uuid()));
					if (mx >= bx && mx < bx + bw && my >= ry && my < ry + rowH) {
						tooltips.add(() -> g.setComponentTooltipForNextFrame(font, List.of(
								Component.literal(isCoo ? Lang.t("Volta a ser gerente", "Back to manager")
										: Lang.t("Nomear COO (segundo dono)", "Make COO (second owner)")).withColor(tip(C_GOLD)),
								Component.literal(Lang.t("O COO faz tudo que o CEO faz: saca, define salários,",
										"The COO does everything the CEO does: withdraws, sets salaries,")).withColor(tip(C_MUTED)),
								Component.literal(Lang.t("pega empréstimo, abre capital e muda cargos.",
										"takes loans, goes public and changes roles.")).withColor(tip(C_MUTED)),
								Component.literal(Lang.t("Só o CEO fecha a empresa e escolhe o COO. Só há um.",
										"Only the CEO closes the company and picks the COO. Just one.")).withColor(tip(C_DISABLED))), mx, my));
					}
				}
			} else {
				FirmPayloads.InviteRow invite = firm.sentInvites().get(index - firm.members().size());
				g.text(font, invite.name(), x0 + 16, ry + 3, C_MUTED, false);
				g.text(font, firm.members().stream().anyMatch(m -> m.uuid().equals(invite.id())) ? Lang.t("contrato enviado", "contract sent")
						: Lang.t("convidado", "invited"), x0 + 20 + font.width(invite.name()), ry + 3, C_DISABLED, false);
				if (boss) {
					miniButton(g, mx, my, rowRight - 11, ry + 1, 11, "x", !pending, C_RED,
							() -> firmRequest(FirmPayloads.Action.CANCEL_INVITE, 0, 0, 0, 0, invite.id()));
				}
			}
		}
		if (maxScroll > 0) {
			int trackX = x0 + FIRM_LIST_W - 3;
			int trackH = visible * rowH - 1;
			int thumbH = Math.max(10, trackH * visible / rows);
			int thumbY = listY + (trackH - thumbH) * firmScroll / maxScroll;
			g.fill(trackX, listY, trackX + 2, listY + trackH, C_PANEL_2);
			g.fill(trackX, thumbY, trackX + 2, thumbY + thumbH, C_BORDER);
		}
		if (firmTab == FIRM_TAB_MEMBERS) {
			if (boss) {
				boolean canInvite = !pending && !friendBox.getValue().isBlank();
				miniButton(g, mx, my, x0 + FIRM_LIST_W - 62, y1 - 16, 56,
						owner ? Lang.t("Contrato", "Contract") : Lang.t("Convidar", "Invite"), canInvite, C_GREEN, this::firmInvite);
			} else {
				g.text(font, Lang.t("Só dono e gerentes convidam.", "Only owner and managers invite."), x0 + 6, y1 - 14, C_DISABLED, false);
			}
		} else if (rows > 0 && firmTab == FIRM_TAB_SHOPS && my >= listY && my < listBottom && mx >= x0 && mx < x0 + FIRM_LIST_W) {
			tooltips.add(() -> g.setComponentTooltipForNextFrame(font, List.of(
					Component.literal(Lang.t("Loja vinculada", "Linked shop")).withColor(tip(C_GOLD)),
					Component.literal(Lang.t("A renda vai para o caixa da empresa.", "Its income goes to the company cash.")).withColor(tip(C_MUTED)),
					Component.literal(Lang.t("Membros podem abrir e repor;", "Members can open and restock it;")).withColor(tip(C_MUTED)),
					Component.literal(Lang.t("gerentes mudam as margens.", "managers change the margins.")).withColor(tip(C_MUTED))), mx, my));
		} else if (rows > 0 && firmTab == FIRM_TAB_PLOTS && my >= listY && my < listBottom && mx >= x0 && mx < x0 + FIRM_LIST_W) {
			tooltips.add(() -> g.setComponentTooltipForNextFrame(font, List.of(
					Component.literal(Lang.t("Terreno vinculado", "Linked plot")).withColor(tip(C_GOLD)),
					Component.literal(Lang.t("Todos da empresa constroem nele.", "Everyone in the company builds on it.")).withColor(tip(C_MUTED)),
					Component.literal(Lang.t("O IPTU sai do caixa da empresa.", "Its land tax comes from the company cash.")).withColor(tip(C_MUTED))), mx, my));
		}
	}

	/** Troca da sub-área (só o dono): grade, preço e confirmação. */
	private void drawFirmSubPicker(GuiGraphicsExtractor g, int mx, int my, int x0, int py, int y1, FirmPayloads.FirmView firm) {
		var settings = com.cmsj.data.EconomySettings.firms();
		MarketCategory[] categories = MarketCategory.values();
		int main = firmSpecialty(firm.specialty()).ordinal();
		int current = firm.subSpecialty().isEmpty() ? -1 : firmSpecialty(firm.subSpecialty()).ordinal();
		long price = current < 0 ? 0 : settings.subChangeCost();
		g.fill(x0, py, x0 + FIRM_LIST_W, y1, C_PANEL);
		g.text(font, "☆ " + (current < 0 ? Lang.t("Escolher sub-área", "Pick sub-area") : Lang.t("Trocar sub-área", "Change sub-area")),
				x0 + 6, py + 5, C_BLUE, false);
		com.cmsj.client.ScrollText.draw(g, font, Lang.t("+" + rate(settings.subSpecialtyBonus()) + " nas vendas desses produtos.",
				"+" + rate(settings.subSpecialtyBonus()) + " on sales of these products."), FIRM_LIST_W - 12, x0 + 6, py + 17, C_MUTED, false);
		categoryChips(g, mx, my, x0 + 6, py + 30, FIRM_LIST_W - 12, main, current, firmSubChoice, main, index -> firmSubChoice = index);
		int by = py + 30 + 3 * 16 + 4;
		boolean valid = firmSubChoice >= 0 && firmSubChoice != main && firmSubChoice != current;
		boolean afford = firm.cash() >= price;
		labelValue(g, x0 + 6, by, FIRM_LIST_W - 12, Lang.t("Custo (do caixa)", "Cost (from the cash)"),
				price == 0 ? Lang.t("grátis", "free") : Economy.format(price), afford ? C_GOLD : C_RED);
		String label = valid ? Lang.t("Trocar para ", "Change to ") + categories[firmSubChoice].label()
				: Lang.t("Escolha uma categoria", "Pick a category");
		bigButton(g, mx, my, x0 + 6, by + 14, FIRM_LIST_W - 12, label, !pending && valid && afford, C_BLUE, () -> {
			firmRequest(FirmPayloads.Action.SET_SUB, 0, firmSubChoice, 0, 0, "");
			firmSubPicker = false;
		});
		if (!afford) {
			g.text(font, Lang.t("O caixa não tem dinheiro suficiente.", "Not enough money in the cash."), x0 + 6, by + 34, C_RED, false);
		}
		miniButton(g, mx, my, x0 + FIRM_LIST_W - 62, y1 - 15, 56, Lang.t("Cancelar", "Cancel"), true, C_RED, () -> firmSubPicker = false);
	}

	private void firmInvite() {
		String name = friendBox.getValue().trim();
		if (!pending && !name.isEmpty() && com.cmsj.firm.FirmData.isOwner(data.firm().myRole())) {
			openOffer(name, com.cmsj.firm.FirmData.EMPLOYEE, com.cmsj.firm.FirmData.Contract.STANDARD);
			return;
		}
		if (!pending && !name.isEmpty()) {
			firmRequest(FirmPayloads.Action.INVITE, 0, 0, 0, 0, name);
			friendBox.setValue("");
		}
	}

	// ---------------------------------------------------------------- bolsa

	private static final int STOCK_LIST_W = 230;
	private static final int STOCK_ROW_H = 13;
	private int selectedCompany = -1;
	private long stockQty = 1;
	private int stockScroll;
	private MarketCategory stockCategory;
	private boolean stockMine;

	private MarketPayloads.CompanyRow company(int id) {
		for (MarketPayloads.CompanyRow c : data.companies()) {
			if (c.id() == id) {
				return c;
			}
		}
		return null;
	}

	private static double change24(MarketPayloads.CompanyRow c) {
		float[] h = c.history();
		if (h.length < 2) {
			return 0;
		}
		float past = h[Math.max(0, h.length - 25)];
		return past <= 0 ? 0 : (c.price() - past) / past;
	}

	private long maxStockQty() {
		MarketPayloads.CompanyRow c = company(selectedCompany);
		if (c == null) {
			return 1;
		}
		long buy = (long) Math.floor(data.balance() / (c.price() * 1.005));
		return Math.max(1, Math.max(buy, c.shares()));
	}

	private List<MarketPayloads.CompanyRow> visibleCompanies() {
		String query = search == null ? "" : search.getValue().trim().toLowerCase(PT_BR);
		List<MarketPayloads.CompanyRow> rows = new ArrayList<>();
		for (MarketPayloads.CompanyRow c : data.companies()) {
			if (stockCategory != null && c.category() != stockCategory.ordinal()) {
				continue;
			}
			if (stockMine && c.shares() <= 0) {
				continue;
			}
			if (!query.isEmpty() && !c.name().toLowerCase(PT_BR).contains(query)
					&& !c.ticker().toLowerCase(PT_BR).contains(query)) {
				continue;
			}
			rows.add(c);
		}
		if (stockMine) {
			rows.sort(Comparator.comparingDouble((MarketPayloads.CompanyRow c) -> -c.price() * c.shares()));
		} else {
			rows.sort(Comparator.comparing(MarketPayloads.CompanyRow::ticker));
		}
		return rows;
	}

	private void drawStocks(GuiGraphicsExtractor g, int mx, int my, int y0, int y1, List<Runnable> tooltips) {
		int x0 = left + 8;
		g.fill(x0, y0, x0 + STOCK_LIST_W, y1, C_PANEL);

		// Filtros.
		String catLabel = stockCategory == null ? Lang.tr("Todas") : stockCategory.label();
		smallButton(g, mx, my, x0 + 2, y0 + 1, 66, font.plainSubstrByWidth(catLabel, 62), true, () -> {
			MarketCategory[] values = MarketCategory.values();
			stockCategory = stockCategory == null ? values[0]
					: stockCategory.ordinal() + 1 < values.length ? values[stockCategory.ordinal() + 1] : null;
			stockScroll = 0;
		});
		smallButton(g, mx, my, x0 + 70, y0 + 1, 46, Lang.tr("Minhas"), true, () -> {
			stockMine = !stockMine;
			stockScroll = 0;
		});
		if (stockMine) {
			g.outline(x0 + 70, y0 + 1, 46, 14, C_GOLD);
		}

		// Lista.
		int listY = y0 + 18;
		int visible = (y1 - listY) / STOCK_ROW_H;
		List<MarketPayloads.CompanyRow> rows = visibleCompanies();
		stockScroll = Math.clamp(stockScroll, 0, Math.max(0, rows.size() - visible));
		if (rows.isEmpty()) {
			g.text(font, stockMine ? Lang.tr("Você ainda não tem ações.") : Lang.tr("Nenhuma empresa encontrada."), x0 + 6, listY + 4,
					C_DISABLED, false);
		}
		for (int i = 0; i < visible && stockScroll + i < rows.size(); i++) {
			MarketPayloads.CompanyRow c = rows.get(stockScroll + i);
			int ry = listY + i * STOCK_ROW_H;
			boolean hover = mx >= x0 && mx < x0 + STOCK_LIST_W - 4 && my >= ry && my < ry + STOCK_ROW_H - 1;
			boolean selected = c.id() == selectedCompany;
			if (hover || selected) {
				g.fill(x0 + 1, ry, x0 + STOCK_LIST_W - 4, ry + STOCK_ROW_H - 1, selected ? C_PANEL_2 : C_HOVER);
			}
			if (selected) {
				g.fill(x0 + 1, ry, x0 + 3, ry + STOCK_ROW_H - 1, C_BLUE);
			}
			if (c.shares() > 0) {
				g.fill(x0 + 4, ry + 5, x0 + 6, ry + 7, C_GOLD);
			}
			g.text(font, c.ticker(), x0 + 8, ry + 2, C_TEXT, false);
			double change = change24(c);
			String pct = percent(change, true);
			String price = Economy.formatPrice(c.price());
			int pctX = x0 + STOCK_LIST_W - 6 - font.width(pct);
			int priceX = x0 + STOCK_LIST_W - 50 - font.width(price);
			g.text(font, pct, pctX, ry + 2, change >= 0 ? C_GREEN : C_RED, false);
			g.text(font, price, priceX, ry + 2, C_GOLD, false);
			com.cmsj.client.ScrollText.draw(g, font, c.name(), priceX - (x0 + 44) - 4, x0 + 44, ry + 2, C_MUTED, false);
			building.add(new Hotspot(x0, ry, STOCK_LIST_W - 4, STOCK_ROW_H - 1, () -> {
				if (selectedCompany != c.id()) {
					selectedCompany = c.id();
					stockQty = 1;
				}
			}));
		}
		if (rows.size() > visible) {
			int trackX = x0 + STOCK_LIST_W - 3;
			int trackH = visible * STOCK_ROW_H;
			int thumbH = Math.max(10, trackH * visible / rows.size());
			int thumbY = listY + (trackH - thumbH) * stockScroll / Math.max(1, rows.size() - visible);
			g.fill(trackX, listY, trackX + 2, listY + trackH, C_PANEL_2);
			g.fill(trackX, thumbY, trackX + 2, thumbY + thumbH, C_BORDER);
		}

		// Detalhe.
		int rx = x0 + STOCK_LIST_W + 6;
		int rw = W - 16 - STOCK_LIST_W - 6;
		g.fill(rx, y0, rx + rw, y1, C_PANEL);
		MarketPayloads.CompanyRow c = company(selectedCompany);
		int px = rx + 6;
		int w = rw - 12;
		if (c == null) {
			drawPortfolio(g, px, y0, w);
			return;
		}
		com.cmsj.client.ScrollText.draw(g, font, c.name(), w, px, y0 + 5, C_TEXT, false);
		g.text(font, c.ticker() + " • " + MarketCategory.byOrdinal(c.category()).label(), px, y0 + 15, C_MUTED, false);
		String price = Economy.formatPrice(c.price());
		g.text(font, price, px + w - font.width(price), y0 + 15, C_GOLD, !isLight());
		double change = change24(c);
		String chText = Lang.tr("24h ") + (change >= 0 ? "▲ " : "▼ ") + percent(Math.abs(change), false);
		g.text(font, chText, px, y0 + 26, change >= 0 ? C_GREEN : C_RED, false);
		String divText = c.dividendYield() > 0
				? "Div. " + yieldText(c.dividendYield()) + Lang.t("/dia", "/day")
				: Lang.t("Sem dividendos", "No dividends");
		g.text(font, divText, px + w - font.width(divText), y0 + 26, c.dividendYield() > 0 ? C_GOLD : C_DISABLED, false);
		if (mx >= px + w - font.width(divText) && mx < px + w && my >= y0 + 24 && my < y0 + 35) {
			tooltips.add(() -> g.setComponentTooltipForNextFrame(font, List.of(
					Component.literal(Lang.t("Dividendos", "Dividends")).withColor(tip(C_GOLD)),
					Component.literal(c.dividendYield() > 0
							? Lang.t("Paga " + yieldText(c.dividendYield()) + " do preço da ação por dia,",
							Lang.tr("Pays ") + yieldText(c.dividendYield()) + Lang.tr(" of the share price per day,"))
							: Lang.t("Essa empresa reinveste tudo: não paga renda,", "This company reinvests everything: no income,")).withColor(tip(C_MUTED)),
					Component.literal(c.dividendYield() > 0
							? Lang.t("direto na conta corrente, à meia-noite do mercado.", "straight to your checking account at market midnight.")
: Lang.t("aposta só na valorização da ação.", "you only bet on the share price.")).withColor(tip(C_MUTED)),
						Component.literal(c.dividendYield() > 0
								? Lang.t("≈" + yieldText(c.dividendYield() * com.cmsj.data.EconomySettings.bank().dividendMonthDays()) + " por mês (" + com.cmsj.data.EconomySettings.bank().dividendMonthDays() + " dias de jogo).",
								"≈" + yieldText(c.dividendYield() * com.cmsj.data.EconomySettings.bank().dividendMonthDays()) + " per month (" + com.cmsj.data.EconomySettings.bank().dividendMonthDays() + " game days).")
								: "").withColor(tip(C_GOLD))), mx, my));
		}
		drawSeries(g, mx, my, c.history(), (float) c.price(), px, y0 + 37, w, 46);

		g.text(font, Lang.tr("Você tem ") + c.shares() + Lang.tr(" ações"), px, y0 + 88, C_TEXT, false);
		if (c.shares() > 0) {
			double avg = (double) c.cost() / c.shares();
			double value = c.price() * c.shares();
			double pl = value - c.cost();
			g.text(font, Lang.tr("Médio ") + Economy.formatPrice(avg), px, y0 + 98, C_MUTED, false);
			String plText = (pl >= 0 ? "+" : "-") + Economy.format(Math.round(Math.abs(pl)));
			g.text(font, plText, px + w - font.width(plText), y0 + 98, pl >= 0 ? C_GREEN : C_RED, false);
		} else {
			g.text(font, com.cmsj.firm.FirmFinanceEngine.isFirmStock(c.id())
					? Lang.t("Empresa de jogador: preço pelo caixa e vendas.", "Player company: priced by cash and sales.")
					: Lang.tr("Sobe e desce com o setor e os eventos."), px, y0 + 98, C_DISABLED, false);
		}
		if (c.dividendYield() > 0) {
			long perDay = (long) Math.floor(c.price() * c.dividendYield() * Math.max(c.shares(), stockQty));
			String who = c.shares() > 0 ? Lang.t("Sua renda/dia", "Your income/day")
					: Lang.t("Renda/dia de " + stockQty + " ações", "Income/day for " + stockQty + " shares");
			labelValue(g, px, y0 + 112, w, who, "+" + Economy.format(perDay), C_GREEN);
		}

		// Quantidade.
		int qy = y1 - 50;
		long maxBuy = (long) Math.floor(data.balance() / (c.price() * 1.005));
		smallButton(g, mx, my, px, qy, 14, "-", true, () -> stockQty = Math.max(1, stockQty - 1));
		g.fill(px + 16, qy, px + 60, qy + 14, C_PANEL_2);
		Theme.centered(g, font, String.valueOf(stockQty), px + 38, qy + 3, C_TEXT);
		smallButton(g, mx, my, px + 62, qy, 14, "+", true, () -> stockQty = Math.min(maxStockQty(), stockQty + 1));
		smallButton(g, mx, my, px + 80, qy, 22, "10", true, () -> stockQty = Math.min(maxStockQty(), 10));
		smallButton(g, mx, my, px + 104, qy, 26, "100", true, () -> stockQty = Math.min(maxStockQty(), 100));
		smallButton(g, mx, my, px + 132, qy, w - 132, Lang.tr("Máx"), true, () -> stockQty = Math.max(1, maxStockQty()));
		if (mx >= px + 132 && mx < px + w && my >= qy && my < qy + 14) {
			tooltips.add(() -> g.setTooltipForNextFrame(font, Component.literal(Lang.tr("Máximo: compra com todo o bolso ou vende tudo que tem")), mx, my));
		}

		long gross = Math.round(c.price() * stockQty);
		long fee = Math.max(1, Math.round(gross * 0.005));
		g.text(font, Lang.tr("Total ") + Economy.format(gross), px, qy + 18, C_TEXT, false);
		String feeText = "+" + Economy.format(fee) + Lang.tr(" taxa");
		g.text(font, feeText, px + w - font.width(feeText), qy + 18, C_MUTED, false);

		int half = (w - 2) / 2;
		// CEO e COO não compram ações da própria empresa.
		boolean ownFirm = data.firm().firmId() >= 0 && c.id() == com.cmsj.firm.FirmFinanceEngine.STOCK_BASE - data.firm().firmId()
				&& com.cmsj.firm.FirmData.isOwner(data.firm().myRole());
		boolean canBuy = !pending && maxBuy >= 1 && !ownFirm;
		boolean canSell = !pending && c.shares() > 0;
		bigButton(g, mx, my, px, y1 - 20, half, canBuy ? Lang.tr("Comprar") : ownFirm ? Lang.t("Sua empresa", "Your company") : Lang.tr("Falta no bolso"), canBuy, C_GREEN,
				() -> bankAction(MarketPayloads.BankAction.BUY_SHARES, stockQty, c.id()));
		bigButton(g, mx, my, px + half + 2, y1 - 20, half, Lang.tr("Vender"), canSell, C_GOLD,
				() -> bankAction(MarketPayloads.BankAction.SELL_SHARES, stockQty, c.id()));
	}

	private void drawPortfolio(GuiGraphicsExtractor g, int px, int y0, int w) {
		MarketPayloads.BankView bank = data.bank();
		g.text(font, Lang.tr("Sua carteira"), px, y0 + 5, C_ACCENT, false);
		labelValue(g, px, y0 + 18, w, Lang.tr("Valor"), Economy.format(bank.portfolioValue()), C_BLUE);
		labelValue(g, px, y0 + 28, w, Lang.tr("Investido"), Economy.format(bank.portfolioCost()), C_MUTED);
		long profit = bank.portfolioValue() - bank.portfolioCost();
		labelValue(g, px, y0 + 38, w, Lang.tr("Lucro"), (profit >= 0 ? "+" : "-") + Economy.format(Math.abs(profit)),
				profit >= 0 ? C_GREEN : C_RED);
		labelValue(g, px, y0 + 48, w, Lang.t("Dividendos/dia", "Dividends/day"), "+" + Economy.format(bank.expectedDividend()), C_GREEN);
		labelValue(g, px, y0 + 58, w, Lang.t("Já recebido", "Received so far"), Economy.format(bank.dividendsTotal()), C_MUTED);
		List<MarketPayloads.CompanyRow> mine = new ArrayList<>();
		for (MarketPayloads.CompanyRow c : data.companies()) {
			if (c.shares() > 0) {
				mine.add(c);
			}
		}
		mine.sort(Comparator.comparingDouble((MarketPayloads.CompanyRow c) -> -c.price() * c.shares()));
		int y = y0 + 74;
		if (mine.isEmpty()) {
			g.text(font, Lang.tr("Selecione uma empresa na lista"), px, y, C_MUTED, false);
			g.text(font, Lang.tr("para ver o gráfico e comprar."), px, y + 10, C_MUTED, false);
			g.text(font, Lang.tr("Compra com o dinheiro do bolso;"), px, y + 30, C_DISABLED, false);
			g.text(font, Lang.tr("a venda volta para o bolso."), px, y + 40, C_DISABLED, false);
			g.text(font, Lang.t("Taxa de corretagem: " + rate(com.cmsj.data.EconomySettings.bank().stockFee()) + ".", "Brokerage fee: " + rate(com.cmsj.data.EconomySettings.bank().stockFee()) + "."), px, y + 50, C_DISABLED, false);
			return;
		}
		for (int i = 0; i < mine.size() && i < 9 && y + i * 11 < y0 + 178; i++) {
			MarketPayloads.CompanyRow c = mine.get(i);
			double pl = c.price() * c.shares() - c.cost();
			g.text(font, c.ticker() + " ×" + c.shares(), px, y + i * 11, C_TEXT, false);
			String v = (pl >= 0 ? "+" : "-") + Economy.format(Math.round(Math.abs(pl)));
			g.text(font, v, px + w - font.width(v), y + i * 11, pl >= 0 ? C_GREEN : C_RED, false);
		}
	}

	/** Gráfico de linha simples com dica do valor ao passar o mouse. */
	private void drawSeries(GuiGraphicsExtractor g, int mx, int my, float[] values, float current, int x, int y, int w, int h) {
		g.fill(x, y, x + w, y + h, C_PANEL_2);
		if (values.length < 2) {
			Theme.centered(g, font, Lang.tr("Sem histórico"), x + w / 2, y + h / 2 - 4, C_MUTED);
			return;
		}
		float[] v = values.clone();
		v[v.length - 1] = current;
		float min = Float.MAX_VALUE;
		float max = -Float.MAX_VALUE;
		for (float f : v) {
			min = Math.min(min, f);
			max = Math.max(max, f);
		}
		float pad = Math.max((max - min) * 0.1f, max * 0.01f);
		min -= pad;
		max += pad;
		float range = Math.max(max - min, 1e-6f);
		boolean up = v[v.length - 1] >= v[0];
		int line = up ? C_GREEN : C_RED;
		int area = (line & 0x00FFFFFF) | 0x30000000;
		int prevY = -1;
		for (int px = 0; px < w - 2; px++) {
			double t = (double) px / (w - 3) * (v.length - 1);
			int i = (int) Math.floor(t);
			double frac = t - i;
			double val = i + 1 < v.length ? v[i] * (1 - frac) + v[i + 1] * frac : v[i];
			int py = y + h - 2 - (int) Math.round((val - min) / range * (h - 4));
			int sx = x + 1 + px;
			g.fill(sx, py, sx + 1, y + h - 1, area);
			int a = prevY < 0 ? py : Math.min(prevY, py);
			int b = prevY < 0 ? py : Math.max(prevY, py);
			g.fill(sx, a, sx + 1, b + 1, line);
			prevY = py;
		}
		if (mx >= x && mx < x + w && my >= y && my < y + h) {
			int idx = Math.clamp((int) Math.round((double) (mx - x) / (w - 1) * (v.length - 1)), 0, v.length - 1);
			int hoursAgo = v.length - 1 - idx;
			g.fill(mx, y, mx + 1, y + h, alpha(C_TEXT, 0x60));
			g.setTooltipForNextFrame(font, Component.literal(Economy.formatPrice(v[idx])
					+ (hoursAgo == 0 ? Lang.tr(" (agora)") : Lang.tr(" (há ") + hoursAgo + Lang.tr("h)"))), mx, my);
		}
	}

	private static List<Component> enchantNames(ItemStack stack) {
		ItemEnchantments enchantments = stack.getOrDefault(EnchantmentHelper.getComponentType(stack), ItemEnchantments.EMPTY);
		List<Component> names = new ArrayList<>();
		for (var entry : enchantments.entrySet()) {
			names.add(Enchantment.getFullname(entry.getKey(), entry.getIntValue()));
		}
		return names;
	}

	private void drawFooter(GuiGraphicsExtractor g) {
		int y = top + H - 20;
		g.fill(left + 8, y, left + W - 8, y + 14, C_PANEL);
		int textY = y + 3;
		int maxW = W - 24;

		if (!status.isEmpty() && System.currentTimeMillis() - statusTime < 6000) {
			int color = statusKind == 1 ? C_GREEN : C_RED;
			com.cmsj.client.ScrollText.draw(g, font, status, maxW, left + 12, textY, color, false);
			return;
		}

		// Letreiro: alterna entre as notícias e o resumo do mercado.
		List<MarketPayloads.EventRow> events = data.events();
		int slot = (int) ((System.currentTimeMillis() / 5000) % (events.size() + 1));
		if (slot < events.size()) {
			MarketPayloads.EventRow event = events.get(slot);
			String text = Lang.tr("NOTÍCIA » ") + event.title() + ": " + event.description() + " (" + event.hoursLeft() + Lang.tr("h)");
			com.cmsj.client.ScrollText.draw(g, font, text, maxW, left + 12, textY, event.priceUp() ? C_GREEN : C_RED, false);
			return;
		}

		ItemRow best = null;
		ItemRow worst = null;
		for (ItemRow row : data.items()) {
			if (mode == Mode.BUY && !row.forSale()) {
				continue; // na compra, só o que dá para comprar agora
			}
			if (best == null || change24(row) > change24(best)) {
				best = row;
			}
			if (worst == null || change24(row) < change24(worst)) {
				worst = row;
			}
		}
		if (best == null) {
			return;
		}
		String up = Lang.tr("▲ Maior alta: ") + name(best) + " " + percent(change24(best), true);
		String down = Lang.tr("▼ Maior queda: ") + name(worst) + " " + percent(change24(worst), true);
		com.cmsj.client.ScrollText.draw(g, font, up, maxW / 2 - 4, left + 12, textY, C_GREEN, false);
		com.cmsj.client.ScrollText.draw(g, font, down, maxW / 2 - 4, left + 12 + maxW / 2, textY, C_RED, false);
	}

	// ---------------------------------------------------------------- componentes

	private void smallButton(GuiGraphicsExtractor g, int mx, int my, int x, int y, int w, String label, boolean enabled, Runnable action) {
		boolean hover = enabled && mx >= x && mx < x + w && my >= y && my < y + 14;
		g.fill(x, y, x + w, y + 14, hover ? C_HOVER : C_PANEL_2);
		g.outline(x, y, w, 14, hover ? C_MUTED : C_BORDER);
		Theme.centered(g, font, label, x + w / 2, y + 3, enabled ? C_TEXT : C_DISABLED);
		if (enabled) {
			building.add(new Hotspot(x, y, w, 14, action));
		}
	}

	private void bigButton(GuiGraphicsExtractor g, int mx, int my, int x, int y, int w, String label,
			boolean enabled, int accent, Runnable action) {
		boolean hover = enabled && mx >= x && mx < x + w && my >= y && my < y + 16;
		int bg = !enabled ? C_PANEL_2 : shade(accent, hover ? 0.62 : 0.42);
		g.fill(x, y, x + w, y + 16, bg);
		if (enabled) {
			g.fill(x, y + 15, x + w, y + 16, accent);
		}
		Theme.centered(g, font, label, x + w / 2, y + 4, enabled ? C_BUTTON_TEXT : C_DISABLED);
		if (enabled) {
			building.add(new Hotspot(x, y, w, 16, action));
		}
	}


	/** Rendimento diário de dividendos, com duas casas (ex.: 0,25%). */
	private static String yieldText(double fraction) {
		NumberFormat nf = NumberFormat.getNumberInstance(Lang.en() ? Locale.US : PT_BR);
		nf.setMinimumFractionDigits(2);
		nf.setMaximumFractionDigits(2);
		return nf.format(fraction * 100) + "%";
	}

	/** Taxa configurável, com até duas casas (ex.: 90%, 0,25%). */
	private static String rate(double fraction) {
		NumberFormat nf = NumberFormat.getNumberInstance(Lang.en() ? Locale.US : PT_BR);
		nf.setMaximumFractionDigits(2);
		return nf.format(fraction * 100) + "%";
	}

	private static String percent(double fraction, boolean signed) {
		NumberFormat nf = NumberFormat.getNumberInstance(PT_BR);
		nf.setMinimumFractionDigits(1);
		nf.setMaximumFractionDigits(1);
		String text = nf.format(fraction * 100) + "%";
		return signed && fraction >= 0 ? "+" + text : text;
	}

	private static String compactCount(int count) {
		if (count >= 10000) {
			return count / 1000 + "k";
		}
		if (count >= 1000) {
			return String.format(PT_BR, "%.1fk", count / 1000.0);
		}
		return String.valueOf(count);
	}

	// ---------------------------------------------------------------- entrada

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		List<Hotspot> current = hotspots;
		if ((search.isVisible() && search.isMouseOver(event.x(), event.y()))
				|| (amountBox.isVisible() && amountBox.isMouseOver(event.x(), event.y()))
				|| (friendBox.isVisible() && friendBox.isMouseOver(event.x(), event.y()))
				|| (offerSalaryBox.isVisible() && offerSalaryBox.isMouseOver(event.x(), event.y()))
				|| (offerPenaltyBox.isVisible() && offerPenaltyBox.isMouseOver(event.x(), event.y()))
				|| (welcomeBox.isVisible() && welcomeBox.isMouseOver(event.x(), event.y()))
				|| (firmNameBox.isVisible() && firmNameBox.isMouseOver(event.x(), event.y()))) {
			return super.mouseClicked(event, doubleClick);
		}
		if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) {
			return false;
		}
		search.setFocused(false);
		amountBox.setFocused(false);
		friendBox.setFocused(false);
		firmNameBox.setFocused(false);
		offerSalaryBox.setFocused(false);
		offerPenaltyBox.setFocused(false);
		welcomeBox.setFocused(false);
		setFocused(null);
		for (int i = current.size() - 1; i >= 0; i--) {
			Hotspot hotspot = current.get(i);
			if (hotspot.contains(event.x(), event.y())) {
				if (minecraft != null) {
					minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK));
				}
				hotspot.action().run();
				return true;
			}
		}
		return false;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		int detailX = left + W - 8 - DETAIL_W;
		if (mode.isMarket() && mouseX >= detailX && selectedId != null) {
			// Rolar sobre o painel ajusta a quantidade.
			int step = scrollY > 0 ? 1 : -1;
			quantity = Math.clamp(quantity + step, 1, maxQuantity(row(selectedId)));
			return true;
		}
		if (mode == Mode.LAND_UPGRADES) {
			estateScroll -= (int) Math.signum(scrollY);
			return true;
		}
		if (mode == Mode.LAND_TRAVEL) {
			travelScroll -= (int) Math.signum(scrollY);
			return true;
		}
		if (mode == Mode.LAND_MINE) {
			landScroll -= (int) Math.signum(scrollY);
			return true;
		}
		if (mode == Mode.SHOPS) {
			shopScroll -= (int) Math.signum(scrollY);
			return true;
		}
		if (mode == Mode.COMPANY) {
			firmScroll -= (int) Math.signum(scrollY);
			return true;
		}
		if (mode == Mode.TRANSFER) {
			transferScroll -= (int) Math.signum(scrollY);
			return true;
		}
		if (mode == Mode.STOCKS) {
			if (mouseX >= left + 8 + STOCK_LIST_W && selectedCompany >= 0) {
				stockQty = Math.clamp(stockQty + (scrollY > 0 ? 1 : -1), 1, Math.max(1, maxStockQty()));
			} else {
				stockScroll -= (int) Math.signum(scrollY);
			}
			return true;
		}
		if (mode == Mode.CAREER) {
			careerScroll = Math.clamp(careerScroll - (int) Math.signum(scrollY), 0,
					Math.max(0, CareerLevels.REWARDS.size() - CAREER_ROWS));
			return true;
		}
		scrollRow -= (int) Math.signum(scrollY);
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		// "E" (inventário) também fecha, como em outras telas do jogo, se não estiver digitando.
		if (friendBox.isFocused() && (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER)) {
			if (mode == Mode.COMPANY) {
				firmInvite();
			} else {
				addFriend();
			}
			return true;
		}
		if (welcomeBox.isFocused() && (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER)) {
			saveWelcome();
			return true;
		}
		if (!search.isFocused() && !welcomeBox.isFocused() && !amountBox.isFocused() && !friendBox.isFocused() && !firmNameBox.isFocused()
				&& !offerSalaryBox.isFocused() && !offerPenaltyBox.isFocused() && minecraft != null
				&& minecraft.options.keyInventory.matches(event)) {
			onClose();
			return true;
		}
		return super.keyPressed(event);
	}
}
