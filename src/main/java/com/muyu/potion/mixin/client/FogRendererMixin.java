package com.muyu.potion.mixin.client;

import com.muyu.potion.SpectreEffect;
import com.muyu.potion.AnimusEffect;
import com.muyu.config.ClientConfig;
import com.muyu.config.ClientConfig.AstralVisionMode;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FogType;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.LocalCapture;

@Mixin(FogRenderer.class)
public class FogRendererMixin {

    /** 过渡速度：被挡时 4 tick 收缩到位，离开后 20 tick 恢复正常 */
    @Unique
    private static final float spectre$SHRINK_STEP = 0.25F;
    @Unique
    private static final float spectre$GROW_STEP = 0.05F;

    /** 0 = 原版雾效，1 = 被方块遮挡时的目标雾效；按 tick 平滑过渡 */
    @Unique
    private static float spectre$blend = 0.0F;
    @Unique
    private static int spectre$lastEntityId = Integer.MIN_VALUE;
    @Unique
    private static Object spectre$lastLevel = null;
    @Unique
    private static AstralVisionMode spectre$lastMode = null;

    @Inject(
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/systems/RenderSystem;setShaderFogStart(F)V",
                    shift = At.Shift.BEFORE
            ),
            method = "setupFog",
            locals = LocalCapture.CAPTURE_FAILHARD
    )
    private static void spectre$setupFog(
            Camera camera,
            FogRenderer.FogMode fogMode,
            float f,
            boolean bl,
            float g,
            CallbackInfo ci,
            FogType fogType,
            Entity entity,
            FogRenderer.FogData fogData
    ) {
        Entity cameraEntity = camera.getEntity();
        if (!spectre$renderShadowPhase(cameraEntity)) {
            spectre$reset();
            return;
        }

        final LivingEntity livingEntity = (LivingEntity) cameraEntity;
        final AstralVisionMode mode = ClientConfig.ASTRAL_VISION_MODE.get();

        // 切换模式/实体/维度时重置过渡，避免残留上一段状态的雾距
        if (mode != spectre$lastMode
                || livingEntity.getId() != spectre$lastEntityId
                || livingEntity.level() != spectre$lastLevel) {
            spectre$blend = 0.0F;
            spectre$lastMode = mode;
            spectre$lastEntityId = livingEntity.getId();
            spectre$lastLevel = livingEntity.level();
        }

        // SPECTATOR 和 XRAY 模式都完全禁用普通雾（水下/岩浆雾由 fogType 判断保留）
        if (mode == AstralVisionMode.SPECTATOR || mode == AstralVisionMode.XRAY) {
            spectre$blend = 0.0F;
            if (fogType == FogType.NONE) {
                fogData.start = Float.MAX_VALUE;
                fogData.end = Float.MAX_VALUE;
            }
            return;
        }

        boolean lock = spectre$getViewBlockingState(livingEntity) != null;
        spectre$blend = lock
                ? Math.min(1.0F, spectre$blend + spectre$SHRINK_STEP)
                : Math.max(0.0F, spectre$blend - spectre$GROW_STEP);

        if (spectre$blend <= 0.0F) {
            // 完全交还原版雾效
            return;
        }

        // FADE 目标：较宽的雾（8/32）；VANILLA 目标：黑屏 + 雾收缩（9/12）
        final float targetStart;
        final float targetEnd;
        if (mode == AstralVisionMode.FADE) {
            targetStart = 8.0F;
            targetEnd = 32.0F;
        } else {
            targetStart = fogData.mode == FogRenderer.FogMode.FOG_SKY ? 0.0F : 9.0F;
            targetEnd = 12.0F;
        }

        fogData.start = Mth.lerp(spectre$blend, fogData.start, targetStart);
        fogData.end = Mth.lerp(spectre$blend, fogData.end, targetEnd);
    }

    @Unique
    private static void spectre$reset() {
        spectre$blend = 0.0F;
        spectre$lastEntityId = Integer.MIN_VALUE;
        spectre$lastLevel = null;
        spectre$lastMode = null;
    }

    // ===== 辅助方法 =====

    @Unique
    private static boolean spectre$renderShadowPhase(Entity entity) {
        return entity instanceof LivingEntity livingEntity
                && (livingEntity.hasEffect(SpectreEffect.SPECTRE.get())
                || livingEntity.hasEffect(AnimusEffect.ANIMUS.get()));
    }

    @Unique
    @Nullable
    private static BlockState spectre$getViewBlockingState(LivingEntity player) {
        BlockPos.MutableBlockPos mutableBlockPos = new BlockPos.MutableBlockPos();
        for (int i = 0; i < 8; ++i) {
            double d = player.getX() + (double)(((float)((i) % 2) - 0.5f) * player.getBbWidth() * 0.8f);
            double e = player.getEyeY() + (double)(((float)((i >> 1) % 2) - 0.5f) * 0.1f);
            double f = player.getZ() + (double)(((float)((i >> 2) % 2) - 0.5f) * player.getBbWidth() * 0.8f);
            mutableBlockPos.set(d, e, f);
            BlockState blockState = player.level().getBlockState(mutableBlockPos);
            if (blockState.getRenderShape() == RenderShape.INVISIBLE
                    || !blockState.isViewBlocking(player.level(), mutableBlockPos)) {
                continue;
            }
            return blockState;
        }
        return null;
    }
}
