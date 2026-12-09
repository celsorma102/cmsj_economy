package com.cmsj.block;

import com.cmsj.CMSJ_economy;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

/** Blocos do mod. */
public final class ModBlocks {
	private static final ResourceKey<Block> CAIXA_KEY = ResourceKey.create(Registries.BLOCK, CMSJ_economy.id("caixa"));
	private static final ResourceKey<Item> CAIXA_ITEM_KEY = ResourceKey.create(Registries.ITEM, CMSJ_economy.id("caixa"));

	public static final Block CAIXA = Registry.register(BuiltInRegistries.BLOCK, CAIXA_KEY,
			new CaixaBlock(BlockBehaviour.Properties.of().setId(CAIXA_KEY).mapColor(MapColor.METAL)
					.strength(3.5f, 6.0f).requiresCorrectToolForDrops().sound(BlockSoundSets.METAL).noOcclusion()));

	public static final Item CAIXA_ITEM = Registry.register(BuiltInRegistries.ITEM, CAIXA_ITEM_KEY,
			new BlockItem(CAIXA, new Item.Properties().setId(CAIXA_ITEM_KEY).useBlockDescriptionPrefix()));

	private ModBlocks() {
	}

	public static void register() {
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(output -> output.accept(CAIXA_ITEM));
	}
}
