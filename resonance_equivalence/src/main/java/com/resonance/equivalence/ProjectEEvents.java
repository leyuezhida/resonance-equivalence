package com.resonance.equivalence;

import moze_intel.projecte.api.event.EMCRemapEvent;
import moze_intel.projecte.api.event.PlayerKnowledgeChangeEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * ProjectE 专有事件。只有确认 ProjectE 已加载后才会注册，
 * 否则事件总线的类扫描会去解析不存在的类型。
 */
public final class ProjectEEvents {

    private ProjectEEvents() {
    }

    @SubscribeEvent
    public static void onKnowledgeChanged(PlayerKnowledgeChangeEvent event) {
        EmcQuotes.invalidate(event.getPlayerUUID());
    }

    @SubscribeEvent
    public static void onEmcMappingRemapped(EMCRemapEvent event) {
        EmcQuotes.invalidateAll();
    }
}
