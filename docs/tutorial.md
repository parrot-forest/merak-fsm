# 使用教程

作者：zshuo336@gmail.com

本教程使用通用步骤和处理模式，不包含行业服务、账号系统或远程基础设施。代码可直接在对应 examples 模块运行。

## 1. 认识核心对象

| 对象 | 职责 |
| --- | --- |
| `StateMachineDefinition<S>` | 描述状态与转换，不保存某次执行的数据 |
| `StateMachineEngine<S, C>` | 创建实例，接收事件或输入并执行转换 |
| `StateMachineInstance<S, C>` | 保存当前状态、上下文、状态历史和运行状态 |
| `StateMachineRegistry` | 按 machineId 管理定义和引擎 |
| `ActionHandler<C>` | 执行动作并返回输出、上下文更新 |
| `ConditionEvaluator<C>` | 判定转换规则 |
| `PersistenceProvider<S, C>` | 保存和恢复实例 |

状态枚举 `S` 代表流程位置；上下文 `C` 保存输入、计数器和动作结果。示例统一使用 `Map<String, Object>`，以便直接合并输入和动作更新。

## 2. 纯 Java：按事件执行步骤

完整代码：[`CoreExample.java`](../examples/core/src/main/java/merak/fsm/examples/core/CoreExample.java)。

```mermaid
stateDiagram-v2
    [*] --> READY
    READY --> RUNNING: start
    RUNNING --> DONE: finish 且 stepCount >= 2
    RUNNING --> CANCELLED: cancel
    RUNNING --> EXPIRED: handleTimeout
    DONE --> [*]
    CANCELLED --> [*]
    EXPIRED --> [*]
```

构建器中的 `.state(...).initial()` 声明初始状态，`.finalState()` 声明结束状态。`.transition(from, to).event("start")` 只在指定事件到达时参与路由。

```java
var engine = CoreExample.newEngine();
engine.create("steps_001", new HashMap<>());
engine.fire("steps_001", "start", Map.of());
// 规则不满足：停留在 RUNNING
engine.fire("steps_001", "finish", Map.of("stepCount", 1));
// 规则满足：进入 DONE，实例状态为 COMPLETED
var done = engine.fire("steps_001", "finish", Map.of("stepCount", 2));
```

`RecordingHandler` 处理进入 RUNNING 时的 `recordStart` 动作，返回输出和 `started=true` 更新。返回的输出可通过 `TransitionResult.getOutputs()` 读取。

## 3. Spring：用注解描述流程

完整代码位于 [`examples/spring`](../examples/spring)。`@SpringBootApplication` 扫描到 `@Component` 定义类后，库的自动配置会扫描状态与转换，并将引擎注册到 `StateMachineRegistry`。自动配置同时通过 Spring Boot 的 `AutoConfiguration.imports` 元数据声明。

```java
@FSMDefinition(machineId = "tutorial", stateEnum = TutorialState.class)
@Component
public class TutorialDefinition {
    @FSMState(value = "READY", type = StateType.INITIAL)
    void ready() {}

    @FSMTransition(from = "READY", to = "WAITING", event = "start")
    void start() {}
}
```

以上片段展示注解形式，完整定义还需声明 WAITING 和其他目标状态，见示例源码。定义类中的空方法是注解载体，引擎不会调用这些方法作为动作。

```mermaid
stateDiagram-v2
    [*] --> READY
    READY --> WAITING: start
    WAITING --> PROCESSING: evaluate 后 stepCount >= 2
    PROCESSING --> DONE: AUTO
    WAITING --> EXPIRED: handleTimeout
    WAITING --> CANCELLED: cancel
    DONE --> [*]
    EXPIRED --> [*]
    CANCELLED --> [*]
```

`TutorialActions` 是一个 Spring Bean，实现 `ActionHandler<Map<String, Object>>`。它按 `handlerRef` 显式分派动作，所有行为都在本机内存中完成。引擎工厂自动收集处理器 Bean。

