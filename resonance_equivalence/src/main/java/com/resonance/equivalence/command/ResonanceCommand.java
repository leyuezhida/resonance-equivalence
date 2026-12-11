package com.resonance.equivalence.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.resonance.equivalence.EmcQuotes;
import com.resonance.equivalence.Integrations;
import com.resonance.equivalence.ProjectEBridge;
import com.resonance.equivalence.REConfig;
import com.resonance.equivalence.ResonanceEquivalence;
import com.resonance.equivalence.SelfTest;
import java.math.BigInteger;
import java.util.List;
import moze_intel.projecte.api.capabilities.IKnowledgeProvider;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * 诊断与自检命令。
 *
 * <p>{@code /resonance_equivalence status}：查看 EMC 余额、可兑换物品数、注册状态。
 * <p>{@code /resonance_equivalence selftest}：在真实存档里跑一遍
 * snapshot → reserve → validate → commit，验证 EMC 真实扣减与物品产出。
 */
public final class ResonanceCommand {

    private ResonanceCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("resonance_equivalence")
                .then(Commands.literal("status").executes(ResonanceCommand::status))
                .then(Commands.literal("selftest")
                        .requires(source -> source.hasPermission(2))
                        .executes(ResonanceCommand::selftest)));
    }

    private static int status(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendFailure(Component.literal("该命令需要玩家执行"));
            return 0;
        }
        IKnowledgeProvider knowledge = ProjectEBridge.knowledge(player);
        if (knowledge == null) {
            source.sendFailure(Component.literal("未找到 ProjectE 知识能力（ProjectE 是否已安装？）"));
            return 0;
        }
        BigInteger emc = knowledge.getEmc();
        List<EmcQuotes.Quote> quotes = EmcQuotes.quotes(player, knowledge);
        long cheapest = Long.MAX_VALUE;
        for (EmcQuotes.Quote quote : quotes) {
            cheapest = Math.min(cheapest, quote.unitCost());
        }
        String cheapestText = quotes.isEmpty() ? "-" : String.valueOf(cheapest);
        source.sendSuccess(() -> Component.literal("§b[共振等价]§r 注册：" + (Integrations.registered() ? "已启用" : "未启用")
                + "　开关：" + (REConfig.enabled() ? "开" : "关")
                + "　计价倍率：" + REConfig.priceMultiplier()
                + "　含 NBT：" + (REConfig.includeNbtItems() ? "是" : "否")), false);
        source.sendSuccess(() -> Component.literal("§b[共振等价]§r EMC 余额：§e" + emc
                + "§r　可兑换已学物品：§e" + quotes.size()
                + "§r　最低单价：§e" + cheapestText), false);
        return 1;
    }

    private static int selftest(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendFailure(Component.literal("该命令需要玩家执行"));
            return 0;
        }
        SelfTest.Result result = SelfTest.run(player);
        String verdict = result.passed() ? "§a全部通过" : "§c有 " + result.failures() + " 项未通过";
        source.sendSuccess(() -> Component.literal("§b[共振等价]§r 自检完成：" + verdict), false);
        for (String line : result.lines()) {
            source.sendSuccess(() -> Component.literal(line), false);
            ResonanceEquivalence.LOG.info("[共振等价][自检] {}", line);
        }
        return result.passed() ? 1 : 0;
    }
}
