# 共振等价 架构说明

## 1. 目标

让「共振存储」（RS Integration）的递归合成在缺料时，按 ProjectE 原价 EMC 从发起合成的玩家身上兑换
**该玩家已学习**的物品，用来补齐差额。

## 2. 模块划分

| 模块 | 类 | 职责 |
|------|----|------|
| 装配 | `Integrations` | 依赖检测 → 注册材料来源与计划装饰；缺依赖时静默禁用 |
| 配置 | `REConfig` | `config/resonance_equivalence-common.toml`，全部访问器带默认值回落 |
| ProjectE 访问层 | `ProjectEBridge` | 唯一的 ProjectE API 入口（能力 / EMC 值 / 计价） |
| 报价缓存 | `EmcQuotes` | 按玩家的"已学习可定价物品"清单，事件驱动失效 |
| 材料来源 | `EmcMaterialSource` | `snapshot` 报价、`reserve` 预占、`commit` 扣 EMC 并产出物品 |
| 计划装饰 | `EmcPlanSummary` | 在合成计划预览里显示本次 EMC 补料汇总 |
| 诊断/取证 | `SelfTest` / `ResonanceCommand` / `AutoTest` | 真实存档内的全链路自检 |

## 3. 游戏侧接缝清单（逐条带出处）

被调用方均来自 `rs_integration-1.6.2.jar` / `ProjectE-1.20.1-PE1.0.1.jar` 的反编译参考源。

| # | 类型 / 成员 | 用途 | 参考代码出处 |
|---|-------------|------|--------------|
| S1 | `com.huanghuang.rsintegration.api.RSICraftingMaterialSources#register(ResourceLocation, RSIPlanExtensions.Source, RSICraftingMaterialSources.Source)` | 注册材料来源（幂等，`putIfAbsent`） | `RSICraftingMaterialSources.java:20` → `crafting/RegisteredMaterialSources.java:41` |
| S2 | `RSICraftingMaterialSources.Source#snapshot(Context)` | 规划期报价：`balances` + `offers` | `RSICraftingMaterialSources.java:146`；采集点 `crafting/RegisteredMaterialSources.java:89-131` |
| S3 | `RSICraftingMaterialSources.Source#reserve(Context, Allocation, List<Allocation>)` | 执行前预占某一段物料 | `RSICraftingMaterialSources.java:148`；调用点 `crafting/ExtractionLedger.java:855` |
| S4 | `RSICraftingMaterialSources.Reservation#validate()/commit()/release()` | 取料前复核 / 实际扣款产出 / 回滚 | `RSICraftingMaterialSources.java:116-122`；调用点 `ExtractionLedger.java:1389`（validate）、`ExtractionLedger.java:1909`（commit）、`ExtractionLedger.java:896`（release） |
| S5 | `RSIPlanExtensions#register(ResourceLocation, Provider)` | 注册计划装饰（预览汇总） | `RSIPlanExtensions.java:16` → `crafting/plan/PlanExtensionState.java:32` |
| S6 | `RSIPlanExtensions.Context#sourceAllocations()` | 计划中真实使用到的扩展材料明细 | `RSIPlanExtensions.java:104`；填充点 `PlanExtensionState.java:104-117` |
| S7 | `RegisteredMaterialSources.StockSnapshot` 语义：`Offer.unitCost` 与 `balances` 单位一致，`Budget.available = min(limit, balance / cost)` | 计价模型 | `crafting/RegisteredMaterialSources.java:226-231` |
| S8 | `ResolutionContext#takeExtension` 在物理来源之后才补差额；`isNoRecipe` 分支同样先尝试扩展来源 | "缺料补足"与"不可合成成品直接兑换"两条路 | `crafting/ResolutionContext.java:1042-1050`、`1301-1309`、`crafting/CraftingResolver.java:1593-1604` |
| S9 | `ExtractionLedger#extractRegistered` 要求 `Extraction.items()` 的 StackKey 与预占一致、数量不超过预占量 | 产出格式契约 | `crafting/ExtractionLedger.java:1908-1941` |
| P1 | `PECapabilities#KNOWLEDGE_CAPABILITY` | 玩家 EMC / 知识能力 | `api/capabilities/PECapabilities.java:21` |
| P2 | `IKnowledgeProvider#getEmc()/setEmc(BigInteger)/hasKnowledge(ItemInfo)/syncEmc(ServerPlayer)` | 读余额、扣款、校验已学习、同步客户端 | `api/capabilities/IKnowledgeProvider.java:26,41,46,48,52` |
| P3 | `IEMCProxy.INSTANCE#getValue(ItemInfo)` | 物品 EMC 原价 | `api/proxy/IEMCProxy.java:62` |
| P4 | `PlayerKnowledgeChangeEvent#getPlayerUUID()` / `EMCRemapEvent` | 报价缓存失效 | `api/event/PlayerKnowledgeChangeEvent.java:16`、`api/event/EMCRemapEvent.java` |

