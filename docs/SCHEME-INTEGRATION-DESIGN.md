# Merak FSM × parrot-scheme-jvm 双向集成架构与技术设计方案

- **所属仓库**：`parrot-forest/merak-fsm`（作者：`zshuo336`）
- **目标版本**：Merak FSM `1.0.0-SNAPSHOT`（Java 17）× `parrot-scheme-jvm` `0.2.8`（Java 11+）
- **核心前提**：**零侵入 `parrot-scheme-jvm`** 与 **零侵入 `merak-fsm-core`**——所有集成代码收敛在新增可选模块 `merak-fsm-scheme` 中。
- **延伸阅读**：
  - 与 Parrot 多语言联邦（Rust / JVM / Scheme / Merak / Merak-FSM / Erlang / Python 七方互操作）及 `merak-fsm-parrot` 组件接入方案见 `merak/docs/PARROT-POLYGLOT-INTEGRATION-DESIGN.md`。
  - 语言与 VM 级 L0–L3 分级安全、`EngineSecurityPolicy`（字节码指令/原语白名单）与 S-Expr 1.0 规范见 `parrot-scheme-jvm/docs/ENGINE-SECURITY-AND-DATA-PROTOCOL.md`；应用层配置 DSL、Wire `+datum` 双协议与 `/user/merak-eval` 组件见 `merak/docs/SCHEME-DATA-AND-CONFIG-DESIGN.md`。

---

## 1. 可行性结论与架构定位

`merak-fsm-core` 天生具备极其干净的 SPI 扩展点（`ActionHandler<C>`、`ConditionEvaluator<C>`、`ContextAdapter<C>`、`ExecutionListener`），而 `parrot-scheme-jvm` 原生提供 `NativeLibrary`（同步 + 异步）与 `Engine` 嵌入 API。两者天然契合：

| 需求 | 是否可行 | 实现方式 | 是否需要改 `parrot-scheme-jvm` |
|---|---|---|---|
| **纯 Scheme 调用 Merak FSM**（作为 Scheme 库） | **完全可行** | 通过 `NativeLibrary("merak fsm", [1], ...)` 导出 `(import (merak fsm))` | **不需要** |
| **FSM 的 Action / Condition 用 Scheme 实现** | **完全可行** | 实现 `SchemeActionHandler<C>`（`ActionHandler<C>` SPI）与 `SchemeConditionEvaluator<C>`（`ConditionEvaluator<C>` SPI） | **不需要** |
| **Scheme 触发 FSM → FSM 执行 Scheme Action 双向闭环** | **完全可行** | 异步 `NativeLibrary.Function.asynchronous` 挂起 + 独立子 `Engine` 工作线程执行，严格避开 `IN_CALL` 重入与 FSM 嵌套变更限制 | **不需要** |

### 单向依赖拓扑

```mermaid
flowchart LR
    PSJ["parrot-scheme-jvm (core)<br/>Engine / NativeLibrary / Value / ResourceLimits"]
    CORE["merak-fsm-core<br/>StateMachineEngine / ActionHandler / ConditionEvaluator"]
    SCH["merak-fsm-scheme (新增模块)<br/>MerakFsmSchemeLibrary + SchemeActionHandler + SchemeConditionEvaluator"]
    SPR["merak-fsm-spring (可选自动装配)"]

    SCH -->|"单向依赖"| PSJ
    SCH -->|"单向依赖"| CORE
    SPR -.->|"可选自动发现"| SCH
```

---

## 2. 模块规划（`merak-fsm/merak-fsm-scheme`）

在 `merak-fsm` 根 `pom.xml` 中新增独立模块：

- **路径**：`merak-fsm/merak-fsm-scheme`
- **Maven 坐标**：`merak.fsm:merak-fsm-scheme:1.0.0-SNAPSHOT`
- **Java 包名**：`merak.fsm.scheme`
- **依赖**：
  - `merak.fsm:merak-fsm-core`
  - `parrot.lang.scheme:parrot-scheme-jvm:0.2.8`

### 核心类职责划分

