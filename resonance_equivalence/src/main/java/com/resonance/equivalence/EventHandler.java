package com.resonance.equivalence;

import com.resonance.equivalence.command.ResonanceCommand;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.event.config.ModConfigEvent;
import net.minecraftforge.server.ServerLifecycleHooks;
import net.minecraftforge.event.entity.player.PlayerEvent;

/** 只依赖 Forge / 原版类型的事件处理，缺失第三方模组时也能安全注册。 */
public final class EventHandler {

    private EventHandler() {
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        ResonanceCommand.register(event.getDispatcher(), event.getBuildContext());
    }

    @SubscribeEvent
    public static void onConfigChanged(ModConfigEvent event) {
        if (event instanceof ModConfigEvent.Loading || event instanceof ModConfigEvent.Reloading) {
            REConfig.onReload();
        }
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() != null) {
            EmcQuotes.invalidate(event.getEntity().getUUID());
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        EmcQuotes.invalidateAll();
    }

    /** 兜底：即便事件没触发，也能拿到服务端实例做诊断。 */
    public static boolean serverRunning() {
        return ServerLifecycleHooks.getCurrentServer() != null;
    }
}