## 4. 数据流

```
玩家在终端发起合成
      │
      ▼
rs_integration 规划（CraftingResolver）
      │  RegisteredMaterialSources.capture(context)
      ▼
EmcMaterialSource.snapshot()
      │  balances: {resonance_equivalence:player_emc -> 玩家 EMC}
      │  offers:   [已学习且有 EMC 定价的物品 × 单价]
      ▼
物理库存（网络 / 背包 / 玩家背包）先满足需求
      │
      ▼
差额交给扩展来源（RegisteredMaterialSources.Budget 记账）
      │
      ▼
执行阶段 ExtractionLedger
      │  reserve() → validate() → commit()
      ▼
commit(): 扣 EMC（setEmc + syncEmc）→ 返回 ItemStack 组
```

## 5. 关键设计取舍

1. **为什么挂在"存储网络"开关上**：RSI 的 `RSIPlanExtensions.Source` 枚举只有
   `INVENTORY / STORAGE_NETWORK / BACKPACKS` 三档，没有 API 可以新增独立开关。
   本来源语义上是"网络之外的补充来源"，因此跟随 `STORAGE_NETWORK` 档位生效。
2. **为什么扣款放在 commit**：`reserve/validate` 只读校验，规划期与执行期之间玩家可能已经花掉 EMC；
   在 `commit` 真实扣款可以保证"没拿到物品就不扣钱"。`validate` 不通过时 RSI 会走
   `material_quote_changed` 让玩家重新规划，不会静默吞掉。
3. **为什么报价缓存**：项目里已学习物品可达上千条，`snapshot` 在规划与预览里会被反复调用。
   缓存 `(模板, 单价)` 列表，仅在学习/遗忘、EMC 映射重载、配置重载、登出时失效。
4. **为什么默认排除带 NBT 的物品**：`RegisteredMaterialSources.capture` 用
   `StackKey(item, CanonicalNbt)` 做去重，同一个 `(item, nbt)` 出现两次会抛
   "duplicate variant" 并整体丢弃该来源。默认只兑换无 NBT 的标准形态最稳妥；
   需要时可用 `include_nbt_items=true` 打开（内部仍按 `(item, nbt)` 去重）。
5. **为什么 commit 里做差额校验**：若扣款瞬间余额不足，返回 `uncertain=true` 的空产出，
   让 RSI 走"操作后状态不明"的诊断路径，而不是伪装成功导致吞物品。

## 6. 兼容边界

- 只在 `projecte` 与 `rs_integration` 同时加载时注册；缺任一依赖时保持静默（日志警告一次）。
- 不修改游戏本体、不注入 mixin、不触碰反作弊。
- 对 rs_integration 的依赖全部限定在公开 `api` 包（`RSICraftingMaterialSources`、`RSIPlanExtensions`）。
- 对 ProjectE 的依赖全部限定在公开 `api` 包（`PECapabilities`、`IKnowledgeProvider`、`IEMCProxy`、事件）。
- 上游版本升级时，按第 3 节接缝表逐条复核即可定位受影响点。
