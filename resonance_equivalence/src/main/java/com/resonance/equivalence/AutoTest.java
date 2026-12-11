package com.resonance.equivalence;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * 自动化验收钩子：仅在 JVM 参数 {@code -Dresonance_equivalence.autotest=true} 时启用。
 *
 * <p>玩家进入世界后延迟若干 tick（等区块/能力就绪）自动跑一遍 {@link SelfTest}，
 * 结果写日志与聊天栏，便于无人值守取证。正式游玩不受影响。
 */
public final class AutoTest {

    private static final boolean ENABLED = Boolean.getBoolean("resonance_equivalence.autotest");
    private static final Set<UUID> PENDING = new HashSet<>();
    private static final Set<UUID> DONE = new HashSet<>();
    private static int countdown = -1;

    private AutoTest() {
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!ENABLED) {
            return;
        }
        if (event.getEntity() instanceof ServerPlayer player && DONE.add(player.getUUID())) {
            PENDING.add(player.getUUID());
            countdown = 60;
            ResonanceEquivalence.LOG.info("[共振等价][自动化] 玩家 {} 进入世界，60 tick 后开始自检", player.getGameProfile().getName());
        }
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (!ENABLED || event.phase != TickEvent.Phase.END || PENDING.isEmpty()) {
            return;
        }
        if (countdown-- > 0) {
            return;
        }
        if (event.getServer() == null) {
            return;
        }
        ServerPlayer player = event.getServer().getPlayerList().getPlayers().stream()
                .filter(candidate -> PENDING.contains(candidate.getUUID()))
                .findFirst()
                .orElse(null);
        if (player == null) {
            return;
        }
        PENDING.remove(player.getUUID());
        SelfTest.Result result = SelfTest.run(player);
        ResonanceEquivalence.LOG.info("[共振等价][自动化] ===== 自检开始 =====");
        ResonanceEquivalence.LOG.info("[共振等价][自动化] 结果：{}（失败 {} 项）",
                result.passed() ? "通过" : "未通过", result.failures());
        for (String line : result.lines()) {
            ResonanceEquivalence.LOG.info("[共振等价][自动化] {}", line);
            player.sendSystemMessage(net.minecraft.network.chat.Component.literal(line));
        }
        ResonanceEquivalence.LOG.info("[共振等价][自动化] ===== 自检结束 =====");
    }
}
