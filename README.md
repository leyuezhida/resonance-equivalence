# 共振等价 / Resonance Equivalence

让「共振存储」（RS Integration）的递归合成在**缺料**时，按 ProjectE 的原价 EMC
从**发起合成的玩家**身上扣除 EMC，兑换该玩家**已在转化桌学习过**的物品。

> Minecraft 1.20.1 / Forge 47.x
> 依赖：[ProjectE](https://modrinth.com/mod/projecte)、[RS Integration](https://modrinth.com/mod/rs-integration)

---

## 它解决什么问题

原版共振存储的递归合成，材料不够就是不够，只能自己去补。
装了这个模组之后：

- 你要合成 64 个钻石块，网络里只有 5 个钻石、背包里 3 个 → 剩下 8×9−8=64 个钻石的缺口，
  直接从你的 EMC 里扣，扣完就把料送到合成线上。
- 你要的东西**根本没有配方**，但你已经学过、ProjectE 也给它定了价 → 直接扣 EMC 给你做出来。

## 行为细节

| 项目 | 行为 |
|------|------|
| 结算顺序 | 存储网络 → 背包 → 玩家背包 → **EMC 补差额**（物理库存永远优先） |
| 兑换资格 | 必须在转化桌**已学习**该物品，且 ProjectE 给它定了 EMC 价 |
| 计价 | 严格等价：`单价 = ProjectE EMC 原值`（可配置倍率） |
| 扣款时机 | 真正取料时（`Reservation#commit`）才扣，没取到料不扣 |
| 余额不足 | 合成前复核会失败，终端提示"材料来源或份额已变化，请重新规划"，不会吞物品 |
| 生效开关 | 跟随合成计划里的**"存储网络"**开关（RSI 的开关只有三档，EMC 来源挂在网络档上） |
| 生效范围 | 手动终端、递归合成任务、机器自动合成、订单终端等所有走同一套解析器的入口 |

## 安装

1. 把 `resonance_equivalence-1.20.1-1.0.0.jar` 放进 `mods/`
2. 确保 `ProjectE` 与 `rs_integration`（1.6+）也在
3. 启动游戏。日志会打印：
   ```
   [共振等价] 已注册 EMC 材料来源 (source=true, planSummary=true)，池=resonance_equivalence:player_emc，计价倍率=1.0
   ```

## 配置

`config/resonance_equivalence-common.toml`

```toml
[general]
    # 总开关。关闭后不再参与任何合成计划
    enabled = true
    # 必须已学习才允许用 EMC 兑换
    require_learned = true
    # 计价倍率：1.0 = 与转化桌同价；>1 表示加价
    price_multiplier = 1.0
    # 是否允许兑换带 NBT 的物品（默认只兑换无 NBT 的标准形态）
    include_nbt_items = false
    # 单一计划内同种物品由 EMC 提供的数量上限
    per_item_limit = 1000000
    # 在合成计划预览里显示 EMC 补料汇总
    show_plan_summary = true
    # 每次扣 EMC 写一条服务端日志
    log_transactions = true
    # EMC 可供给量跟随余额（推荐开）：够买就整项覆盖，上游直接取料、不再向下递归
    emc_limit_follows_balance = true
    # 递归合成成功后，把链上产出（含中间产物）中有 EMC 定价的物品自动学习
    auto_learn_products = true
    # 自动学习后给玩家一条提示
    auto_learn_notify = true
```

## 为什么有时还是会递归 / 草稿不可执行

上游的选择顺序是这样的（`rs_integration` 的 `CraftingResolver`）：

1. 先看这个材料**现有供给够不够**——而 EMC 份额已经被算进"现有供给"里了；
2. 够 → **直接取料，不递归**（这正是"优先 EMC"）；
3. 不够 → 才去找配方递归展开。

所以"没走 EMC"只有两种情形：**该物品没在转化桌学过**（我们无法报价），或 **余额买不起这一层**。
前者会导致深层递归，进而可能撞上上游的规划复杂度上限，表现为 `草稿 · 只读`。

对策就是 `auto_learn_products`：合成过一次的中间产物/成品会自动进知识库，
下次同样的需求直接变成"能整项覆盖"，递归深度塌缩。


## 命令

| 命令 | 权限 | 说明 |
|------|------|------|
| `/resonance_equivalence status` | 所有人 | 查看 EMC 余额、可兑换物品数、最低单价、注册状态 |
| `/resonance_equivalence quote [物品]` | 所有人 | 解释单个物品为什么能/不能被 EMC 补上（是否已学习、原值、单价、余额够买几件） |
| `/resonance_equivalence selftest` | 2 | 在当前存档跑全链路自检（临时注入 EMC 与知识，结束后还原） |

## 界面表现

在共振存储的**合成计划预览**里会多出汇总行：

```
共振等价：缺料由 EMC 补足 524288 点（2 种材料）
```

材料行上还会显示单件的 `EMC × 单价` 与该项小计，确认前就能知道要花多少。

如果计划里仍有补不上的缺口（余额不够或没学过），会追加一行红字：

```
共振等价：另有 419904 点 EMC 缺口（1 种材料）未能补足——余额不足或该物品尚未在转化桌学习
```

> 合成树里看到 `草稿 · 只读` / `草稿不可执行` 时不要慌：那是 RS Integration 对
> **计划未完成**的显示（说明还有材料没有任何来源能覆盖），不是模组报错。
> 用 `quote` 命令或上面那行红字就能定位是余额问题还是学习问题。


## 已知边界

- **不会**凭空把物品塞进存储网络。EMC 只在合成取料时结算，库存里不会多出"买来的存货"。
- 带 NBT 的物品默认不兑换（附魔书、损坏工具等）。需要时把 `include_nbt_items` 打开。
- 只影响"玩家发起"的合成：`rs_integration` 的合成上下文里始终有发起玩家，所以机器/任务自动合成
  也会扣**任务发起者**的 EMC。
- 如果某物品在 ProjectE 里 EMC 为 0（未定价），即使已学习也不会被兑换。

## 排查

1. 日志里搜 `[共振等价]`。启动时应有注册成功那一行。
2. `/resonance_equivalence status` 看不到"可兑换已学物品 > 0" → 去转化桌多学几个有 EMC 价的物品。
3. 合成时仍然报缺料 → 检查合成计划界面里"存储网络"开关是否打开（EMC 来源跟随它）。

---

## 从源码构建

需要：JDK 17、Gradle 8.8（ForgeGradle 6 强制要求 Java 17 工具链）。

第三方 mod 的二进制**不随本仓库分发**（RS Integration 为 All Rights Reserved），构建前自行放入：

```
resonance_equivalence/libs/ProjectE-1.20.1-PE1.0.1.jar
resonance_equivalence/libs/rs_integration-1.6.2.jar
```

然后：

```bash
cd resonance_equivalence
gradle build          # 产物在 build/libs/
```

工程配置：`minecraft_version=1.20.1`、`forge_version=47.4.16`、映射 `official`。

## 实现要点

详细接缝清单（逐条带反编译出处）见 [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md)，
测试与验收记录见 [`docs/TEST-REPORT.md`](docs/TEST-REPORT.md)，章程对照与遗留问题见
[`docs/SUMMARY.md`](docs/SUMMARY.md)。

一句话概括：注册 `RSICraftingMaterialSources`，把玩家 EMC 建模成一个"资源池 + 单价"的材料来源；
物理库存（网络/背包/玩家背包）取完仍有差额时才动用它；真正扣款发生在 `Reservation#commit()`。

