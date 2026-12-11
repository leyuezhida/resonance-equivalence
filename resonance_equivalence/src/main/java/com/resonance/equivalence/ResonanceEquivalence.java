package com.resonance.equivalence;

import com.mojang.logging.LogUtils;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.slf4j.Logger;

/**
 * 共振等价 / Resonance Equivalence。
 *
 * <p>让「共振存储」（rs_integration）的递归合成在缺料时，按 ProjectE 的 EMC 原价
 * 从发起合成的玩家身上扣除 EMC 换取"已学习"的物品。
 */
@Mod(ResonanceEquivalence.MOD_ID)
public final class ResonanceEquivalence {

    public static final String MOD_ID = "resonance_equivalence";
    public static final Logger LOG = LogUtils.getLogger();

    public ResonanceEquivalence() {
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, REConfig.SPEC);
        FMLJavaModLoadingContext.get().getModEventBus().addListener(this::commonSetup);
        MinecraftForge.EVENT_BUS.register(AutoTest.class);
        MinecraftForge.EVENT_BUS.register(EventHandler.class);
    }

    private void commonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(Integrations::bootstrap);
    }
}
