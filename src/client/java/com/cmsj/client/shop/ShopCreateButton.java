package com.cmsj.client.shop;

import com.cmsj.Lang;
import com.cmsj.network.ShopPayloads;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.network.chat.Component;

/**
 * Botão "Transformar em loja" na tela de um baú ou barril comum. O servidor avisa
 * ({@link ShopPayloads.Candidate}) logo antes de abrir um baú que pode virar loja.
 */
public final class ShopCreateButton {
	/** O aviso vale só para a tela que abrir logo em seguida. */
	private static final long MAX_AGE_MS = 3000;

	private static ShopPayloads.Candidate candidate;
	private static long receivedAt;

	private ShopCreateButton() {
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(ShopPayloads.Candidate.TYPE, (payload, context) -> {
			candidate = payload;
			receivedAt = System.currentTimeMillis();
		});
		ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
			if (!(screen instanceof ContainerScreen chest) || candidate == null
					|| System.currentTimeMillis() - receivedAt > MAX_AGE_MS) {
				return;
			}
			ShopPayloads.Candidate c = candidate;
			int rows = chest.getMenu().getRowCount();
			int imageHeight = 114 + rows * 18;
			int left = (width - 176) / 2;
			int top = (height - imageHeight) / 2;
			boolean locked = c.max() == 0;
			boolean full = !locked && c.used() >= c.max();
			String label = Lang.t("Transformar em loja", "Turn into shop") + (locked ? "" : " " + c.used() + "/" + c.max());
			int w = Screens.getFont(screen).width(label) + 12;
			Button button = Button.builder(Component.literal(label), b -> {
						// Fecha o baú (avisando o servidor) e pergunta o tipo de mercadoria.
						if (client.player != null) {
							client.player.closeContainer();
						}
						client.gui.setScreen(new ShopTypeScreen(c));
					})
					.bounds(left + 176 - w, Math.max(2, top - 22), w, 20)
					.tooltip(Tooltip.create(Component.literal(locked
							? Lang.t("Lojas liberam no nível 4 da carreira.", "Shops unlock at career level 4.")
							: full ? Lang.t("Limite de lojas atingido. Sem empresa são até 3; uma empresa tem vagas a mais, conforme o nível dela.",
									"Shop limit reached. Without a company you can have up to 3; a company adds more, based on its level.")
							: Lang.t("A cada hora, clientes compram deste baú pelo preço justo + sua margem. "
											+ "Para fechar a loja depois, abra o baú e use \"Fechar loja\".",
									"Every hour customers buy from this chest at the fair price + your margin. "
											+ "To close the shop later, open the chest and use \"Close shop\"."))))
					.build();
			button.active = !locked && !full;
			Screens.getWidgets(screen).add(button);
		});
	}
}
