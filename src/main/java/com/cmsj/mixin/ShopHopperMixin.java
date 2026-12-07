package com.cmsj.mixin;

import com.cmsj.career.ShopGuard;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.Hopper;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Funis e carrinhos com funil não puxam itens de baús-loja (colocar itens neles continua valendo). */
@Mixin(HopperBlockEntity.class)
public abstract class ShopHopperMixin {
	@Inject(method = "getSourceContainer", at = @At("RETURN"), cancellable = true)
	private static void cmsj$lockShops(Level level, Hopper hopper, BlockPos pos, BlockState state,
			CallbackInfoReturnable<Container> cir) {
		if (cir.getReturnValue() != null && level instanceof ServerLevel serverLevel
				&& ShopGuard.isShopBlock(serverLevel, pos)) {
			cir.setReturnValue(null);
		}
	}
}
