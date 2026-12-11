package com.resonance.equivalence;

import com.huanghuang.rsintegration.api.RSICraftingMaterialSources;
import com.huanghuang.rsintegration.api.RSIPlanExtensions;
import com.resonance.equivalence.integration.EmcMaterialSource;
import com.resonance.equivalence.integration.EmcPlanSummary;
import net.minecraftforge.fml.ModList;

/**
 * 与 rs_integration 的注册装配。
 *
 * <p>只在两个依赖都真实加载时才触碰对方类型，缺任一依赖时本模组保持静默禁用，
 * 不会让游戏启动失败。
 */
public final class Integrations {

    private static final String PROJECT_E = "projecte";
    private static final String RS_INTEGRATION = "rs_integration";

    private static boolean registered;
    private static boolean attempted;

    private Integrations() {
    }

    public static void bootstrap() {
        if (attempted) {
            return;
        }
        attempted = true;
        boolean hasProjectE = ModList.get().isLoaded(PROJECT_E);
        boolean hasRsi = ModList.get().isLoaded(RS_INTEGRATION);
        if (hasProjectE) {
            net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(ProjectEEvents.class);
        }
        if (!hasProjectE || !hasRsi) {
            ResonanceEquivalence.LOG.warn(
                    "[共振等价] 依赖缺失（ProjectE={}, RS Integration={}），模组将保持静默：不注册 EMC 材料来源。",
                    hasProjectE, hasRsi);
            return;
        }

        boolean source = RSICraftingMaterialSources.register(
                EmcMaterialSource.ID,
                // 现有 UI 的开关只有三档，本来源挂在"存储网络"档上（详见 README）
                RSIPlanExtensions.Source.STORAGE_NETWORK,
                new EmcMaterialSource());
        boolean summary = RSIPlanExtensions.register(EmcMaterialSource.ID, new EmcPlanSummary());
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(
                com.resonance.equivalence.integration.CraftLearning.class);
        registered = true;
        ResonanceEquivalence.LOG.info(
                "[共振等价] 已注册 EMC 材料来源 (source={}, planSummary={})，池={}，计价倍率={}",
                source, summary, EmcMaterialSource.POOL, REConfig.priceMultiplier());
        if (!source) {
            ResonanceEquivalence.LOG.warn("[共振等价] 材料来源 id 已被占用，未生效：{}", EmcMaterialSource.ID);
        }
    }

    public static boolean registered() {
        return registered;
    }
}
