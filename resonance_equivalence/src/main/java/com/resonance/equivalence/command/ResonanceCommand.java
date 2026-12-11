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
import moze_intel.projecte.api.ItemInfo;
import moze_intel.projecte.api.capabilities.IKnowledgeProvider;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.item.ItemArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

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

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, CommandBuildContext buildContext) {
        dispatcher.register(Commands.literal("resonance_equivalence")
                .then(Commands.literal("status").executes(ResonanceCommand::status))
                .then(Commands.literal("quote")
                        .executes(context -> quote(context.getSource(), ItemStack.EMPTY))
                        .then(Commands.argument("item", ItemArgument.item(buildContext))
                                .executes(context -> quote(context.getSource(),
                                        ItemArgument.getItem(context, "item").createItemStack(1, false)))))
                .then(Commands.literal("selftest")
                        .requires(source -> source.hasPermission(2))
                        .executes(ResonanceCommand::selftest)));
    }

    private static String idOf(ItemStack stack) {
        ResourceLocation id = net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(stack.getItem());
        return id == null ? "unknown" : id.toString();
    }

    /**
     * 解释单个物品的兑换情况：是否已学习、ProjectE 原值、本模组单价、现在能不能被补上。
     * 用于排查"为什么这一项没被 EMC 补足"。
     */
    private static int quote(CommandSourceStack source, ItemStack stack) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendFailure(Component.literal("该命令需要玩家执行"));
            return 0;
        }
        ItemStack target = stack;
        if (target.isEmpty()) {
            target = player.getMainHandItem();
        }
        if (target.isEmpty()) {
            source.sendFailure(Component.literal("请手持目标物品，或写成 /resonance_equivalence quote <物品>"));
            return 0;
        }
        IKnowledgeProvider knowledge = ProjectEBridge.knowledge(player);
        if (knowledge == null) {
            source.sendFailure(Component.literal("未找到 ProjectE 知识能力"));
            return 0;
        }

        ItemInfo info = ItemInfo.fromStack(target);
        boolean learned = knowledge.hasKnowledge(info);
        long value = ProjectEBridge.baseValue(info);
        long unit = ProjectEBridge.unitCost(info);
        BigInteger emc = knowledge.getEmc();
        if (emc == null) {
            emc = BigInteger.ZERO;
        }
        long affordable = unit <= 0L ? 0L : emc.divide(BigInteger.valueOf(unit)).min(BigInteger.valueOf(Long.MAX_VALUE)).longValue();
        boolean offered = false;
        if (learned && unit > 0L && (!info.hasNBT() || REConfig.includeNbtItems())) {
            for (EmcQuotes.Quote candidate : EmcQuotes.quotes(player, knowledge)) {
                if (ItemStack.isSameItemSameTags(candidate.template(), target)) {
                    offered = true;
                    break;
                }
            }
        }

        final ItemStack shown = target;
        final long shownValue = value;
        final long shownUnit = unit;
        final boolean shownLearned = learned;
        final boolean shownOffered = offered;
        final long shownAffordable = affordable;
        final BigInteger shownEmc = emc;
        source.sendSuccess(() -> Component.literal("§b[共振等价]§r 物品：" + idOf(shown)
                + "　已学习：" + (shownLearned ? "§a是" : "§c否")
                + "　ProjectE 原值：§e" + shownValue
                + "§r　本模组单价：§e" + shownUnit), false);
        source.sendSuccess(() -> Component.literal("§b[共振等价]§r 当前可被 EMC 补上："
                + (shownOffered ? "§a是" : "§c否")
                + "§r　余额：§e" + shownEmc
                + "§r　按单价最多可买：§e" + shownAffordable + "§r 件"), false);
        if (!shownLearned) {
            source.sendSuccess(() -> Component.literal("§7原因：未在转化桌学习，ProjectE 知识里没有这一项。"), false);
        } else if (shownValue <= 0L) {
            source.sendSuccess(() -> Component.literal("§7原因：ProjectE 没有给这个物品定价（EMC 原值 0）。"), false);
        } else if (info.hasNBT() && !REConfig.includeNbtItems()) {
            source.sendSuccess(() -> Component.literal("§7原因：该物品带 NBT，当前配置 include_nbt_items=false 不兑换。"), false);
        } else if (shownAffordable <= 0L) {
            source.sendSuccess(() -> Component.literal("§7原因：EMC 余额不足一个单价，规划时不会给出任何份额。"), false);
        } else if (!shownOffered) {
            source.sendSuccess(() -> Component.literal("§7原因：未出现在报价表里（可能是刚学完尚未刷新，试着重进世界或重新规划）。"), false);
        }
        return 1;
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
