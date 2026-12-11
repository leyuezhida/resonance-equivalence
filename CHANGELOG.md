# 变更记录

## 1.2.0

### 新增：合成链自动学习

递归合成成功后（`RecursiveCraftSucceededEvent`，携带本次全部产出 `Map<IntegrationResourceKey, Long>`），
把其中**有 ProjectE EMC 定价**、且玩家尚未学习的物品自动加入知识库，并同步给客户端。
聊天栏会提示本次学了几项。

意义：这既是"合成过的东西自动学会"的便利，也是**防递归的根治手段**——
未学习的中间产物无法被 EMC 报价，上层只能硬递归展开；学过之后
上游的"现有供给够就直接取料"（`CraftingResolver.java:1419-1428`，`countMatching` 已含 EMC 份额）
就能直接命中，递归链在那一层断掉。

配置：`auto_learn_products`（默认 true）、`auto_learn_notify`（默认 true）。

### 新增：`emc_limit_follows_balance`

开启后不再用固定的 `per_item_limit` 卡住报价，改为"余额能买多少就报多少"
（上限 `Long.MAX_VALUE / 1024`，实际供给由上游 `Budget` 按 `余额 ÷ 单价` 收敛）。
好处同样是让"整项覆盖"更容易成立，减少向下递归。关闭则退回 `per_item_limit`。

### 关于"草稿不可执行"的更正

上一版把原因归为"余额不足"，**判断有误**。实际日志显示：

```
[RSI-plan] recipe=projecte:dm_pedestal outcome=BUDGET_EXHAUSTED
           diagnostic=COMPLEXITY_LIMIT nodes=1 allocatedRoots=2 missingRoots=0 missingInputs=1
```

`BUDGET_EXHAUSTED` 是上游求解预算耗尽（`CraftPlanOutcomeResolver.java:30`），
界面统一显示为"配方深度、分支或步骤达到安全规划上限，**本次未能确认**材料是否充足"——
是"没算完"，不是"缺料"。1.1.0 加的 `quote` 命令与缺口行仍然有用，但它解释的是另一类问题。

## 1.1.0

针对"合成树里偶尔出现 `草稿 · 只读 / 草稿不可执行`"的反馈，补齐"为什么补不上"的信息。

### 新增

- **`/resonance_equivalence quote [物品]`**：解释单个物品的兑换状态。
  不带参数时看手上物品；输出：是否已学习、ProjectE 原值、本模组单价、当前是否能被 EMC 补上、
  余额、按单价最多可买几件，并附带一句具体原因（未学习 / 无 EMC 定价 / 带 NBT / 余额不足）。
- **计划预览新增"EMC 缺口"行**：当计划里仍有缺料、且该材料本来源"有价可报"时，追加
  `另有 X 点 EMC 缺口（N 种材料）未能补足——余额不足或该物品尚未在转化桌学习`。
  这样"草稿 · 只读"能立刻看出是钱不够还是没学。

### 说明

`草稿 · 只读` 是 RS Integration 对 **计划未完成（`outcome().incomplete()`）** 的显示
（参考代码 `CraftingPlanScreen.java:1560`），不是报错。按本模组 1:1 计价，
出现未完成计划只有两种原因：余额不够某个单价，或该物品没学过 / 没有 EMC 定价。

## 1.0.0

首个可用版本。

- 以玩家个人 EMC 为资源池注册 `RSICraftingMaterialSources` 材料来源
- 严格等价计价（可配置倍率），只兑换已学习且有 EMC 定价的物品
- 物理库存（网络 / 背包 / 玩家背包）优先，仅补差额
- 扣款在 `Reservation#commit()`，未取到料不扣
- 计划预览显示 EMC 补料汇总；`/resonance_equivalence status | selftest`
