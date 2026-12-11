package com.resonance.equivalence;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * 配置定义。所有取值都提供"配置未加载时回落默认值"的安全访问器，
 * 避免在配置加载前被 Api 调用抛异常。
 */
public final class REConfig {

    public static final ForgeConfigSpec SPEC;
    private static final ForgeConfigSpec.BooleanValue ENABLED;
    private static final ForgeConfigSpec.BooleanValue REQUIRE_PROJECT_E_KNOWLEDGE;
    private static final ForgeConfigSpec.DoubleValue PRICE_MULTIPLIER;
    private static final ForgeConfigSpec.BooleanValue INCLUDE_NBT_ITEMS;
    private static final ForgeConfigSpec.IntValue PER_ITEM_LIMIT;
    private static final ForgeConfigSpec.BooleanValue SHOW_PLAN_SUMMARY;
    private static final ForgeConfigSpec.BooleanValue LOG_TRANSACTIONS;
    private static final ForgeConfigSpec.BooleanValue EMC_LIMIT_FOLLOWS_BALANCE;
    private static final ForgeConfigSpec.BooleanValue AUTO_LEARN_PRODUCTS;
    private static final ForgeConfigSpec.BooleanValue AUTO_LEARN_NOTIFY;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        builder.comment("共振等价：用 ProjectE 的 EMC 补足共振存储递归合成缺少的已学习物品。");

        builder.push("general");
        ENABLED = builder
                .comment("总开关。关闭后材料来源会立即失效（不再参与任何合成计划）。")
                .define("enabled", true);
        REQUIRE_PROJECT_E_KNOWLEDGE = builder
                .comment("必须已在转化桌学习该物品，才允许用 EMC 兑换。")
                .define("require_learned", true);
        PRICE_MULTIPLIER = builder
                .comment("计价倍率。1.0 = 严格等价（与转化桌同价）；大于 1 表示加价。")
                .defineInRange("price_multiplier", 1.0D, 0.01D, 100.0D);
        INCLUDE_NBT_ITEMS = builder
                .comment("是否允许兑换带 NBT 的已学物品（如附魔书/损坏工具）。默认只兑换无 NBT 的标准形态。")
                .define("include_nbt_items", false);
        PER_ITEM_LIMIT = builder
                .comment("单个合成计划中，同一种物品最多可由 EMC 提供的数量上限。")
                .defineInRange("per_item_limit", 1000000, 1, Integer.MAX_VALUE);
        SHOW_PLAN_SUMMARY = builder
                .comment("在共振存储的合成计划预览里显示本次 EMC 补料汇总。")
                .define("show_plan_summary", true);
        LOG_TRANSACTIONS = builder
                .comment("每次实际扣除 EMC 时写一条服务端日志，便于核对消耗。")
                .define("log_transactions", true);
        EMC_LIMIT_FOLLOWS_BALANCE = builder
                .comment(
                        "让 EMC 的可供给量跟随余额而不是固定上限。",
                        "开启后，只要余额买得起，EMC 就能整项覆盖一层需求，上游会直接取料而不再向下递归",
                        "（参考 CraftingResolver 的 mayConsumeDirect 判定）。关闭则退回 per_item_limit。")
                .define("emc_limit_follows_balance", true);
        AUTO_LEARN_PRODUCTS = builder
                .comment(
                        "递归合成成功后，把本次链上产出的、ProjectE 有 EMC 定价的物品自动加入玩家知识。",
                        "好处：这些物品下次可以直接用 EMC 买，不再递归展开，能显著降低撞到",
                        "RS Integration 规划复杂度上限的概率。")
                .define("auto_learn_products", true);
        AUTO_LEARN_NOTIFY = builder
                .comment("自动学习后给玩家发一条动作栏提示。")
                .define("auto_learn_notify", true);
        builder.pop();

        SPEC = builder.build();
    }

    private REConfig() {
    }

    public static boolean enabled() {
        return bool(ENABLED, true);
    }

    public static boolean requireLearned() {
        return bool(REQUIRE_PROJECT_E_KNOWLEDGE, true);
    }

    public static double priceMultiplier() {
        try {
            return PRICE_MULTIPLIER.get();
        } catch (IllegalStateException e) {
            return 1.0D;
        }
    }

    public static boolean includeNbtItems() {
        return bool(INCLUDE_NBT_ITEMS, false);
    }

    public static long perItemLimit() {
        try {
            return PER_ITEM_LIMIT.get().longValue();
        } catch (IllegalStateException e) {
            return 1_000_000L;
        }
    }

    public static boolean showPlanSummary() {
        return bool(SHOW_PLAN_SUMMARY, true);
    }

    public static boolean logTransactions() {
        return bool(LOG_TRANSACTIONS, true);
    }

    public static boolean emcLimitFollowsBalance() {
        return bool(EMC_LIMIT_FOLLOWS_BALANCE, true);
    }

    public static boolean autoLearnProducts() {
        return bool(AUTO_LEARN_PRODUCTS, true);
    }

    public static boolean autoLearnNotify() {
        return bool(AUTO_LEARN_NOTIFY, true);
    }

    private static boolean bool(ForgeConfigSpec.BooleanValue value, boolean fallback) {
        try {
            return value.get();
        } catch (IllegalStateException e) {
            return fallback;
        }
    }

    /** 供配置变更时刷新缓存使用。 */
    public static void onReload() {
        EmcQuotes.invalidateAll();
    }
}
