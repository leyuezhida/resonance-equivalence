package com.resonance.equivalence.integration;

import com.huanghuang.rsintegration.api.IntegrationResourceKey;
import com.huanghuang.rsintegration.api.RSIPlanExtensions;
import com.resonance.equivalence.ProjectEBridge;
import com.resonance.equivalence.REConfig;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * 合成计划预览里的 EMC 汇总行。
 *
 * <p>数据来源是 {@code RSIPlanExtensions.Context#sourceAllocations()}——只有真正由本来源
 * 供给的材料才会出现在里面，因此汇总不会出现"报价了但没用到"的偏差。
 */
public final class EmcPlanSummary implements RSIPlanExtensions.Provider {

    private static final long SATURATION = Long.MAX_VALUE / 4L;

    @Override
    public void onPlan(RSIPlanExtensions.Context context, Consumer<RSIPlanExtensions.Decoration> sink) {
        if (!REConfig.enabled() || !REConfig.showPlanSummary()) {
            return;
        }
        long total = 0L;
        int kinds = 0;
        long gapTotal = 0L;
        int gapKinds = 0;
        Map<IntegrationResourceKey, RSIPlanExtensions.MaterialNote> notes = new LinkedHashMap<>();

        for (RSIPlanExtensions.SourceAllocation allocation : context.sourceAllocations()) {
            if (!EmcMaterialSource.ID.equals(allocation.sourceId()) || allocation.count() <= 0L) {
                continue;
            }
            long unit = unitCostOf(allocation.key());
            if (unit <= 0L) {
                continue;
            }
            long subtotal = saturatingMultiply(unit, allocation.count());
            total = saturatingAdd(total, subtotal);
            kinds++;
            notes.put(allocation.key(), new RSIPlanExtensions.MaterialNote(
                    "EMC × " + unit,
                    List.of("§e" + subtotal + "§7 EMC（" + unit + " × " + allocation.count() + "）")));
        }

        // 仍有缺口、但本来源"有价可报"的材料：说明是余额不足或未学习导致的补不上
        for (RSIPlanExtensions.Material material : context.initialMaterials()) {
            if (material.missing() <= 0L) {
                continue;
            }
            long unit = unitCostOf(material.key());
            if (unit <= 0L) {
                continue;
            }
            gapTotal = saturatingAdd(gapTotal, saturatingMultiply(unit, material.missing()));
            gapKinds++;
        }

        if (kinds <= 0 && gapKinds <= 0) {
            return;
        }
        List<String> lines = new ArrayList<>(2);
        if (kinds > 0) {
            lines.add("§b共振等价§7：缺料由 EMC 补足 §e" + total + "§7 点（" + kinds + " 种材料）");
        }
        if (gapKinds > 0) {
            lines.add("§c共振等价§7：另有 §e" + gapTotal + "§7 点 EMC 缺口（" + gapKinds
                    + " 种材料）未能补足——余额不足或该物品尚未在转化桌学习");
        }
        sink.accept(new RSIPlanExtensions.Decoration(List.copyOf(lines), notes));
    }

    private static long unitCostOf(IntegrationResourceKey key) {
        if (key == null || key.kind() != IntegrationResourceKey.ResourceKind.ITEM) {
            return 0L;
        }
        ResourceLocation id = key.id();
        if (id == null) {
            return 0L;
        }
        Item item = BuiltInRegistries.ITEM.get(id);
        if (item == null) {
            return 0L;
        }
        ItemStack stack = new ItemStack(item);
        CompoundTag identity = key.identity();
        if (identity != null && !identity.isEmpty()) {
            stack.setTag(identity);
        }
        return ProjectEBridge.unitCost(stack);
    }

    private static long saturatingMultiply(long left, long right) {
        if (left <= 0L || right <= 0L) {
            return 0L;
        }
        if (left > SATURATION / right) {
            return SATURATION;
        }
        return left * right;
    }

    private static long saturatingAdd(long left, long right) {
        long sum = left + right;
        return sum < 0L || sum > SATURATION ? SATURATION : sum;
    }
}
