package com.cmsj.client;

import com.cmsj.CMSJ_economy;
import com.cmsj.client.market.ContractHudOverlay;
import com.cmsj.client.market.MarketScreen;
import com.cmsj.network.MarketPayloads;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

public class CMSJ_economyClient implements ClientModInitializer {
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(CMSJ_economy.id("main"));

	private static KeyMapping openMarket;

	@Override
	public void onInitializeClient() {
		// Textos da tela seguem o idioma escolhido no jogo (pt_* = português, o resto = inglês).
		com.cmsj.Lang.clientEnglish = () -> com.cmsj.Lang.isEnglish(
				Minecraft.getInstance().getLanguageManager().getSelected());

		Theme.load();

		openMarket = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.cmsj_economy.market", InputConstants.KEY_M, CATEGORY));

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (openMarket.consumeClick()) {
				if (client.player != null && client.gui.screen() == null) {
					ClientPlayNetworking.send(new MarketPayloads.RequestMarket(true));
				}
			}
		});

		net.fabricmc.fabric.api.client.rendering.v1.ClientTooltipComponentCallback.EVENT.register(component ->
				component instanceof com.cmsj.client.market.PriceChartTooltip chart
						? new com.cmsj.client.market.PriceChartTooltip.Client(chart) : null);

		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, CMSJ_economy.id("contracts"),
				ContractHudOverlay::extract);
		ClientPlayNetworking.registerGlobalReceiver(com.cmsj.data.SettingsSync.TYPE, (payload, context) -> payload.apply());
		ClientPlayNetworking.registerGlobalReceiver(MarketPayloads.ContractHud.TYPE, (payload, context) ->
				ContractHudOverlay.update(payload.active()));

		// Jornal do dia.
		ClientPlayNetworking.registerGlobalReceiver(com.cmsj.news.NewsPayloads.View.TYPE, (payload, context) ->
				com.cmsj.client.news.NewsScreen.receive(payload));

		// Telas do baú-loja.
		com.cmsj.client.shop.ShopCreateButton.register();
		registerShopScreen(com.cmsj.career.ShopService.SHOP_3);
		registerShopScreen(com.cmsj.career.ShopService.SHOP_6);
		ClientPlayNetworking.registerGlobalReceiver(com.cmsj.network.ShopPayloads.Panel.TYPE, (payload, context) ->
				com.cmsj.client.shop.ShopOwnerScreen.onPanel(payload));
		ClientPlayNetworking.registerGlobalReceiver(com.cmsj.network.ShopPayloads.BuyView.TYPE, (payload, context) ->
				com.cmsj.client.shop.ShopBuyScreen.receive(payload));

		ClientPlayNetworking.registerGlobalReceiver(MarketPayloads.Snapshot.TYPE, (payload, context) -> {
			ContractHudOverlay.update(payload.contracts().active());
			// Alíquotas e correção monetária de hoje, para os preços da tela.
			com.cmsj.tax.TaxState.apply(payload.tax().pressure(), payload.tax().priceIndex());
			Minecraft client = context.client();
			if (client.gui.screen() instanceof MarketScreen screen) {
				screen.onSnapshot(payload);
			} else if (client.gui.screen() instanceof PersonalizeScreen screen) {
				screen.parent.onSnapshot(payload);
			} else if (payload.open()) {
				client.gui.setScreen(new MarketScreen(payload));
			}
		});
	}

	/** Desde o 26.4 as telas de menu ficam num registro do cliente (BuiltInClientRegistries.MENU_SCREEN). */
	private static void registerShopScreen(net.minecraft.world.inventory.MenuType<net.minecraft.world.inventory.ChestMenu> type) {
		net.minecraft.client.gui.screens.MenuScreens.ScreenConstructor<net.minecraft.world.inventory.ChestMenu,
				com.cmsj.client.shop.ShopOwnerScreen> ctor = (menu, inventory, title) -> {
			// O lambda captura `type` de propósito: o registro recusa a mesma instância em duas chaves.
			assert menu.getType() == type;
			return new com.cmsj.client.shop.ShopOwnerScreen(menu, inventory, title);
		};
		net.minecraft.core.Registry.register(net.minecraft.client.core.registries.BuiltInClientRegistries.MENU_SCREEN,
				net.minecraft.core.registries.BuiltInRegistries.MENU.getKey(type), ctor);
	}
}