| 类名 | 职责 |
|---|---|
| `MerakFsmSchemeLibrary` | 构造 `NativeLibrary("merak fsm", [1], functions)`，向 Scheme 暴露状态机定义、实例创建、`fire`、快照查询与 `handleTimeout` |
| `FsmHandleRegistry` | 用不透明 `Value.HostReference` 托管 `StateMachineEngine` 句柄，防止越权与泄漏 |
| `FsmSchemeCodec` | `Map<String, Object>` / `ActionResult` / `ConditionResult` / `TransitionResult` 与 Scheme `Value`（Alist / List / Number / String / Boolean）双向转换 |
| `SchemeActionHandler<C>` | 实现 `merak.fsm.spi.ActionHandler<C>`，将触发的 Action 执行逻辑委托给 Scheme 脚本 |
| `SchemeConditionEvaluator<C>` | 实现 `merak.fsm.spi.ConditionEvaluator<C>`，将状态流转守卫条件委托给 Scheme 谓词脚本 |
| `SchemeScriptRegistry` | 管理按 `handlerId` / `actionRef` 索引的 Scheme 源码与 `Engine.CompiledProgram` 预编译缓存 |
| `SchemeFsmRuntime` | 管理独立工作线程（或虚拟线程）上的受控子 `Engine` 执行、指令预算（`ResourceLimits`）与超时取消 |
| `MerakFsmSchemeLauncher` | 轻量零 Java 启动器：自动注入 `(merak fsm)` 库，直接运行纯 `.ss` 状态机应用 |

---

## 3. 方向一：用 Scheme 实现 FSM 的 Action 与 Condition

### 3.1 `SchemeActionHandler<C>`（接入 `ActionHandler<C>` SPI）

- **匹配方式**：
  - `supportedType()`：可绑定到自定义/扩展 `ActionType`（或在现有 `ActionType` 中通过 `actionRef` / `handlerId` 路由，如 `actionRef = "scheme:charge-order"`）。
  - `supportedMachineIds()`：支持按机器 ID 白名单隔离。
- **Scheme 侧 Action 脚本契约**：

