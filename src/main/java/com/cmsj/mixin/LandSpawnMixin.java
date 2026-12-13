package com.cmsj.mixin;

import com.cmsj.land.LandUpgrades;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.level.chunk.ChunkGenerator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Melhoria "Iluminação": monstros não nascem naturalmente na propriedade. Geradores não passam por aqui. */
@Mixin(NaturalSpawner.class)
public abstract class LandSpawnMixin {
	@Inject(method = "isValidSpawnPostitionForType", at = @At("HEAD"), cancellable = true)
	private static void cmsj$litEstates(ServerLevel level, MobCategory category, StructureManager structures,
			ChunkGenerator generator, MobSpawnSettings.SpawnerData data, BlockPos.MutableBlockPos pos, double distance,
			CallbackInfoReturnable<Boolean> cir) {
		if (category == MobCategory.MONSTER && LandUpgrades.blocksMonsters(level, pos)) {
			cir.setReturnValue(false);
		}
	}
}
