package com.resonance.equivalence;

import com.huanghuang.rsintegration.api.RSICraftingMaterialSources;
import com.resonance.equivalence.integration.EmcMaterialSource;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import moze_intel.projecte.api.ItemInfo;
import moze_intel.projecte.api.capabilities.IKnowledgeProvider;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * 真实环境自检：在活跃存档中跑一遍
 * {@code snapshot → reserve → validate → commit} 全链路。
 *
 * <p>由 {@code /resonance_equivalence selftest} 或启动参数
 * {@code -Dresonance_equivalence.autotest=true} 触发。测试结束会把 EMC 余额与
 * 临时授予的知识还原，不留副作用。
 */
public final class SelfTest {

    private static final List<Item> SEED_ITEMS = List.of(
            Items.DIAMOND, Items.IRON_INGOT, Items.GOLD_INGOT, Items.REDSTONE, Items.COAL, Items.LAPIS_LAZULI);

    public record Result(int failures, List<String> lines) {
        public boolean passed() {
            return this.failures == 0;
        }
    }

    private SelfTest() {
    }

    public static Result run(ServerPlayer player) {
        List<String> lines = new ArrayList<>();
        IKnowledgeProvider knowledge = ProjectEBridge.knowledge(player);
        if (knowledge == null) {
            lines.add("FAIL 未找到 ProjectE 知识能力（ProjectE 未安装或玩家数据缺失）");
            return new Result(1, lines);
        }

        check(lines, "材料来源已注册到 RS Integration", Integrations.registered());

        List<ItemInfo> granted = new ArrayList<>();
        BigInteger originalEmc = knowledge.getEmc();
        if (originalEmc == null) {
            originalEmc = BigInteger.ZERO;
        }

        try {
            seedKnowledge(knowledge, granted, lines);
            EmcQuotes.invalidateAll();

            List<EmcQuotes.Quote> quotes = EmcQuotes.quotes(player, knowledge);
            check(lines, "已学习且可定价的物品数 > 0（当前 " + quotes.size() + "）", !quotes.isEmpty());
            if (quotes.isEmpty()) {
                return build(lines);
            }

            EmcQuotes.Quote cheapest = quotes.get(0);
            for (EmcQuotes.Quote quote : quotes) {
                if (quote.unitCost() < cheapest.unitCost()) {
                    cheapest = quote;
                }
            }
            long need = Math.max(100_000L, cheapest.unitCost() * 4L);
            if (originalEmc.compareTo(BigInteger.valueOf(need)) < 0) {
                knowledge.setEmc(BigInteger.valueOf(need));
                knowledge.syncEmc(player);
                lines.add("INFO 自检临时注入 EMC " + need + "（原值 " + originalEmc + "，结束后恢复）");
            }

            lifecycle(player, knowledge, cheapest, lines);
        } catch (RuntimeException | LinkageError e) {
            lines.add("FAIL 自检抛出异常：" + e);
            ResonanceEquivalence.LOG.error("[共振等价][自检] 异常", e);
        } finally {
            knowledge.setEmc(originalEmc);
            knowledge.syncEmc(player);
            revokeKnowledge(knowledge, granted);
            EmcQuotes.invalidateAll();
            lines.add("INFO 已恢复 EMC 余额 " + originalEmc + "，撤销临时知识 " + granted.size() + " 项");
        }

        return build(lines);
    }

