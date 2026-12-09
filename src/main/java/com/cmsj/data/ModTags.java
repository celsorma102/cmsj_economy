package com.cmsj.data;

import com.cmsj.CMSJ_economy;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

/** Tags que datapacks podem mudar (ver {@code data/cmsj_economy/tags/...}). */
public final class ModTags {
	private ModTags() {
	}

	/** Blocos que podem virar loja. Precisam guardar itens (27 slots ou mais). */
	public static final TagKey<Block> SHOP_CONTAINERS = TagKey.create(Registries.BLOCK, CMSJ_economy.id("shop_containers"));
	/** Itens que nunca entram no mercado, mesmo que estejam no catálogo. */
	public static final TagKey<Item> NOT_SELLABLE = TagKey.create(Registries.ITEM, CMSJ_economy.id("not_sellable"));
	/** Pontos de interesse que contam como "vila" no bônus de clientes das lojas. */
	/** Estruturas onde não dá para comprar terreno (vilas, postos pillager...). */
	public static final TagKey<net.minecraft.world.level.levelgen.structure.Structure> LAND_BLOCKED =
			TagKey.create(Registries.STRUCTURE, CMSJ_economy.id("land_blocked"));
	public static final TagKey<PoiType> VILLAGE_POI = TagKey.create(Registries.POINT_OF_INTEREST_TYPE, CMSJ_economy.id("village_poi"));
}
