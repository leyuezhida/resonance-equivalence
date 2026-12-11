# 共振等价 测试与验收记录

目标环境：`D:\我的世界\服务器包\.minecraft\versions\Infinite Random III 百日创世-诸神黄昏-最终版`
（Forge 1.20.1-47.4.16 + 187 个模组，含 ProjectE 1.0.1、RS Integration 1.6.2）

## E1 真实整合包加载（自动化，已通过）

`logs/latest.log`：

```
[共振等价] 已注册 EMC 材料来源 (source=true, planSummary=true)，
池=resonance_equivalence:player_emc，计价倍率=1.0
```

`source=true` / `planSummary=true` 分别对应
`RSICraftingMaterialSources.register` 与 `RSIPlanExtensions.register` 的返回值，
说明两条扩展点都真正挂上了（不是"注册了但被占用"）。

## E2 全链路自检（游戏内命令，全部 PASS）

执行：`/resonance_equivalence selftest`
证据：`test-evidence/E2-selftest-all-pass.png`

| 用例 | 结论 | 说明 |
|------|------|------|
| 材料来源已注册到 RS Integration | PASS | `Integrations.registered()` |
| 已学习且可定价的物品数 > 0 | PASS | 当前 322 项（报价表构建成功） |
| snapshot 报价数 > 0 | PASS | 322 条 offer，均来自已学知识 + ProjectE 定价 |
| snapshot 余额与玩家 EMC 一致 | PASS | 资源池 `player_emc` 与能力读值一致 |
| reserve 成功 | PASS | `minecraft:birch_leaves`，单价 1 |
| validate 通过 | PASS | 复核知识 + 余额 |
| commit 产出 1 件 | PASS | 实际 1 件 |
| commit 未标记 uncertain | PASS | 走成功路径而非"操作后状态不明" |
| EMC 按报价扣减 | PASS | 23233018 → 23233017（差额恰为单价 1） |
| 未学习物品被拒绝 | PASS | `alexscaves:ancient_leaves` 无知识 → reserve 返回空 |
| EMC 为 0 时不出报价 | PASS | 余额 0 → Snapshot.EMPTY |
| 环境还原 | INFO | EMC 恢复 23233018，撤销临时知识 0 项（6 项种子知识玩家本就已学） |

覆盖了：报价生成、知识过滤、预占、复核、**真实扣款**、物品产出、两个反例、状态还原。

## E3 合成计划预览（真实规划器分配，已通过）

证据：`test-evidence/E3-plan-preview-emc-emcsummary.png`
场景：橡木栅栏（需 3 橡木板；橡木板由橡木原木加工，预计余 1 橡木板）

界面显示：

```
共振等价: 缺料由 EMC 补足 40 点（2 种材料）
消耗现有库存 2 项
  木棍      消耗 2 · 库存 2 · EMC × 4
  橡木原木  消耗 1 · 库存 1 · EMC × 32
```

数字对账（验证"严格等价 1:1"）：

| 材料 | ProjectE 原值 | 数量 | 小计 |
|------|---------------|------|------|
| `minecraft:stick` | 4 | 2 | 8 |
| `minecraft:oak_log` | 32 | 1 | 32 |
| 合计 | | | **40** |

与汇总行的 "40 点" 完全一致 → 计价没有被倍率或取整污染，单价即 EMC 原值。

这条汇总行由 `RSIPlanExtensions.Context#sourceAllocations()` 生成，
即**只有规划器真实分配给我们来源的材料才会出现**，所以它是"规划期真实生效"的证据，
不是模拟文本。

同时说明：
- 进入方式为普通终端合成计划界面，未做特殊处理 → 手动合成入口已覆盖；
- 计划里"缺料"被 EMC 补平，合成按钮可用（当前路线可做 1）。

待确认点：界面把这两条材料列在"消耗现有库存 / 仓储直供"分组下，而分组里的数量
（2、1）恰好等于 EMC 提供的数量。按 RS Integration 的取料顺序
（`ResolutionContext.java:1301` 只在物理库存取完仍有 `remaining` 时才动用扩展来源），
这两条应当是从 EMC 池取的、不是仓库现货。**若确认当时仓库里本就有木棍/原木，
则属于分配优先级问题，需要排查**（见"遗留问题"）。

## 覆盖缺口（声明）

1. **未自动取证"点击合成 → 物品实际注入网络 + EMC 减少"这一步的完整执行链**。
   执行期的 `commit()` 已由 E2 在真实游戏内验证；E3 验证了规划期分配。
   两者之间由 RS Integration 的 `ExtractionLedger` 串联（参考代码 `ExtractionLedger.java:1909`）。
   建议手工点一次"合成"并核对日志中的
   `[共振等价] EMC 补料 ... 余额 A → B` 行，即可闭环。
2. **GUI 自动化驱动不可用**：目标机 Minecraft 为 DPI 不感知窗口，AWT 注入的鼠标坐标被系统
   按缩放比折算后落不到按钮上，因此无法由脚本自动点进世界/点按钮。键盘可用、鼠标不可用，
   属平台限制，非模组问题。
3. 机器自动合成 / 订单终端 / FTB 任务入口未逐一实测，它们与手动终端共用同一
   `CraftingResolver` 与 `RegisteredMaterialSources.capture`（参考代码
   `CraftingResolver.java:1066`、`RegisteredMaterialSources.java:89`），属同一路径。
