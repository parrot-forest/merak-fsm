# Merak FSM

Java 17 的应用内同步有限状态机库，提供平面状态图、条件/事件路由、生命周期动作、受控 AUTO、版本快照和可选 Spring Boot 集成。

作者及联系邮箱：zshuo336@gmail.com。许可证：[Apache-2.0](LICENSE)。

## 模块

| 模块 | Maven 坐标 | 作用 |
| --- | --- | --- |
| `merak-fsm-core` | `io.github.parrot-forest:merak-fsm-core` | 校验、执行、规则、上下文/存储 SPI 与内存实现 |
| `merak-fsm-spring` | `io.github.parrot-forest:merak-fsm-spring` | 注解扫描、严格配置绑定、按机器装配 |
| `merak-fsm-scheme` | `io.github.parrot-forest:merak-fsm-scheme` | Scheme (`parrot-scheme-jvm`) 双向集成、L0/L1 `SchemeFsmConfigLoader` 与 `scheme-ast` 内联动作/条件 |
| `merak-fsm-parrot` | `io.github.parrot-forest:merak-fsm-parrot` | Parrot Wire 1.0 多语言联邦组件（`/user/merak-fsm`，支持 JSON 与 `+datum` 双协议） |
| `examples/core` | `io.github.parrot-forest:merak-fsm-example-core` | 纯 Java 中立步骤示例 |
| `examples/spring` | `io.github.parrot-forest:merak-fsm-example-spring` | Spring 中立步骤示例 |
| `examples/scheme` | — | [Scheme L0 `.sexp` 与 L1 `.ss` 状态机配置示例](examples/scheme/README.md)（详见 [Scheme 集成设计](docs/SCHEME-INTEGRATION-DESIGN.md)） |

版本：`1.0.0`。项目 Java 包均位于 `merak.fsm` 下。优化版本包含行为变更，升级前请阅读 [迁移说明](docs/MIGRATION.md)。

## 构建与运行

需要 JDK 17+。Maven Wrapper 固定 Maven 3.9.9，首次运行需要下载公开制品。先检查 `./mvnw -v` 实际使用的 Java；macOS 可在当前终端选择：

```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 17)
./mvnw -s .mvn/public-settings.xml -Pquality verify
./mvnw -s .mvn/public-settings.xml install
./mvnw -s .mvn/public-settings.xml -pl examples/core exec:java
./mvnw -s .mvn/public-settings.xml -pl examples/spring exec:java
```

两个示例成功后显示 `DONE`。项目不依赖私有仓库、远程配置中心、外部数据库或模型服务。也可使用符合版本要求的本机 Maven。

## 引入

```xml
<dependency>
    <groupId>io.github.parrot-forest</groupId>
    <artifactId>merak-fsm-core</artifactId>
    <version>1.0.0</version>
</dependency>
```

Spring Boot 应用将 artifactId 换为 `merak-fsm-spring`，会传递引入核心库。

## 最小用法

以下代码放在应用的方法中：

```java
import merak.fsm.core.StateMachineBuilder;
import java.util.Map;

enum Step { READY, DONE }

var engine = StateMachineBuilder.<Step, Map<String, Object>>create("steps", Step.class)
        .state(Step.READY).initial().end()
        .state(Step.DONE).finalState().end()
        .transition(Step.READY, Step.DONE).event("finish").always().end()
        .build();
engine.create("steps_001", Map.of());
var result = engine.fire("steps_001", "event-001", "finish", Map.of());
// result.isCompleted() == true
// 同一 eventId 再次到达：isDuplicate() == true，不重复执行动作。
```

状态值使用枚举。初始 Map 可以不可变，引擎会复制它。默认适配器复制 Map/List/Set 与标准不可变值；可合并更新的上下文应为 Map。自定义 POJO 使用 `ContextAdapter<C>` 明确复制和更新规则。

## 执行保证

- 定义在引擎构建前校验：初始状态、目标、重复标识、规则语法、AUTO 环和所需处理器。运行中的定义与外部 DTO 隔离，路由按状态预索引并预排序。
- 动作返回失败或抛异常会停止后续阶段，实例标记 `FAILED`，返回阶段、原因、已完成动作、已产生输出和上下文更新。已经发生的外部副作用不会自动回滚。
- 同一实例的完整操作通过存储提供者串行执行。内存实现使用固定数量的条带锁、原子创建和版本检查，返回独立快照。
- 终态保持不变；普通跳转不能重开终态。`reopen(id, target, reason)` 是显式的恢复/管理操作，重复副作用风险由调用方处理。
- AUTO 采用有预算的迭代推进，不进行无界递归。普通调用返回原始起点、最终状态及完整微步路径。
- 输出从 `TransitionResult.getOutputs()`、创建/跳转返回实例的 `getOutputs()` 读取。持久化历史在 `instance.getOutputHistory()`，业务 Map 不保存运行时输出字段。
- 提供 eventId 的调用保留最近的去重 ID；默认窗口 256 条，窗口之外不承诺去重。没有 eventId 的调用不能跨重试识别重复事件。
- 历史、输出历史与内存实例数量有上限。达到实例容量后创建明确失败，应用可删除不再需要的终态实例。

## 时间与可观测性

状态超时保存为 `enteredAt` 与 `deadline`。`handleTimeout` 在截止时间前不会推进；可传入定时消息捕获的版本和状态，拒绝过期投递。默认没有后台调度线程，应用需自行调度和在快照变化后重新核对定时信号。

`completionDelay` 返回 `outputAvailableAt` 可用时间提示，不阻塞调用线程，也不承诺消息送达。可通过 `Clock` 注入测试时间。

`ExecutionListener` 接收提交后的不可变执行事件，可接入指标和追踪；观察时间不包含锁等待和快照加载，观察者应保持轻量。`contextUpdateCallback` 接收更新后的上下文副本。动作和观察者中应避免同步嵌套执行其他状态机变更；嵌套变更会被拒绝，应在操作完成后投递后续事件。

## Spring 配置

以下配置均实际影响内存默认装配或执行预算：

```yaml
fsm:
  enabled: true
  max-auto-steps: 128
  max-history: 1000
  max-output-history: 1000
  max-event-ids: 256
  max-instances: 10000
```

未知配置会使启动失败。外部存储通过 `PersistenceProvider` Bean 注入，或用 `FSMPersistenceBinding` 按机器绑定独立存储；自定义 POJO 可用 `FSMContextBinding` 注册机器 ID、上下文类型和适配器。处理器/求值器可声明 `supportedMachineIds()`，相同类型的不同处理器通过 `handlerId`/引用解析，重复身份或歧义会在启动时失败。

## 持久化和产品边界

默认内存实现不支持进程重启恢复。外部适配器必须实现原子快照读写、创建和 compare-and-set；**跨进程执行还必须覆盖整个操作的独占协调与 fencing**。默认接口锁仅保护共享同一个提供者对象的线程。模型指纹不一致的旧快照拒绝执行，需要显式迁移。

本库不提供分布式事务、Outbox 服务、可靠任务重试、持久定时服务或完整 Statecharts/BPMN。模型接口也不自动连接 LLM；LLM、AGENT、FLOW、COMPOSITE 需提供处理器/求值器。标准 NOOP 可以直接使用。

详细契约与扩展步骤见 [使用教程](docs/tutorial.md)、[持久化说明](docs/PERSISTENCE.md)、[优化与验证记录](docs/REMEDIATION.md)、[发布与维护](docs/RELEASING.md)。
