package com.cmsj.career;

import com.cmsj.market.MarketCategory;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.function.Predicate;

/** Menu do baú-loja: como o de um baú, mas os espaços só recebem itens do tipo da loja. */
public class ShopMenu extends ChestMenu {
	/** Só no cliente: tipo da loja aberta (vem no painel, logo antes do menu), ou null. */
	public static volatile MarketCategory clientCategory;

	private final Predicate<ItemStack> accepts;
	/** No servidor: loja (e dono dela) cujo movimento é registrado; null no cliente. */
	private CareerData.Shop shop;
	private java.util.UUID owner;

	public ShopMenu(MenuType<?> type, int id, Inventory inventory, Container container, int rows, Predicate<ItemStack> accepts) {
		super(type, id, inventory, container, rows);
		this.accepts = accepts;
	}

	ShopMenu track(ShopGuard.Found found) {
		this.shop = found.shop();
		this.owner = found.owner();
		return this;
	}

	@Override
	public void clicked(int slot, int button, net.minecraft.world.inventory.ContainerInput input, net.minecraft.world.entity.player.Player player) {
		if (shop == null || shop.company < 0 || !(player instanceof net.minecraft.server.level.ServerPlayer serverPlayer)) {
			super.clicked(slot, button, input, player);
			return;
		}
		var before = ShopWork.count(getContainer());
		super.clicked(slot, button, input, player);
		ShopWork.moved(serverPlayer, owner, shop, before, getContainer());
	}

	public static boolean clientAccepts(ItemStack stack) {
		MarketCategory c = clientCategory;
		return c == null || c == ShopRules.categoryOf(stack);
	}

	@Override
	protected Slot addSlot(Slot slot) {
		if (slot.container instanceof Inventory) {
			return super.addSlot(slot);
		}
		return super.addSlot(new Slot(slot.container, slot.getContainerSlot(), slot.x, slot.y, slot.getSection()) {
			@Override
			public boolean mayPlace(ItemStack stack) {
				return accepts.test(stack) && super.mayPlace(stack);
			}
		});
	}
}
