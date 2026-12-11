package com.resonance.equivalence;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import moze_intel.projecte.api.ItemInfo;
import moze_intel.projecte.api.capabilities.IKnowledgeProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * 玩家"已学习物品报价表"缓存。
 *
 * <p>知识集合只在学习/遗忘时变化，因此按玩家缓存 {@code (模板, 单价)} 列表，
 * 避免每次合成计划都重新遍历上千条知识、重建 ItemStack（性能考量）。
 * 失效入口：{@code PlayerKnowledgeChangeEvent}、EMC 映射重载、配置重载、玩家登出。
 */
public final class EmcQuotes {

    public record Quote(ItemStack template, long unitCost) {
    }

    private static final Map<UUID, CachedQuotes> CACHE = new ConcurrentHashMap<>();
    private static final AtomicLong GENERATION = new AtomicLong();

    private record CachedQuotes(long generation, List<Quote> quotes) {
    }

    private EmcQuotes() {
    }

    public static void invalidate(UUID playerId) {
        if (playerId == null) {
            invalidateAll();
        } else {
            CACHE.remove(playerId);
        }
    }

    public static void invalidateAll() {
        CACHE.clear();
        GENERATION.incrementAndGet();
    }

    public static List<Quote> quotes(ServerPlayer player, IKnowledgeProvider knowledge) {
        UUID id = player.getUUID();
        long generation = GENERATION.get();
        CachedQuotes cached = CACHE.get(id);
        if (cached != null && cached.generation() == generation) {
            return cached.quotes();
        }
        List<Quote> built = build(knowledge);
        CACHE.put(id, new CachedQuotes(generation, built));
        return built;
    }

    private static List<Quote> build(IKnowledgeProvider knowledge) {
        boolean includeNbt = REConfig.includeNbtItems();
        List<Quote> quotes = new ArrayList<>();
        Set<ItemInfo> learned;
        try {
            learned = knowledge.getKnowledge();
        } catch (RuntimeException | LinkageError e) {
            return List.of();
        }
        for (ItemInfo info : learned) {
            if (info == null) {
                continue;
            }
            if (!includeNbt && info.hasNBT()) {
                continue;
            }
            long cost = ProjectEBridge.unitCost(info);
            if (cost <= 0L) {
                continue;
            }
            ItemStack template;
            try {
                template = info.createStack();
            } catch (RuntimeException | LinkageError e) {
                continue;
            }
            if (template == null || template.isEmpty()) {
                continue;
            }
            quotes.add(new Quote(template, cost));
        }
        quotes.sort(Comparator.comparing(quote -> idOf(quote.template())));
        return List.copyOf(quotes);
    }

    private static String idOf(ItemStack stack) {
        ResourceLocation id = net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(stack.getItem());
        String base = id == null ? "unknown" : id.toString();
        return stack.getTag() == null ? base : base + '#' + stack.getTag();
    }

    /** 便于诊断：当前缓存的玩家数量。 */
    public static int cachedPlayers() {
        return CACHE.size();
    }
}
