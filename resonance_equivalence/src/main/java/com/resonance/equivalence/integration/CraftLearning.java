package com.resonance.equivalence.integration;

import com.huanghuang.rsintegration.api.IntegrationResourceKey;
import com.huanghuang.rsintegration.api.execution.RecursiveCraftSucceededEvent;
import com.resonance.equivalence.EmcQuotes;
import com.resonance.equivalence.ProjectEBridge;
import com.resonance.equivalence.REConfig;
import com.resonance.equivalence.ResonanceEquivalence;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import moze_intel.projecte.api.ItemInfo;
import moze_intel.projecte.api.capabilities.IKnowledgeProvider;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * 合成链自动学习。
 *
 * <p>接缝：{@code com.huanghuang.rsintegration.api.execution.RecursiveCraftSucceededEvent}
 * （发布点 {@code crafting/AsyncCraftChain.java:3927}），携带
 * {@code Map<IntegrationResourceKey, Long> producedItems}——本次递归合成中
 * **所有产出（含中间产物）**。把其中有 ProjectE 定价的项加进玩家知识，
 * 下次同样的需求就能被 EMC 直接覆盖，递归深度自然塌缩。
 *
 * <p>这也是"优先使用 EMC 防止递归"的实际实现方式：上游
 * {@code CraftingResolver.java:1419-1428} 的取料判定里，扩展来源（EMC）已经算进
 * {@code countMatching}，只要"能整项覆盖就直接取、不递归"；唯一的拦路虎是
 * "没学过 → 没报价"。学习一次，后续就不再递归。
 */
public final class CraftLearning {

    private CraftLearning() {
    }

    @SubscribeEvent
    public static void onRecursiveCraftSucceeded(RecursiveCraftSucceededEvent event) {
        if (!REConfig.autoLearnProducts() || !REConfig.enabled()) {
            return;
        }
        ServerPlayer player = event.player();
        if (player == null) {
            return;
        }
        IKnowledgeProvider knowledge = ProjectEBridge.knowledge(player);
        if (knowledge == null) {
            return;
        }

        int learned = 0;
        List<String> sample = new ArrayList<>();
        Map<IntegrationResourceKey, Long> produced = event.producedItems();
        for (IntegrationResourceKey key : produced.keySet()) {
            if (key == null || key.kind() != IntegrationResourceKey.ResourceKind.ITEM || key.id() == null) {
                continue;
            }
            Item item = BuiltInRegistries.ITEM.get(key.id());
            if (item == null) {
                continue;
            }
            ItemStack stack = new ItemStack(item);
            CompoundTag identity = key.identity();
            if (identity != null && !identity.isEmpty()) {
                stack.setTag(identity);
            }
            if (stack.isEmpty()) {
                continue;
            }
            ItemInfo info = ItemInfo.fromStack(stack);
            if (knowledge.hasKnowledge(info)) {
                continue;
            }
            if (ProjectEBridge.baseValue(info) <= 0L) {
                continue;
            }
            boolean added;
            try {
                added = knowledge.addKnowledge(info);
            } catch (RuntimeException | LinkageError e) {
                ResonanceEquivalence.LOG.warn("[共振等价] 自动学习失败 {}", key.id(), e);
                continue;
            }
            if (added) {
                learned++;
                if (sample.size() < 5) {
                    sample.add(key.id().toString());
                }
            }
        }

        if (learned <= 0) {
            return;
        }
        knowledge.sync(player);
        EmcQuotes.invalidate(player.getUUID());
        ResonanceEquivalence.LOG.info("[共振等价] 合成链自动学习 {} 项（任务 {}，样例 {}）",
                learned, event.taskId(), sample);
        if (REConfig.autoLearnNotify()) {
            player.sendSystemMessage(Component.literal(
                    "§b[共振等价]§7 本次合成自动学习 §e" + learned + "§7 项物品，之后可直接用 EMC 补料"));
        }
    }
}