    private static void lifecycle(ServerPlayer player, IKnowledgeProvider knowledge, EmcQuotes.Quote cheapest,
                                  List<String> lines) {
        EmcMaterialSource source = new EmcMaterialSource();
        RSICraftingMaterialSources.Context context = EmcMaterialSource.testContext(player);

        RSICraftingMaterialSources.Snapshot snapshot = source.snapshot(context);
        check(lines, "snapshot 报价数 > 0（当前 " + snapshot.offers().size() + "）", !snapshot.offers().isEmpty());
        BigInteger balance = snapshot.balances().get(EmcMaterialSource.POOL);
        check(lines, "snapshot 余额与玩家 EMC 一致", balance != null && balance.equals(knowledge.getEmc()));
        if (snapshot.offers().isEmpty()) {
            return;
        }

        ItemStack template = cheapest.template();
        long unitCost = cheapest.unitCost();
        BigInteger before = knowledge.getEmc();

        Optional<RSICraftingMaterialSources.Reservation> reservation =
                source.reserve(context, new RSICraftingMaterialSources.Allocation(template, 1L), List.of());
        check(lines, "reserve 成功（" + idOf(template) + "，单价 " + unitCost + "）", reservation.isPresent());
        if (reservation.isEmpty()) {
            return;
        }
        RSICraftingMaterialSources.Reservation held = reservation.get();
        check(lines, "validate 通过", held.validate());

        RSICraftingMaterialSources.Extraction extraction = held.commit();
        long produced = extraction.items().stream().mapToLong(ItemStack::getCount).sum();
        check(lines, "commit 产出 1 件（实际 " + produced + "）", produced == 1L);
        check(lines, "commit 未标记 uncertain", !extraction.uncertain());
        BigInteger after = knowledge.getEmc();
        BigInteger expected = before.subtract(BigInteger.valueOf(unitCost));
        check(lines, "EMC 按报价扣减（" + before + " → " + after + "）", after.equals(expected));
        lines.add("EVIDENCE 产出 " + extraction.items().size() + " 组 / 合计 " + produced + " 件；EMC " + before + " → " + after);

        // 反例 1：未学习物品必须被拒绝
        ItemInfo unlearned = findUnlearned(knowledge);
        if (unlearned != null) {
            ItemStack target = unlearned.createStack();
            Optional<RSICraftingMaterialSources.Reservation> rejected =
                    source.reserve(context, new RSICraftingMaterialSources.Allocation(target, 1L), List.of());
            check(lines, "未学习物品被拒绝（" + idOf(target) + "）", rejected.isEmpty());
        } else {
            lines.add("SKIP 未找到可用于反例的未学习物品");
        }

        // 反例 2：EMC 为 0 时不出报价
        BigInteger stash = knowledge.getEmc();
        knowledge.setEmc(BigInteger.ZERO);
        RSICraftingMaterialSources.Snapshot empty = source.snapshot(context);
        check(lines, "EMC 为 0 时不出报价", empty.offers().isEmpty());
        knowledge.setEmc(stash);
    }

    private static void seedKnowledge(IKnowledgeProvider knowledge, List<ItemInfo> granted, List<String> lines) {
        for (Item item : SEED_ITEMS) {
            ItemInfo info = ItemInfo.fromItem(item);
            if (knowledge.hasKnowledge(info)) {
                continue;
            }
            if (ProjectEBridge.baseValue(info) <= 0L) {
                continue;
            }
            if (knowledge.addKnowledge(info)) {
                granted.add(info);
            }
        }
        if (!granted.isEmpty()) {
            lines.add("INFO 临时授予测试知识 " + granted.size() + " 项（测试后撤销）");
        }
    }

    private static void revokeKnowledge(IKnowledgeProvider knowledge, List<ItemInfo> granted) {
        for (ItemInfo info : granted) {
            try {
                knowledge.removeKnowledge(info);
            } catch (RuntimeException | LinkageError e) {
                ResonanceEquivalence.LOG.warn("[共振等价][自检] 撤销知识失败 {}", info, e);
            }
        }
    }

    private static ItemInfo findUnlearned(IKnowledgeProvider knowledge) {
        int scanned = 0;
        for (ResourceLocation id : BuiltInRegistries.ITEM.keySet()) {
            if (++scanned > 4000) {
                break;
            }
            Item item = BuiltInRegistries.ITEM.get(id);
            if (item == null || item == Items.AIR) {
                continue;
            }
            ItemInfo info = ItemInfo.fromItem(item);
            if (knowledge.hasKnowledge(info)) {
                continue;
            }
            if (ProjectEBridge.unitCost(info) > 0L) {
                return info;
            }
        }
        return null;
    }

    private static void check(List<String> lines, String description, boolean condition) {
        lines.add((condition ? "PASS " : "FAIL ") + description);
    }

    private static Result build(List<String> lines) {
        int failures = 0;
        for (String line : lines) {
            int index = line.indexOf(' ');
            String tag = index < 0 ? line : line.substring(0, index);
            if ("FAIL".equals(tag)) {
                failures++;
            }
        }
        return new Result(failures, List.copyOf(lines));
    }

    private static String idOf(ItemStack stack) {
        ResourceLocation id = net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(stack.getItem());
        return id == null ? "unknown" : id.toString();
    }
}
