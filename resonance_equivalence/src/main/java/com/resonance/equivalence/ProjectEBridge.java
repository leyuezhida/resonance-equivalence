package com.resonance.equivalence;

import java.util.UUID;
import moze_intel.projecte.api.capabilities.IKnowledgeProvider;
import moze_intel.projecte.api.capabilities.PECapabilities;
import moze_intel.projecte.api.ItemInfo;
import moze_intel.projecte.api.proxy.IEMCProxy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * ProjectE 侧的唯一访问层。
 *
 * <p>参考代码出处：
 * <ul>
 *   <li>{@code moze_intel.projecte.api.capabilities.PECapabilities#KNOWLEDGE_CAPABILITY}</li>
 *   <li>{@code moze_intel.projecte.api.capabilities.IKnowledgeProvider#getEmc()/setEmc(BigInteger)/hasKnowledge(ItemInfo)/syncEmc(ServerPlayer)}</li>
 *   <li>{@code moze_intel.projecte.api.proxy.IEMCProxy#getValue(ItemInfo)}</li>
 * </ul>
 */
public final class ProjectEBridge {

    private static final long MAX_COST = Long.MAX_VALUE / 1024L;

    private ProjectEBridge() {
    }

    public static IKnowledgeProvider knowledge(Player player) {
        if (player == null) {
            return null;
        }
        return player.getCapability(PECapabilities.KNOWLEDGE_CAPABILITY).resolve().orElse(null);
    }

    public static boolean isLearned(IKnowledgeProvider knowledge, ItemInfo info) {
        if (knowledge == null || info == null) {
            return false;
        }
        return knowledge.hasKnowledge(info);
    }

    /** ProjectE 原始 EMC 值；未定价物品返回 0。 */
    public static long baseValue(ItemInfo info) {
        if (info == null) {
            return 0L;
        }
        try {
            long value = IEMCProxy.INSTANCE.getValue(info);
            return value <= 0L ? 0L : value;
        } catch (RuntimeException | LinkageError e) {
            return 0L;
        }
    }

    public static long baseValue(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return 0L;
        }
        return baseValue(ItemInfo.fromStack(stack));
    }

    /** 单件折价（已应用倍率，向上取整，最小 1）。 */
    public static long unitCost(ItemInfo info) {
        long value = baseValue(info);
        if (value <= 0L) {
            return 0L;
        }
        double multiplier = REConfig.priceMultiplier();
        if (multiplier <= 1.0D + 1.0E-9D) {
            return value;
        }
        double scaled = Math.ceil(value * multiplier);
        if (scaled >= (double) MAX_COST) {
            return MAX_COST;
        }
        long cost = (long) scaled;
        return Math.max(1L, cost);
    }

    public static long unitCost(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return 0L;
        }
        return unitCost(ItemInfo.fromStack(stack));
    }

    /** 判断该玩家是否能被本模组接管（ProjectE 能力存在即可）。 */
    public static boolean available(Player player) {
        return knowledge(player) != null;
    }

    public static void dropCache(UUID playerId) {
        EmcQuotes.invalidate(playerId);
    }
}