```scheme
(import (rnrs))

;; 约定导出函数：(execute-action action-meta ctx)
;;   action-meta : alist，包含 action-id / action-ref / params
;;   ctx         : alist，当前状态机上下文副本（不可直接原地修改原对象）
;; 返回值：alist，声明成功/失败、上下文增量更新与业务输出
(define (execute-action action-meta ctx)
  (let* ((amount (cdr (assoc 'amount ctx)))
         (limit  (cdr (assoc 'limit (cdr (assoc 'params action-meta))))))
    (if (<= amount limit)
        `((ok . #t)
          (context-updates . ((charged . #t) (charged-amount . ,amount)))
          (outputs . (((type . "receipt") (amount . ,amount)))))
        `((ok . #f)
          (error . "amount-exceeds-limit")))))
```

- **语义严格对齐 `merak-fsm-core` 执行保证**：
  - `ok = #t` → 返回 `ActionResult.success(outputs, contextUpdates)`；
  - `ok = #f` 或 Scheme 抛出未捕获异常 / 超出指令预算 → 返回 `ActionResult.failure(reason)`，由 `merak-fsm-core` 按既有契约停止后续阶段并将实例标记为 `FAILED`；
  - 每次执行前对 `ctx` 做不可变快照转换，确保与 `merak-fsm-core` 的副本隔离语义 100% 一致。

### 3.2 `SchemeConditionEvaluator<C>`（接入 `ConditionEvaluator<C>` SPI）

```scheme
(import (rnrs))

;; 约定导出函数：(evaluate-condition cond-meta ctx) -> boolean 或 ((matched . #t/#f) (reason . "..."))
(define (evaluate-condition cond-meta ctx)
  (let ((score (cdr (assoc 'risk-score ctx))))
    `((matched . ,(< score 80))
      (reason  . ,(if (< score 80) "low-risk" "high-risk")))))
```

---

## 4. 方向二：纯 Scheme 调用 Merak FSM（`(import (merak fsm))`）

### 4.1 `(merak fsm)` 原语清单

| Scheme 原语 | 类型 | 说明 |
|---|---|---|
| `(fsm-define spec-alist)` | 同步 | 用纯 Scheme Alist 定义状态（initial/normal/final）、转换（from/to/event/condition/action）并构建 `StateMachineEngine`（动态枚举/字符串状态适配器） |
| `(fsm-lookup machine-id)` | 同步 | 查找宿主（如 Spring Boot）已注册的 `StateMachineEngine` |
| `(fsm-create engine instance-id init-ctx)` | 同步 | 创建状态机实例，返回初始快照 Alist |
| `(fsm-fire engine instance-id event-id event-name payload)` | **异步** | 挂起当前 Fiber，异步推进状态机并返回 `TransitionResult` Alist（含 `completed`、`duplicate`、`from-state`、`to-state`、`outputs`、`context`） |
| `(fsm-get engine instance-id)` | 同步 | 查询当前实例快照（`state`、`version`、`status`、`context`、`outputs`） |
| `(fsm-handle-timeout engine instance-id expected-version expected-state)` | **异步** | 触发受版本保护的超时推进 |
| `(fsm-reopen engine instance-id target-state reason)` | **异步** | 显式管理恢复终态实例 |

### 4.2 纯 Scheme 定义并驱动 FSM 示例

```scheme
(import (rnrs)
        (merak fsm))

(define order-fsm
  (fsm-define
    '((id . "order-flow")
      (states . ((INIT . initial) (PAID . normal) (DONE . final)))
      (transitions .
        (((from . INIT) (to . PAID) (event . "pay")
          (condition . ((type . scheme) (script . "conditions/check-risk.ss")))
          (action    . ((type . scheme) (script . "actions/charge.ss"))))
         ((from . PAID) (to . DONE) (event . "ship")))))))

(fsm-create order-fsm "ord-001" '((amount . 120) (risk-score . 20)))

(let ((res (fsm-fire order-fsm "ord-001" "evt-001" "pay" '((channel . "card")))))
  (display res)
  (newline))
```

---

## 5. 关键技术细节与双重约束对齐

### 5.1 同时满足 `NativeLibrary.IN_CALL` 与 `merak-fsm` 禁止嵌套变更

本集成必须同时遵守两个框架的硬约束：
1. **`parrot-scheme-jvm` 约束**：`NativeLibrary` 禁止在同步回调内于同一线程重入 `Engine.evaluate`（`IN_CALL` 守卫）。
2. **`merak-fsm-core` 约束**：文档明确要求「动作和观察者中禁止同步嵌套执行其他状态机变更，嵌套变更会被拒绝」。

**架构解法**：
- `(fsm-fire ...)`、`(fsm-handle-timeout ...)`、`(fsm-reopen ...)` 全部使用 **`NativeLibrary.Function.asynchronous`**，外层 Scheme Fiber 通过 `PendingToken` 挂起并离开 `IN_CALL` 边界；
- `StateMachineEngine.fire(...)` 在独立工作线程执行；当触发 `SchemeActionHandler` 时，**在独立的、不注入 `(merak fsm)` 写原语的受限子 `Engine` 中执行**——从根源上杜绝 Action 内部同步嵌套调用 `fsm-fire`！
- 如果 Action 需要触发后续事件，只需在返回的 `outputs` 中声明后续事件，由外层调用方或消息队列在当前 `fire` 提交完成后异步投递。

### 5.2 Spring Boot 自动装配（可选）

当应用同时引入 `merak-fsm-spring` 与 `merak-fsm-scheme` 时，可通过 `@AutoConfiguration` 自动注册：
- `SchemeScriptRegistry`（支持从 `classpath:fsm-scripts/*.ss` 预加载并预编译 `CompiledProgram`）
- `SchemeActionHandler<Map<String, Object>>` 与 `SchemeConditionEvaluator<Map<String, Object>>` Bean
- 可配置的 `fsm.scheme.instruction-budget`、`fsm.scheme.timeout-ms`、`fsm.scheme.max-compiled-scripts` 预算项。

---

## 6. 与 `merak` 的协同（统一 Scheme 编排）

因为 `NativeLibrary` 支持同时传入多个库：

```java
new Engine(io, Map.of(), List.of(merakLib, merakFsmLib), limits);
```

同一份纯 Scheme 脚本可以同时 `(import (rnrs) (merak) (merak fsm))`：
- 用 `merak-fsm` 管理业务状态机与幂等流转；
- 用 `merak` 编排复杂 DAG 任务图与 Agent 工具调用；
- 两者内部的节点与动作又都能用纯 Scheme 编写，且全程**零修改 `parrot-scheme-jvm`**。

---

## 7. 分阶段实施路线

1. **F1（SPI 接入）**：创建 `merak-fsm-scheme`，实现 `FsmSchemeCodec`、`SchemeScriptRegistry`、`SchemeActionHandler`、`SchemeConditionEvaluator` 及单元测试（含失败回滚与指令预算耗尽测试）。
2. **F2（Scheme 库与异步 `fire`）**：实现 `FsmHandleRegistry`、`MerakFsmSchemeLibrary`（`NativeLibrary.Function.asynchronous`），验证 `Scheme → fsm-fire → SchemeActionHandler` 闭环及嵌套变更拒绝测试。
3. **F3（零 Java 启动器与 Spring 集成）**：提供 `MerakFsmSchemeLauncher`、`merak-fsm-spring` 可选自动装配及端到端示例。