```java
StateMachineEngine<TutorialState, Map<String, Object>> engine =
        registry.getEngine("tutorial");
engine.create("tutorial_001", new HashMap<>());
engine.fire("tutorial_001", "start", Map.of());
engine.evaluate("tutorial_001", Map.of()); // @During 将 stepCount 增至 1，继续等待
var done = engine.evaluate("tutorial_001", Map.of()); // 计数为 2，处理后 AUTO 进入 DONE
```

## 4. 选择 fire 或 evaluate

- `fire(instanceId, event, input)`：先合并输入，再按事件和条件寻找转换。无匹配转换时执行 `@During`，本次不会再次按动作结果路由。
- `evaluate(instanceId, input)`：先合并输入并执行 `@During`，再按无事件转换的条件路由。因此规则能够读取此次动作产生的上下文更新。
- `AUTO`：进入状态、完成 `@OnEntry` 后立即转换，不需要下一次外部输入。定义 AUTO 路径时应避免循环。

同一路由入口内，数值较大的转换优先检查。`fire` 只匹配指定事件的转换；`evaluate` 只检查无事件转换。示例将取消转换设为优先级 100，将无事件规则设为 10，用来展示优先级配置；二者通过不同入口触发。

## 5. 动作生命周期

| 注解/定义 | 执行时机 |
| --- | --- |
| `@OnEntry` / `onEntry` | 创建实例或进入对应状态 |
| `@During` / `during` | `evaluate` 时，或 `fire` 没有匹配转换时 |
| `@OnExit` / `onExit` | 离开对应状态 |
| `@OnTransition` / `action` | 转换期间，在退出动作之后、目标进入动作之前 |

进入动作、状态中动作和转换动作的 `contextUpdates` 会合并到 Map；退出动作当前执行后不会合并其返回更新。输出会累积到上下文的 `outputFrames` 与 `outputHistory`，`fire`、`evaluate` 和 `handleTimeout` 会取出并清空本次帧，放入返回结果。`create`、`jumpTo` 返回实例，可从上下文读取动作结果。

`FIXED` 等类型不会自动执行任意 Java 方法。必须注册对应 `ActionHandler`；`@Action(ref = "process")` 中的字符串由处理器自行解释。

## 6. 超时、暂停与恢复

```java
engine.createFrom("steps_expired", CoreExample.Step.RUNNING, new HashMap<>());
// 调用方先根据自己的时钟/调度策略确定已超时，再触发路由：
var expired = engine.handleTimeout("steps_expired");

engine.create("steps_resume", new HashMap<>());
engine.pause("steps_resume");
var resumed = engine.restore("steps_resume"); // PAUSED 实例恢复为 RUNNING
var snapshot = engine.getInstance("steps_resume"); // 读取，不触发恢复
```

状态中的 `timeout` / `timeoutMs` 描述配置；库不会自动启动定时线程，`handleTimeout` 本身不会等待或验证到期时间。示例测试直接调用此入口验证路由，不需要实际等待 30 秒。

`restore` 默认使用内存持久化，不代表进程重启后仍能恢复。需要跨进程恢复时，实现 `PersistenceProvider` 并传给构建器，或在 Spring 中注册为 Bean。

## 7. 条件与扩展

内置规则支持字段比较、数值比较以及 `&&`、`||` 组合，例如 `stepCount >= 2`、`mode == 'FAST'`。这是轻量规则解释器，不是完整的 Java、SpEL 或脚本引擎。复杂条件建议实现 `ConditionEvaluator`。

扩展模型调用时可实现 `LLMGateway`、`PromptResolver`、`ResponseParser`，再通过自定义 `ActionHandler` 或 `ConditionEvaluator` 接入。仅添加 LLM 类型不会自动连接远程服务。

## 8. 验证教程

在根目录运行：

```bash
mvn -s .mvn/public-settings.xml verify
```

教程测试覆盖规则不满足时停留、动作更新、暂停恢复、超时和取消分支，以及 Spring 实际自动配置、注解扫描和 AUTO 完成路径。
