# 使用教程

作者：zshuo336@gmail.com

所有示例使用通用步骤、本机动作和内存存储。没有账号、行业服务、数据库或远程模型依赖。

## 1. 核心对象

| 对象 | 职责 |
| --- | --- |
| StateMachineDefinition | 定义草稿；在引擎构建前集中校验，内部使用隔离副本 |
| StateMachineBuilder | 构造状态、转换、适配器、执行预算和引擎 |
| TransitionRouter | 使用预索引、预排序的状态转换候选 |
| StateMachineEngine | 串行执行实例操作、处理失败、聚合结果并提交版本快照 |
| StateMachineInstance | 状态、上下文、版本、截止时间及有上限的历史 |
| ActionHandler / ConditionEvaluator | 应用动作和条件扩展 |
| ContextAdapter | 复制与更新自定义上下文 |
| PersistenceProvider | 一致快照、原子创建、条件提交和执行协调 |

## 2. 纯 Java 示例

完整代码：[`CoreExample.java`](../examples/core/src/main/java/merak/fsm/examples/core/CoreExample.java)。

```mermaid
stateDiagram-v2
    [*] --> READY
    READY --> RUNNING: start
    RUNNING --> DONE: finish 且 stepCount >= 2
    RUNNING --> CANCELLED: cancel
    RUNNING --> EXPIRED: deadline 到期且收到有效超时调用
```

```java
var engine = CoreExample.newEngine();
engine.create("steps_001", Map.of());
engine.fire("steps_001", "start-event", "start", Map.of());
engine.fire("steps_001", "first-attempt", "finish", Map.of("stepCount", 1)); // 不转换
var done = engine.fire("steps_001", "second-attempt", "finish", Map.of("stepCount", 2));
// done.isCompleted() == true
```

事件 ID 与事件名不同：事件名决定候选转换；事件 ID 标识一次业务输入，用于有界去重。不要为同一次重投生成新 ID。

## 3. Spring 注解示例

完整代码：[`examples/spring`](../examples/spring)。`@FSMDefinition` 已带 Component 元注解，定义中的方法作为声明载体，不会被直接调用为动作。

```java
@FSMDefinition(machineId = "tutorial", stateEnum = TutorialState.class)
public class TutorialDefinition {
    @FSMState(value = "READY", type = StateType.INITIAL)
    void ready() {}

    @FSMState("WAITING")
    void waiting() {}

    @FSMTransition(from = "READY", to = "WAITING", event = "start")
    void start() {}
}
```

Spring 扫描包含继承的方法，按稳定顺序处理。缺失初始状态、非法目标、重复机器、缺少处理器或未知配置将使启动失败，不再用日志代替错误传播。

示例使用 `TutorialActions` 实现 FIXED 动作，`evaluate` 两次累计 stepCount，规则满足后进入 PROCESSING，再通过 AUTO 到达 DONE。

## 4. 选择 fire、evaluate 与 AUTO

| 入口 | 行为 |
| --- | --- |
| fire | 合并输入，按指定事件检查条件；有匹配时直接转换，无匹配时执行 During |
| evaluate | 合并输入，执行 During，成功后再检查无事件条件 |
| AUTO | 进入状态动作成功后立即迭代推进；不能同时声明事件，也不允许 AUTO 环 |

候选按优先级从大到小排列，相同优先级按转换标识稳定排序。可以给转换显式 `id`，便于长期追踪。普通自转换执行退出和进入动作；当前不提供内部/局部/层次转换语义。

## 5. 动作与失败

```java
public ActionResult execute(ActionDefinition action, Map<String, Object> context) {
    return ActionResult.builder()
            .success(true)
            .outputs(List.of("Step processed"))
            .contextUpdates(Map.of("processed", true))
            .build();
}
```

动作列表依次执行，前一个动作的更新可供后一个读取。任一动作失败就停止该列表和后续引擎阶段。已经应用的上下文和产生的输出会被保留；这不是事务回滚。

| 阶段 | 执行时机 | 失败后 |
| --- | --- | --- |
| entry | 创建或进入状态 | 当前状态 FAILED，不报告成功完成 |
| during | evaluate 或 fire 无匹配 | 不继续路由，实例 FAILED |
| exit | 转换或跳转离开状态 | 停在源状态并 FAILED |
| transition | exit 成功后、改变目标状态前 | 停在源状态并 FAILED |

所有阶段的输出都纳入聚合结果；条件分支、提取数据、微步路径和失败阶段也会返回。条件提取数据与动作更新通过上下文适配器合并。

```java
var result = engine.fire("steps_001", "event-2", "finish", Map.of("stepCount", 2));
if (result.getErrorMessage() != null) {
    // 检查 failedPhase、actionResult、已完成动作和持久化的失败状态。
}
```

