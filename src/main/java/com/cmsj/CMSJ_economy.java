package com.cmsj;

import com.cmsj.bank.BankEngine;
import com.cmsj.block.ModBlocks;
import com.cmsj.market.AuctionEngine;
import com.cmsj.career.CareerEngine;
import com.cmsj.command.EconomyCommands;
import com.cmsj.contract.ContractEngine;
import com.cmsj.economy.Economy;
import com.cmsj.market.MarketCatalog;
import com.cmsj.market.MarketEngine;
import com.cmsj.network.MarketNetworking;
import com.cmsj.network.MarketPayloads;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class CMSJ_economy implements ModInitializer {
	public static final String MOD_ID = "cmsj_economy";

	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		ModBlocks.register();
		com.cmsj.career.ShopGuard.register();
		com.cmsj.land.LandGuard.register(); // depois do ShopGuard: lojas em terreno alheio continuam abrindo
		com.cmsj.network.ShopPayloads.register();
		com.cmsj.career.ShopService.register();
		com.cmsj.news.NewsEngine.register();
		com.cmsj.tax.TaxEngine.register();
		MarketPayloads.register();
		com.cmsj.data.SettingsSync.register();
		// Datapacks: catálogo do mercado e settings.json (relidos a cada /reload).
		ResourceLoader.get(PackType.SERVER_DATA).registerReloadListener(com.cmsj.data.CatalogLoader.ID,
				new com.cmsj.data.CatalogLoader());
		ResourceLoader.get(PackType.SERVER_DATA).registerReloadListener(com.cmsj.data.SeasonalEvents.ID,
				new com.cmsj.data.SeasonalEvents());
		ResourceLoader.get(PackType.SERVER_DATA).registerReloadListener(com.cmsj.data.EconomySettings.ID,
				new com.cmsj.data.EconomySettings.Loader());
		MarketNetworking.registerServer();

		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
				EconomyCommands.register(dispatcher));

		ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, success) -> {
			if (success) {
				MarketCatalog.load(); // as tags só ficam prontas depois do reload, por isso o catálogo é montado aqui
				MarketEngine.onCatalogReload(server);
				com.cmsj.land.LandEngine.clearCache();
				com.cmsj.data.SettingsSync.sendAll(server);
				LOGGER.info("Mercado recarregado: {} itens negociáveis.", MarketCatalog.all().size());
			}
		});
		ServerLifecycleEvents.SERVER_STARTING.register(server -> {
			MarketCatalog.load();
			MarketEngine.resetClock();
			ContractEngine.onServerStarting();
			LOGGER.info("Mercado: {} itens negociáveis.", MarketCatalog.all().size());
		});
		ServerTickEvents.END_SERVER_TICK.register(MarketEngine::tick);
		MarketEngine.HOURLY_LISTENERS.add(server -> ContractEngine.hourly(server, MarketNetworking::syncHud));
		MarketEngine.HOURLY_LISTENERS.add(CareerEngine::hourly);
		MarketEngine.HOURLY_LISTENERS.add(BankEngine::hourly);
		MarketEngine.HOURLY_LISTENERS.add(AuctionEngine::hourly);
		MarketEngine.HOURLY_LISTENERS.add(com.cmsj.land.LandEngine::hourly);
		MarketEngine.HOURLY_LISTENERS.add(com.cmsj.firm.FirmEngine::hourly);
		MarketEngine.HOURLY_LISTENERS.add(com.cmsj.tax.TaxEngine::hourly);

		// Morrer com dinheiro no bolso: perde 90%.
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer player) {
				BankEngine.onDeath(player);
			}
		});

		// Dá o saldo inicial na primeira vez que o jogador entra.
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			com.cmsj.data.SettingsSync.send(handler.getPlayer());
			Economy.ensureAccount(server, handler.getPlayer().getUUID());
			MarketNetworking.syncHud(handler.getPlayer()); // mostra os contratos ativos no HUD
			CareerEngine.onJoin(handler.getPlayer());
			AuctionEngine.onJoin(handler.getPlayer());
			com.cmsj.news.NewsEngine.onJoin(handler.getPlayer());
			Advancements.grant(handler.getPlayer(), "root");
		});

		LOGGER.info("CMSJ Economy carregado.");
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}
}
