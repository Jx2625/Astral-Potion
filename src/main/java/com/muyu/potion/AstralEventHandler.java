package com.muyu.potion;

import com.mojang.logging.LogUtils;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.slf4j.Logger;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * 星灵药水全局事件处理器
 *
 * 1. 穿墙：灵息期间把玩家的 noPhysics 打开（本地移动状态，客户端/服务端都要设置）。
 * 2. 飞行：灵息期间持续保证 mayfly = true 且 flying = true。
 *
 * 【为什么是"持续保证"而不是一次设置】
 * 1.20.1 上服务端能力包同步不稳定：实测只设一次时，客户端经常拿不到/被能力包覆盖，
 * 导致喝药后不飞、重进存档反而飞（重进时 abilities 从玩家 NBT 里读出来的）。
 * 每 tick 检查并补齐即可自愈，代价只是 !mayfly/!flying 时各发一个能力包。
 *
 * 【两端都写】
 * 客户端侧写入保证单机/联机下飞行立即可用，并让客户端处于 mayfly=true + flying=true
 * 的合法状态（mayfly=false + flying=true 正是之前 YSM 闪烁的根因）；
 * 服务端侧写入让服务端认可飞行并同步给其他玩家。两侧值一致，不会互相覆盖。
 */
public class AstralEventHandler {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** 本模组授予飞行权（分客户端/服务端记录；单机两者在同一 JVM 共享静态字段，必须分开存）。 */
    private static final Set<UUID> GRANTED_CLIENT = new HashSet<>();
    private static final Set<UUID> GRANTED_SERVER = new HashSet<>();

    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }

        // 旁观者的穿墙是原版在 Player#tick 里用 noPhysics = isSpectator() 维护的，不要动
        if (player.isSpectator()) {
            return;
        }

        final boolean clientSide = player.level().isClientSide;
        final boolean hasAnimus = player.hasEffect(AnimusEffect.ANIMUS.get());

        if (hasAnimus) {
            // 穿墙：本地移动状态，客户端和服务端都要设置
            player.noPhysics = true;
            ensureFlight(player, clientSide);
        } else {
            // 不再主动清 noPhysics：原版 Player#tick 每 tick 都会 noPhysics = isSpectator()，
            // 灵息结束会由原版自动复位；自己清会误伤旁观者/其他模组的 noclip。
            revokeFlight(player, clientSide);
        }
    }

    private static void ensureFlight(Player player, boolean clientSide) {
        final UUID id = player.getUUID();
        final Set<UUID> granted = clientSide ? GRANTED_CLIENT : GRANTED_SERVER;
        final Abilities abilities = player.getAbilities();

        boolean changed = false;
        if (!abilities.mayfly) {
            granted.add(id);
            abilities.mayfly = true;
            changed = true;
        }
        if (!abilities.flying) {
            granted.add(id);
            abilities.flying = true;
            changed = true;
        }

        if (changed) {
            player.onUpdateAbilities();
            LOGGER.info("[Astral Potion] {} flight enforced (mayfly={}, flying={}) for {}",
                    clientSide ? "client" : "server", abilities.mayfly, abilities.flying, player.getName().getString());
        }
    }

    private static void revokeFlight(Player player, boolean clientSide) {
        final UUID id = player.getUUID();
        final Set<UUID> granted = clientSide ? GRANTED_CLIENT : GRANTED_SERVER;

        if (!granted.remove(id)) {
            return;
        }

        // 创造/旁观的飞行权限不是我们给的，不能收回
        if (player.isCreative() || player.isSpectator()) {
            return;
        }

        final Abilities abilities = player.getAbilities();
        if (abilities.mayfly || abilities.flying) {
            abilities.mayfly = false;
            abilities.flying = false;
            player.onUpdateAbilities();
            LOGGER.info("[Astral Potion] {} revoked flight for {}", clientSide ? "client" : "server", player.getName().getString());
        }
    }
}