不要把失败恢复简化为再次运行整个流程；外部动作可能已经发生。`reopen` 需要明确目标与理由，由应用决定可重复/补偿策略。

## 6. 输出、查询与观察

- 普通操作从 `TransitionResult.getOutputs()` 读取本次输出。
- 创建/跳转从返回实例 `getOutputs()` 读取本次输出。
- 后续查询的 `getOutputs()` 为空；这些临时输出不会进入持久快照。
- 有上限的持久输出历史从 `getOutputHistory()` 读取；业务 Map 不使用 outputFrames/outputHistory 保留键。
- `getInstance` 返回已提交快照副本；修改它不会修改引擎状态。
- `getDefinition` 返回隔离定义，修改其 DTO 不影响已经编译的运行模型。

```java
var engine = StateMachineBuilder.<Step, Map<String, Object>>create("steps", Step.class)
        // 状态和转换配置……
        .executionListener(event -> metrics.record(event.durationNanos(), event.status()))
        .build();
```

上例中的 metrics 由应用提供。不可变执行观察事件不包含业务上下文；观察者失败不会改变已经提交的执行结论。上下文更新回调接收副本，不能修改引擎工作数据。

## 7. 规则语言

支持字段路径、字符串/数字/布尔/null 字面量、`== != < <= > >=`、`&& ||` 和括号，例如：

```text
stepCount != null && stepCount >= 2
(mode == 'FAST' || mode == 'SAFE') && retries < 3
response.code == 'A||B'
```

数字比较使用 BigDecimal，不通过 double 丢失长整数精度。数字字面量不要加引号；非数值不能用关系比较退化为字典序。null/空规则非法，无条件使用 ALWAYS。

最大长度 4096 字符、512 个 token、32 层括号；规则缓存有上限。该语言不支持脚本、任意方法调用、私有字段反射或 SpEL。复杂应用条件实现自己的 ConditionEvaluator。

## 8. 上下文与扩展作用域

默认适配器复制标准数据结构与不可变值。自定义对象需要 ContextAdapter，必须确保返回独立副本并定义更新规则。处理器不要持有引擎上下文内部引用供异步线程继续写入。

单一类型的唯一处理器可作为默认实现；多个同类型处理器通过 handlerId / ref 解析。重复身份或无法唯一解析的引用在构建时失败。Spring 中用 `supportedMachineIds()` 将处理器/求值器限制到自己的机器，POJO 用 `FSMContextBinding` 声明类型和适配器。

内置 NOOP 可直接使用；LLM、AGENT、FLOW、COMPOSITE 没有隐含远程实现。实现模型调用时应设置超时、取消、结构化输出校验和稳定业务幂等键。

## 9. 超时、暂停与恢复

构建器可注入 Clock：

```java
var engine = CoreExample.newEngine(clock);
var instance = engine.createFrom("steps_timeout", CoreExample.Step.RUNNING, Map.of());
// 外部调度器到期后投递，附带它捕获的快照版本和状态。
var result = engine.handleTimeout("steps_timeout", instance.getVersion(), instance.getCurrentState());
```

截止时间之前调用不会转换；版本或状态已变化的旧信号不会转换。没有内置后台调度线程。暂停期间墙钟继续前进，restore 不自动延长截止时间；应用需在快照变化后重新核对调度。

`restore` 会将 PAUSED 改为 RUNNING；仅查询使用 getInstance。直接创建到 FINAL 会正确标记 COMPLETED。终态不会被 cancel 覆盖，普通 jumpTo 不得重开终态；管理恢复使用 `reopen(id,state,reason)`。

## 10. 存储和故障

详见 [持久化与故障契约](PERSISTENCE.md)。默认仅在同一个进程、共享同一存储对象的线程间保证串行。跨进程适配器必须提供覆盖整个动作执行的独占协调与 fencing，再配合后端原子 CAS。

存储提交失败将抛异常，而不会报告成功；外部副作用仍可能已经执行。可靠消息交付、Outbox、长时间工作流和持久定时服务属于应用/平台职责。

## 11. 运行与质量检查

```bash
./mvnw -s .mvn/public-settings.xml -Pquality verify
./mvnw -s .mvn/public-settings.xml install
./mvnw -s .mvn/public-settings.xml -pl examples/core exec:java
./mvnw -s .mvn/public-settings.xml -pl examples/spring exec:java
```

回归覆盖失败停止、语法边界、精确数值、实例并发、版本冲突、存储异常、去重、时间、快照隔离与 Spring 配置。完整优化映射见 [执行记录](REMEDIATION.md)。
