package com.cmsj.mixin;

import com.cmsj.career.CareerData;
import com.cmsj.career.ShopGuard;
import com.cmsj.career.ShopRules;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Funis só colocam numa loja itens do tipo dela. */
@Mixin(HopperBlockEntity.class)
public abstract class ShopHopperFilterMixin {
	/** Loja que está recebendo do funil agora (o servidor move itens numa thread só). */
	@Unique
	private static CareerData.Shop cmsj$target;

	@Inject(method = "ejectItems", at = @At("HEAD"))
	private static void cmsj$begin(Level level, BlockPos pos, HopperBlockEntity hopper, CallbackInfoReturnable<Boolean> cir) {
		ShopGuard.Found found = level instanceof ServerLevel server && hopper.getBlockState().hasProperty(HopperBlock.FACING)
				? ShopGuard.find(server, pos.relative(hopper.getBlockState().getValue(HopperBlock.FACING))) : null;
		cmsj$target = found == null ? null : found.shop();
	}

	@Inject(method = "ejectItems", at = @At("RETURN"))
	private static void cmsj$end(Level level, BlockPos pos, HopperBlockEntity hopper, CallbackInfoReturnable<Boolean> cir) {
		cmsj$target = null;
	}

	@Inject(method = "canPlaceItemInContainer", at = @At("HEAD"), cancellable = true)
	private static void cmsj$filter(Container container, ItemStack stack, int slot, Direction side,
			CallbackInfoReturnable<Boolean> cir) {
		if (cmsj$target != null && !ShopRules.accepts(cmsj$target, stack)) {
			cir.setReturnValue(false);
		}
	}
}
