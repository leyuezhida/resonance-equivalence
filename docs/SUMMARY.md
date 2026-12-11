# 交付总结

## 章程达成对照

| 章程条款 | 达成情况 | 证据 |
|----------|----------|------|
| 命名：模组名"共振等价"，`modId=resonance_equivalence` | 达成 | `META-INF/mods.toml`、游戏内显示名"共振等价 / Resonance Equivalence" |
| 作用：共振存储在缺料时消耗 EMC 获取缺少的已学习物品 | 达成 | `E2` 自检（322 条报价、真实扣款）、`E3` 计划预览（缺料补足 40 点） |
| 理想效果 1：缺料由 EMC 补足，合成不再因缺料中断 | 达成 | `E3`：橡木栅栏计划的木棍/原木缺口被 EMC 补平 |
| 理想效果 2：只兑换"已学习"物品 | 达成 | `E2`"未学习物品被拒绝" PASS |
| 理想效果 3：严格等价（1:1） | 达成 | `E3` 数字对账：4×2 + 32×1 = 40，与汇总行一致 |
| 理想效果 4：物理库存优先，只补差额 | 达成（实现层） | `ResolutionContext.java:1301` 仅剩差额才用扩展来源；`E3` 待你确认库存实况 |
| 理想效果 5：确认前可知花费 | 达成 | `E3` 预览汇总行 + 材料行 `EMC × 单价` |
| 兼容边界：不修改游戏本体、不注入 mixin | 达成 | 仅走两个模组的公开 `api` 包 |
| 兼容边界：缺依赖时静默禁用 | 达成 | `Integrations` 依赖检测分支 + 日志警告 |
| 交付形态：可放进 `mods/` 直接加载 | 达成 | `E1` 真实整合包加载 + 注册成功 |

## 架构决策（三条关键）

1. **接缝选 `RSICraftingMaterialSources` 而不是补丁合成器**：这是 RSI 为第三方材料来源准备的公开扩展点，
   报价模型（资源池 + 单价）天然对应 EMC，且规划/执行两侧都被上游正确调用
   （`RegisteredMaterialSources.capture` / `ExtractionLedger.extractRegistered`）。
2. **扣款只在 `commit()`**：规划期与执行期之间玩家可能已经花掉 EMC；放在 `commit` 才能保证"没拿到料不扣钱"。
   `validate()` 失败会触发上游 `material_quote_changed`，玩家重新规划，不会静默吞物品。
3. **报价按玩家缓存 + 事件失效**：322+ 条知识的重复构建代价高；缓存 `(模板, 单价)`，
   在学习/遗忘（`PlayerKnowledgeChangeEvent`）、EMC 重映射（`EMCRemapEvent`）、配置重载、登出时失效。

## 遗留问题

1. **执行期端到端未自动取证**：规划分配（E3）与 `commit` 扣款（E2）都已验证，但"点击合成按钮 →
   物品入网络 + EMC 减少"这一条没有留自动证据。建议手工合成一次并核对日志
   `[共振等价] EMC 补料 ... 余额 A → B`。
2. **E3 的库存归属待确认**：若当时仓库里确实已有木棍/橡木原木，而规划仍从 EMC 取料，
   则说明分配优先级需排查（理论上不该发生，参考代码是物理优先）。
3. **带 NBT 物品默认不兑换**（`include_nbt_items=false`）。原因：RSI 用
   `StackKey(item, CanonicalNbt)` 去重，重复变体会导致整个来源被丢弃；需要时可开启。
4. **EMC 来源跟随"存储网络"开关**：RSI 的三档开关没有 API 可扩展，语义上 EMC 是网络的补充来源。
5. **机器/订单/任务入口未逐一实测**，但它们与手动终端共用同一解析与采集路径。

## 证据索引

| 编号 | 内容 | 位置 |
|------|------|------|
| E1 | 真实整合包加载与两条扩展点注册成功 | `logs/latest.log`（原文见 TEST-REPORT） |
| E2 | 全链路自检全部 PASS（12 项） | `test-evidence/E2-selftest-all-pass.png` |
| E3 | 合成计划预览 EMC 汇总 + 单价对账 | `test-evidence/E3-plan-preview-emc-emcsummary.png` |
| — | 启动过程日志 | `test-evidence/launch-console.log` |

## 交付物

| 文件 | 说明 |
|------|------|
| `dist/resonance_equivalence-1.20.1-1.0.0.jar` | 成品模组（39 KB），放进 `mods/` 即用 |
| `README.md` | 安装、配置、命令、行为细节、排查 |
| `docs/ARCHITECTURE.md` | 模块划分、接缝清单（逐条带出处）、数据流、设计取舍 |
| `docs/TEST-REPORT.md` | 测试用例与结论、覆盖缺口声明 |
| `docs/SUMMARY.md` | 本文件：章程对照、决策、遗留问题 |
| `resonance_equivalence/` | 完整可构建工程（`gradle build` 复现） |
