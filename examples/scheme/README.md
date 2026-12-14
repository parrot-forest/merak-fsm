# merak-fsm Scheme 配置与 `+datum` 示例

本目录提供 `merak-fsm` 基于 Scheme 同像性（代码即数据）的两级配置示例：

| 文件 | 安全级别 | 加载 API | 说明 |
|---|---|---|---|
| [order-flow.sexp](order-flow.sexp) | `L0 DATA_ONLY` | `SchemeFsmConfigLoader.loadDatum(...)` | 纯静态 S-Expr 数据定义，零 `eval`，通过 `scheme-ast` 内联守卫条件与动作 AST |
| [order-flow-dsl.ss](order-flow-dsl.ss) | `L1 RESTRICTED_PURE` | `SchemeFsmConfigLoader.evalConfig(...)` | 受限纯计算配置 DSL，用辅助函数批量生成审批流水线状态转换，支持 `snapshot(...)` 生成确定性 SHA-256 审计快照 |
| [host-drive-fsm.ss](host-drive-fsm.ss) | `L3`（纯 Scheme 宿主） | `MerakFsmSchemeLauncher` | 纯 Scheme 宿主脚本：直接 `(import (rnrs) (merak fsm))` 定义状态机、创建实例并触发 `PAY` → `SHIP` 转换 |

## Java 加载示例

```java
try (SchemeFsmRuntime rt = new SchemeFsmRuntime()) {
  // 1. L0 纯数据加载（零代码求值）
  StateMachineDefinition<DynamicState> orderDef =
      SchemeFsmConfigLoader.loadDatum(Path.of("examples/scheme/order-flow.sexp"), rt);

  // 2. L1 受限纯计算 DSL + 确定性 SHA-256 审计快照
  String dsl = Files.readString(Path.of("examples/scheme/order-flow-dsl.ss"));
  SchemeFsmConfigLoader.CanonicalSnapshot snap =
      SchemeFsmConfigLoader.snapshot("order-flow-dsl.ss", dsl, EngineSecurityPolicy.restrictedPure());
  System.out.println("Snapshot SHA-256 = " + snap.sha256());

  StateMachineDefinition<DynamicState> approvalDef =
      SchemeFsmConfigLoader.evalConfig("order-flow-dsl.ss", dsl, EngineSecurityPolicy.restrictedPure(), rt);
}
```

## Parrot Wire 1.0 `+datum` 调用示例

通过 `/user/merak-fsm` 接收 `bin:merak.fsm.Fire#v1+datum` 请求（对称返回 `bin:merak.fsm.FireResult#v1+datum`）：

```scheme
((machine . "order-flow")
 (instanceId . "ord-9001")
 (event . "PAY")
 (payload . ((amount . 199) (currency . "USD"))))
```

详见 [merak-fsm Scheme 集成设计文档](../../docs/SCHEME-INTEGRATION-DESIGN.md)。
