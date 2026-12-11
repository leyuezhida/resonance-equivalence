package com.resonance.equivalence.integration;

import com.huanghuang.rsintegration.api.RSICraftingMaterialSources;
import com.huanghuang.rsintegration.api.RSIPlanExtensions;
import com.resonance.equivalence.EmcQuotes;
import com.resonance.equivalence.ProjectEBridge;
import com.resonance.equivalence.REConfig;
import com.resonance.equivalence.ResonanceEquivalence;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import moze_intel.projecte.api.ItemInfo;
import moze_intel.projecte.api.capabilities.IKnowledgeProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * 以"玩家个人 EMC"为资源池的材料来源。
 *
 * <p>参考代码接缝（rs_integration 1.6.2）：
 * <ul>
 *   <li>{@code com.huanghuang.rsintegration.api.RSICraftingMaterialSources.Source}
 *       —— 合成材料来源扩展点，{@code snapshot} 报价、{@code reserve} 预占</li>
 *   <li>{@code com.huanghuang.rsintegration.crafting.RegisteredMaterialSources#capture}
 *       —— 规划期采集报价（按 toggle 过滤）</li>
 *   <li>{@code com.huanghuang.rsintegration.crafting.ExtractionLedger#extractRegistered}
 *       —— 执行期调用 {@code Reservation#commit()} 取料</li>
 * </ul>
 */
public final class EmcMaterialSource implements RSICraftingMaterialSources.Source {

    public static final ResourceLocation ID = new ResourceLocation(ResonanceEquivalence.MOD_ID, "emc");
    /** 资源池标识：每个玩家一份 EMC 余额。 */
    public static final ResourceLocation POOL = new ResourceLocation(ResonanceEquivalence.MOD_ID, "player_emc");

    @Override
    public RSICraftingMaterialSources.Snapshot snapshot(RSICraftingMaterialSources.Context context) {
        if (!REConfig.enabled()) {
            return RSICraftingMaterialSources.Snapshot.EMPTY;
        }
        ServerPlayer player = context.player();
        IKnowledgeProvider knowledge = ProjectEBridge.knowledge(player);
        if (knowledge == null) {
            return RSICraftingMaterialSources.Snapshot.EMPTY;
        }
        BigInteger balance = knowledge.getEmc();
        if (balance == null || balance.signum() <= 0) {
            return RSICraftingMaterialSources.Snapshot.EMPTY;
        }
        List<EmcQuotes.Quote> quotes = EmcQuotes.quotes(player, knowledge);
        if (quotes.isEmpty()) {
            return RSICraftingMaterialSources.Snapshot.EMPTY;
        }

        Set<Item> filter = context.itemTypes();
        // 跟随余额时不再用固定上限卡住报价：上游 Budget 会用 min(limit, 余额/单价) 自行收敛，
        // limit 只作为"最大可供给量"的上界。这样上游的 mayConsumeDirect 更容易判定为"够"，直接取料不递归。
        long limit = REConfig.emcLimitFollowsBalance() ? Long.MAX_VALUE / 1024L : REConfig.perItemLimit();
        List<RSICraftingMaterialSources.Offer> offers = new ArrayList<>(quotes.size());
        Set<String> seen = new HashSet<>();

        for (EmcQuotes.Quote quote : quotes) {
            ItemStack template = quote.template();
            if (template == null || template.isEmpty() || quote.unitCost() <= 0L) {
                continue;
            }
            if (!filter.isEmpty() && !filter.contains(template.getItem())) {
                continue;
            }
            // 同一 (物品 + NBT) 只能出现一次，否则 RSI 会判定 "duplicate variant" 并丢弃整个来源
            String variant = variantKey(template);
            if (!seen.add(variant)) {
                continue;
            }
            offers.add(new RSICraftingMaterialSources.Offer(
                    template,
                    limit,
                    POOL,
                    BigInteger.valueOf(quote.unitCost())));
        }

        if (offers.isEmpty()) {
            return RSICraftingMaterialSources.Snapshot.EMPTY;
        }
        return new RSICraftingMaterialSources.Snapshot(Map.of(POOL, balance), offers);
    }

    @Override
    public Optional<RSICraftingMaterialSources.Reservation> reserve(
            RSICraftingMaterialSources.Context context,
            RSICraftingMaterialSources.Allocation requested,
            List<RSICraftingMaterialSources.Allocation> earlier) {
        if (!REConfig.enabled()) {
            return Optional.empty();
        }
        ServerPlayer player = context.player();
        IKnowledgeProvider knowledge = ProjectEBridge.knowledge(player);
        if (knowledge == null) {
            return Optional.empty();
        }
        ItemStack target = requested.target();
        if (target == null || target.isEmpty()) {
            return Optional.empty();
        }
        ItemInfo info = ItemInfo.fromStack(target);
        if (!REConfig.includeNbtItems() && info.hasNBT()) {
            return Optional.empty();
        }
        if (REConfig.requireLearned() && !knowledge.hasKnowledge(info)) {
            return Optional.empty();
        }
        long unitCost = ProjectEBridge.unitCost(info);
        if (unitCost <= 0L) {
            return Optional.empty();
        }
        BigInteger units = BigInteger.valueOf(requested.count());
        for (RSICraftingMaterialSources.Allocation prior : earlier) {
            units = units.add(BigInteger.valueOf(prior.count()));
        }
        BigInteger totalCost = BigInteger.valueOf(unitCost).multiply(units);
        BigInteger balance = knowledge.getEmc();
        if (balance == null || balance.compareTo(totalCost) < 0) {
            return Optional.empty();
        }
        return Optional.of(new EmcReservation(player, target.copy(), requested.count(), unitCost, totalCost));
    }

    private static String variantKey(ItemStack stack) {
        ResourceLocation id = net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(stack.getItem());
        String base = id == null ? "unknown" : id.toString();
        return stack.getTag() == null ? base : base + '#' + stack.getTag();
    }

    /** 一次预占：在 commit() 时真实扣除 EMC 并产出物品。 */
    private static final class EmcReservation implements RSICraftingMaterialSources.Reservation {

        private final ServerPlayer player;
        private final ItemStack template;
        private final long count;
        private final long unitCost;
        private final BigInteger totalCost;

        private EmcReservation(ServerPlayer player, ItemStack template, long count, long unitCost, BigInteger totalCost) {
            this.player = player;
            this.template = template;
            this.count = count;
            this.unitCost = unitCost;
            this.totalCost = totalCost;
        }

        @Override
        public boolean validate() {
            IKnowledgeProvider knowledge = ProjectEBridge.knowledge(this.player);
            if (knowledge == null) {
                return false;
            }
            if (REConfig.requireLearned() && !knowledge.hasKnowledge(ItemInfo.fromStack(this.template))) {
                return false;
            }
            BigInteger balance = knowledge.getEmc();
            return balance != null && balance.compareTo(this.totalCost) >= 0;
        }

        @Override
        public RSICraftingMaterialSources.Extraction commit() {
            IKnowledgeProvider knowledge = ProjectEBridge.knowledge(this.player);
            if (knowledge == null) {
                ResonanceEquivalence.LOG.warn("[共振等价] 玩家 {} 已失去 ProjectE 知识能力，取消本次取料", this.player.getGameProfile().getName());
                return new RSICraftingMaterialSources.Extraction(List.of(), true);
            }
            BigInteger balance = knowledge.getEmc();
            if (balance == null || balance.compareTo(this.totalCost) < 0) {
                ResonanceEquivalence.LOG.warn("[共振等价] EMC 不足（需要 {}，现有 {}），取消本次取料",
                        this.totalCost, balance);
                return new RSICraftingMaterialSources.Extraction(List.of(), true);
            }

            BigInteger after = balance.subtract(this.totalCost);
            knowledge.setEmc(after);
            knowledge.syncEmc(this.player);

            List<ItemStack> stacks = splitStacks(this.template, this.count);
            if (REConfig.logTransactions()) {
                ResonanceEquivalence.LOG.info("[共振等价] EMC 补料 {} ×{}（单价 {}，合计 {}），余额 {} → {}",
                        describe(this.template), this.count, this.unitCost, this.totalCost, balance, after);
            }
            return new RSICraftingMaterialSources.Extraction(stacks, false);
        }

        @Override
        public void release() {
            // 预占阶段不扣款，无需回滚
        }

        private static List<ItemStack> splitStacks(ItemStack template, long total) {
            List<ItemStack> stacks = new ArrayList<>();
            long remaining = total;
            int max = Math.max(1, template.getMaxStackSize());
            while (remaining > 0L) {
                int part = (int) Math.min(remaining, (long) max);
                stacks.add(template.copyWithCount(part));
                remaining -= part;
            }
            return stacks;
        }

        private static String describe(ItemStack stack) {
            ResourceLocation id = net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(stack.getItem());
            return id == null ? stack.getItem().toString() : id.toString();
        }
    }

    /** 供自检命令复用：构造一个只启用存储网络开关的上下文。 */
    public static RSICraftingMaterialSources.Context testContext(ServerPlayer player) {
        return new RSICraftingMaterialSources.Context(
                player,
                Optional.empty(),
                Set.of(RSIPlanExtensions.Source.STORAGE_NETWORK),
                Set.of(),
                RSICraftingMaterialSources.Phase.PLAN,
                Optional.empty(),
                Optional.<UUID>empty());
    }
}
