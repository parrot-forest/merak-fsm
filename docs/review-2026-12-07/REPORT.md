# Merak FSM 全量技术分析报告

> 此报告固定于优化前的代码基线。后续修复和验收见 [优化执行记录](../REMEDIATION.md)。

作者：zshuo336@gmail.com
审查日期：2026-12-07（Asia/Shanghai）
代码基线：`7b4a21840c32da3773a8f00aab95abc32a0383a8`
审查对象：`merak-fsm-core`、`merak-fsm-spring`、两个 examples、全部现有测试、构建配置、自动配置资源和文档。

## 1. 总体判断

**Merak FSM 是一个结构清晰、依赖较少、便于阅读和定制的同步、平面、有状态 FSM 实现。目前适合教学、原型和受控的短流程；运行时正确性、失败处理、并发隔离与恢复协议尚未达到通用生产级框架的要求。**

其主要价值是：把状态定义、条件路由、动作执行和存储接口分开，并同时提供构建器和 Spring 注解两种入口。主要问题则集中在执行语义：`ActionResult.fail()` 可能最终被包装为成功完成；合法形式的括号规则和 AUTO 环路可引发栈溢出；共享存储下没有机器归属检查；缺少实例级的原子执行协议。

因此，建议把当前版本定位为 **早期可运行框架 / Alpha**。它已超过代码片段集合的程度，但“能跑通示例”“测试全绿”与“能够可靠承担关键状态变化”之间，仍有明确的工程差距。

### 1.1 对用户关心维度的直接回答

| 维度 | 判断 | 最主要依据 |
| --- | --- | --- |
| 实现水平 | 抽象组织较好，运行时契约不完整 | 模块、Builder、SPI 清晰；失败、状态不变量、并发语义没有贯通 |
| 架构水平 | 应用内组件的合理起点 | 核心不依赖 Spring；定义/实例分离；缺少模型编译、不可变性和执行一致性边界 |
| 实现质量 | 正常路径可用，边界质量不足 | 原测试 484/484 通过；额外 30 个观察用例复现多项缺陷与能力边界 |
| 使用场景 | 简单、短时、受控、可串行的平面流程 | 同步动作、单一活动状态、内存默认实现 |
| 生产适用性 | 不建议直接承担关键、可恢复、多节点流程 | 动作失败不阻止完成，无锁/CAS、事务协议、事件去重和持久定时器 |
| AI 相关能力 | 提供接口和数据结构，尚未形成完整 AI 编排运行时 | 无内置 LLM 动作/条件实现，无流式背压、取消、重试、成本治理 |
| 同类竞争力 | 体积、可读性和修改成本有优势；语义成熟度和生态不足 | 比成熟 FSM 缺少层次/内部转换等语义；比持久工作流缺少恢复基础设施 |
| 继续投入价值 | 有，前提是先明确产品边界 | 做可靠的小型 Java FSM，比同时扩展为通用工作流与 AI 平台更现实 |

这里评价的是代码呈现的能力，不能据此推断作者职级、开发耗时或实际生产使用年限。

### 1.2 适用性决策

- **可直接用于学习和验证思路**：状态机建模、Builder 设计、Spring 自动配置、SPI 扩展教学。
- **修复关键问题后可考虑应用内短流程**：单实例串行、小状态图、动作可重试或幂等、无强恢复要求的步骤控制。
- **当前不建议直接使用**：涉及不可逆副作用的关键状态更新、多个线程/节点操作同一实例、跨进程长期等待、严格审计和故障恢复。
- **不应按已有能力承诺**：完整 UML Statecharts、BPMN 引擎、持久工作流系统、完整 AI Agent 编排平台。

## 2. 审查方法、覆盖范围与可信度

本报告采用静态源码审查、现有测试重跑、JaCoCo 覆盖率采集、独立边界复现，以及官方一手资料对照。未修改被审查库源码。

### 2.1 范围与规模

基线包含 77 个 Java 文件：54 个主源码文件、23 个测试源码文件。物理行数包含空行和注释，不等于有效代码量。

| 模块 | 主源码文件 | 主源码行 | 测试文件 | 测试源码行 | 执行测试数 |
| --- | ---: | ---: | ---: | ---: | ---: |
| merak-fsm-core | 34 | 3,411 | 18 | 7,298 | 432 |
| merak-fsm-spring | 15 | 797 | 3 | 903 | 48 |
| examples/core | 1 | 80 | 1 | 41 | 2 |
| examples/spring | 4 | 136 | 1 | 47 | 2 |
| 合计 | 54 | 4,424 | 23 | 8,289 | 484 |

同时检查 5 个 POM、公开依赖 settings、两个 Spring 自动配置发现文件及已有教程。逐文件职责清单与测试分布见 [文件清单](INVENTORY.md)。

### 2.2 证据等级

- **代码确认**：可从具体方法和控制流直接推出。
- **动态复现**：通过独立用例执行并观察到相应行为。
- **能力缺口**：未发现对应实现或集成，不能将接口/枚举/配置字段视为已具备能力。
- **未评估**：没有进行 JMH 性能基准、真实数据库故障注入、长期运行压测、依赖漏洞库扫描或真实模型服务评测。

现有 Git 历史只有一个初始化提交，无法据此评价长期维护能力、变更稳定性或缺陷响应速度；提交时间本身也不是项目成熟度证据。

### 2.3 实际验证结果

在 JDK 17.0.8.1、Maven 3.8.1 上，通过公开 Maven Central 完成：

1. 原有 484 个测试全部通过，失败、错误、跳过均为 0。
2. 采集各模块 JaCoCo 报告。
3. 在独立 Maven 测试项目中运行 30 个观察用例，全部复现预期观察结果。

**复现用例的“通过”表示当前缺陷/边界被成功观察到，不表示该行为符合正确性要求。** 这些用例不加入原有 reactor，也不计入原有 484 个测试。修复后应反转相应断言，作为正确性回归测试。

## 3. 架构与实际执行模型

### 3.1 当前架构

```mermaid
flowchart TD
    App[应用 / 示例] --> Builder[StateMachineBuilder]
    App --> Spring[Spring Bean 定义]
    Spring --> Scanner[FSMAnnotationScanner]
    Scanner --> Def[StateMachineDefinition]
    Builder --> Def
    Scanner --> Factory[FSMEngineFactory]
    Factory --> Registry[StateMachineRegistry]
    Builder --> Engine[StateMachineEngine]
    Factory --> Engine
    Engine --> Router[TransitionRouter]
    Router --> Def
    Router --> Evaluator[ConditionEvaluator]
    Engine --> Executor[ActionExecutor]
    Executor --> Handler[ActionHandler]
    Engine --> Store[PersistenceProvider]
    Store --> Instance[StateMachineInstance + Context]
```

这是一个嵌入应用进程运行的库。`StateMachineEngine` 代表一个定义的执行器，通过存储管理多个实例；它不是每个实例独占一个线程或 Actor 的实现。

### 3.2 架构优点

**核心与 Spring 解耦。** Core 运行时依赖主要是 SLF4J；Lombok 为 provided。核心没有 Spring、数据库或远程服务依赖，利于单独使用和嵌入。

**定义与实例分离。** `StateMachineDefinition` 描述状态图；`StateMachineInstance` 保存当前状态和上下文。这是可复用状态机的正确基本方向。

**机制与应用动作分离。** 引擎不硬编码具体动作，应用通过 `ActionHandler`、`ConditionEvaluator` 和 `PersistenceProvider` 接入逻辑。

**入口收敛到同一模型。** Builder 和注解扫描最终都生成定义，再交由统一路由和执行器处理，避免维护两个完全独立的执行内核。

**代码规模可控。** 核心实现易于跟踪；在本次构建中 core JAR 约 100 KiB、Spring JAR 约 22 KiB。这只是产物体积，不是性能或内存占用的证明。

### 3.3 架构不足

当前只有“定义对象 → 立即执行”，缺少“定义 → 校验 → 编译/冻结 → 执行”的中间层。重复状态、未知目标、缺失初始状态、AUTO 环路等错误因而可能延迟到运行时才暴露，甚至被吞掉。

定义、状态、转换和实例大量使用可变 DTO。`engine.getDefinition()` 暴露内部对象，调用方能够在运行中修改整个状态图。只复制最外层 List 不能实现定义不可变。

扩展点属于结构拆分，但尚未成为完整契约：处理器按闭合枚举类型注册；相同类型静默覆盖；条件提取结果不进入状态执行结果；存储接口没有原子更新和版本语义；泛型上下文的实际行为偏向 Map。

状态推进、动作执行、持久化、输出收集和时间处理集中在 `StateMachineEngine` 中。类的主要问题是职责与一致性边界交织，而不只是行数偏多。

### 3.4 这是哪一类状态机

| 特征 | 当前实现 |
| --- | --- |
| 活动状态 | 每实例一个 `currentState` |
| 状态层次 | 平面状态；无父子层次 |
| 转换类型 | 事件转换、无事件条件转换、AUTO、虚拟超时转换；普通自转换也执行退出/进入动作 |
| 内部/局部转换 | 无独立语义 |
| 并行区域、历史状态、深浅历史、Fork/Join | 无 |
| 执行方式 | 调用线程同步执行 |
| 输入 | 事件名为 String；附加输入为 Map |
| 上下文 | 泛型 C，但默认输入合并、动作更新和输出收集只自动支持 Map |
| 定时 | 显式调用 `handleTimeout`；不负责到期判断与后台调度 |
| 存储 | 默认对象引用内存存储；外部存储仅有 SPI |

不支持层次/并行并不自动构成缺陷：如果定位是轻量平面 FSM，这种范围可以是有意取舍。真正需要优先修复的是已支持语义的一致性。

## 4. 公共 API 与生命周期语义

| API | 当前主要行为 | 使用时必须知道的细节 |
| --- | --- | --- |
| `create` / `createFrom` | 创建实例、保存、进入动作、再保存、执行 AUTO | 相同 ID 可覆盖；直接创建到 FINAL 仍标记 RUNNING |
| `fire` | 合并输入并保存，按事件路由 | 匹配转换时不执行 During；未匹配时执行 During，但本次不再按新上下文重新路由 |
| `evaluate` | 合并输入、执行 During，再按无事件条件路由 | During 失败也可能继续转换 |
| `handleTimeout` | 根据当前状态的 timeoutTarget 构造转换 | 不检查实际时长，也不核验调用对应哪一次进入状态 |
| `restore` | 读取；PAUSED 时改为 RUNNING 并保存 | 是带写副作用的恢复 API，不是只读快照 |
| `getInstance` | 从存储读取 | 默认返回内部可变对象引用 |
| `jumpTo` | 退出动作、修改状态、保存、进入动作、可能 AUTO | 未校验目标已定义；状态与运行状态可能矛盾；reason 只进日志 |
| `pause` | RUNNING → PAUSED | 缺失实例时静默返回 |
| `cancel` | 任意存在实例 → CANCELLED | 可以把已 COMPLETED 的实例改成 CANCELLED |

普通转换的顺序为：

```mermaid
sequenceDiagram
    participant U as 调用方
    participant E as Engine
    participant P as Persistence
    participant A as Actions
    U->>E: fire(id,event,input)
    E->>P: load
    E->>P: save 输入与时间
    E->>A: exit / transition
    Note over E,A: 动作失败结果没有形成停止推进的检查点
    E->>P: save 新状态
    E->>A: entry
    E->>P: save 完成状态
    Note over E,P: AUTO 可能递归重复这段过程
    E->>P: save 清空输出帧后的上下文
    E-->>U: 返回转换结果
```

这种执行顺序对正常路径直观，但未定义失败后哪些更新应保留、哪些状态可以提交、哪些副作用必须去重。它也不是事务、事件溯源或可靠消息投递协议。

## 5. 关键问题与代码证据

严重度定义：**P1** 为在相应生产场景使用前应优先解决的问题；**P2** 为契约、可维护性和常见边界问题；**P3** 为工程完善项。这里不意味着已经发生线上事故，也不把所有能力缺口都认定为缺陷。

代码链接固定到被审查提交。复现方法与编号见 [复现目录](REPRODUCTIONS.md)。

### F01 · P1：动作失败仍可能被报告为成功完成

**证据：** [StateMachineEngine.doTransition](https://github.com/parrot-forest/merak-fsm/blob/7b4a21840c32da3773a8f00aab95abc32a0383a8/merak-fsm-core/src/main/java/merak/fsm/core/StateMachineEngine.java#L366)、[evaluate](https://github.com/parrot-forest/merak-fsm/blob/7b4a21840c32da3773a8f00aab95abc32a0383a8/merak-fsm-core/src/main/java/merak/fsm/core/StateMachineEngine.java#L199)。动态复现 R01–R04。

执行器能返回失败，但引擎不据此终止转换。转换动作失败、目标进入动作失败、缺少处理器，均可能最终进入 COMPLETED，并返回新的 `ActionResult.success()`；During 失败且条件成立时也会继续推进。

```text
A --go / ActionResult.fail("action failed")--> FINAL
观察结果：completed=true，actionResult.success=true，errorMessage=null。
```

这比“没有事务回滚”更严重：即使选择不回滚，也应向调用方准确报告失败，明确是否继续、暂停或标记 FAILED。

**建议：** 引入明确的动作失败策略和分阶段执行结果，默认失败停止推进；保存失败原因和已完成动作。不要把所有阶段统一替换为成功结果。对外部副作用另配幂等与补偿策略。

### F02 · P1：规则解析存在栈溢出与错误比较

**证据：** [RuleConditionEvaluator.evaluateExpression](https://github.com/parrot-forest/merak-fsm/blob/7b4a21840c32da3773a8f00aab95abc32a0383a8/merak-fsm-core/src/main/java/merak/fsm/condition/RuleConditionEvaluator.java#L66)、[compareNumeric](https://github.com/parrot-forest/merak-fsm/blob/7b4a21840c32da3773a8f00aab95abc32a0383a8/merak-fsm-core/src/main/java/merak/fsm/condition/RuleConditionEvaluator.java#L224)。动态复现 R10–R13。

- `(a == 1 && b == 2)`：先发现 `&&`，按括号深度无法切开，递归传入相同表达式，最终 `StackOverflowError`。
- `mode == 'A||B'`：引号内的 `||` 被当作逻辑运算符，正确匹配返回 false。
- 大整数比较先转为 double；`9007199254740993L > 9007199254740992` 返回 false。
- 空或 null 表达式无条件满足。当前测试明确接受这一行为，但它对误配的守卫属于放行策略，必须显式约定。

`catch (Exception)` 无法捕获 `StackOverflowError`。另外，类型错误的数值比较退化为字典序，可能产生调用者未预期的结果；数字相等又使用字符串比较，数值类型语义不一致。

**建议：** 缩小规则语言，使用有明确语法、引号处理、类型规则与深度限制的解析器；建模阶段预编译并拒绝非法表达式。需要完整表达式语言时使用成熟实现并限制可访问能力。不要只增加一个捕获 Error 的补丁。

### F03 · P1：AUTO 无步数边界，且忽略配置事件

**证据：** [checkAndExecuteAutoTransition](https://github.com/parrot-forest/merak-fsm/blob/7b4a21840c32da3773a8f00aab95abc32a0383a8/merak-fsm-core/src/main/java/merak/fsm/core/StateMachineEngine.java#L455)、[findAutoTransition](https://github.com/parrot-forest/merak-fsm/blob/7b4a21840c32da3773a8f00aab95abc32a0383a8/merak-fsm-core/src/main/java/merak/fsm/router/TransitionRouter.java#L139)。动态复现 R26–R27。

AUTO 使用递归执行，无环检测、最大步数或截止时间。一个 A→A 的 AUTO 定义即可在 `create()` 时栈溢出；若路径带动作，还会重复产生副作用和历史记录。

AUTO 查找只看条件类型，配置了事件名的 AUTO 转换也会在未发送事件时执行。模型允许了互相矛盾的触发配置。

**建议：** 将单次外部事件后的内部推进实现为有预算的迭代循环；默认限制微步数；编译时检查无条件 AUTO 强连通环；拒绝 EVENT 与 AUTO 的冲突组合。

### F04 · P1：同一实例并发执行可重复产生副作用

**证据：** [fire](https://github.com/parrot-forest/merak-fsm/blob/7b4a21840c32da3773a8f00aab95abc32a0383a8/merak-fsm-core/src/main/java/merak/fsm/core/StateMachineEngine.java#L150)、[PersistenceProvider](https://github.com/parrot-forest/merak-fsm/blob/7b4a21840c32da3773a8f00aab95abc32a0383a8/merak-fsm-core/src/main/java/merak/fsm/spi/PersistenceProvider.java#L15)。动态复现 R20。

执行过程是 load→判断→动作→save，没有实例锁、事件队列或带版本的条件提交。两个调用可以从相同起始快照分别执行同一动作并都报告完成。

复现使用返回独立快照的测试存储，以屏障确保两个线程先读取 A 状态，再同时执行。一次逻辑转换的副作用计数为 2。这证明问题不只是 HashMap 选型，而是缺少实例执行协议。

默认存储使用 ConcurrentHashMap，只保证容器操作，并不能保护实例内部的普通 Map、List 和复合状态变化。

**建议：** 单进程定位可先使用按实例串行队列；分布式定位需要版本/CAS 与冲突处理。CAS 应结合执行规划、幂等键和副作用投递协议，单在动作之后加 CAS 不能撤销已发生的副作用。

### F05 · P1：实例归属与创建唯一性未被保护

**证据：** [createFrom](https://github.com/parrot-forest/merak-fsm/blob/7b4a21840c32da3773a8f00aab95abc32a0383a8/merak-fsm-core/src/main/java/merak/fsm/core/StateMachineEngine.java#L78)、[InMemoryPersistence.save](https://github.com/parrot-forest/merak-fsm/blob/7b4a21840c32da3773a8f00aab95abc32a0383a8/merak-fsm-core/src/main/java/merak/fsm/persistence/InMemoryPersistence.java#L28)、[FSMEngineFactory](https://github.com/parrot-forest/merak-fsm/blob/7b4a21840c32da3773a8f00aab95abc32a0383a8/merak-fsm-spring/src/main/java/merak/fsm/spring/registry/FSMEngineFactory.java#L93)。动态复现 R05、R19。

`create` 对相同 ID 直接保存新实例，覆盖旧状态、上下文和历史。接口未区分 create-if-absent、幂等重试和显式重建。

当多个引擎共用一个 PersistenceProvider 时，load 只接受 instanceId，引擎没有核对实例 machineId。复现中，second 引擎成功驱动 first 创建的实例完成 second 定义中的转换。默认 Spring 无自定义存储时每个引擎有自己的内存存储；**风险在注入共享存储 Bean 后尤为直接**。

**建议：** 存储键明确包含机器/租户归属，加载后检查归属；创建使用原子 insert-if-absent；单独提供受控重建 API。仅约定 ID 前缀不构成隔离机制。

### F06 · P1：实例状态与生命周期缺少一致性约束

**证据：** [createFrom](https://github.com/parrot-forest/merak-fsm/blob/7b4a21840c32da3773a8f00aab95abc32a0383a8/merak-fsm-core/src/main/java/merak/fsm/core/StateMachineEngine.java#L78)、[jumpTo](https://github.com/parrot-forest/merak-fsm/blob/7b4a21840c32da3773a8f00aab95abc32a0383a8/merak-fsm-core/src/main/java/merak/fsm/core/StateMachineEngine.java#L283)、[cancel](https://github.com/parrot-forest/merak-fsm/blob/7b4a21840c32da3773a8f00aab95abc32a0383a8/merak-fsm-core/src/main/java/merak/fsm/core/StateMachineEngine.java#L340)。动态复现 R06–R09。

存在以下组合：FINAL 状态但 status=RUNNING；已 COMPLETED 后 jumpTo 普通状态，status 仍为 COMPLETED；jumpTo 未定义状态；已 COMPLETED 可被 cancel 改写。

手动跳转可以是合理的管理能力，但必须明确终态是否可重开、是否允许跳出定义、何时重新计算状态，以及如何记录原因。目前这些行为没有形成一致策略。`TransitionRecord.reason` 存在，但 `jumpTo(reason)` 没有写入它。

**建议：** 为生命周期操作建立允许的状态转换表；默认保持终态不可逆；重开与管理修正使用显式 API 和审计记录；所有状态入口复用目标合法性与终态判定。

### F07 · P1：模型缺少完整校验，Spring 错误被日志化后继续启动

**证据：** [buildDefinition](https://github.com/parrot-forest/merak-fsm/blob/7b4a21840c32da3773a8f00aab95abc32a0383a8/merak-fsm-core/src/main/java/merak/fsm/core/StateMachineBuilder.java#L119)、[FSMAnnotationScanner](https://github.com/parrot-forest/merak-fsm/blob/7b4a21840c32da3773a8f00aab95abc32a0383a8/merak-fsm-spring/src/main/java/merak/fsm/spring/registry/FSMAnnotationScanner.java#L27)。动态复现 R22–R24。

构建器接受未定义的转换目标，运行时还会进入该目标。缺少初始状态唯一性、状态/转换重复、超时目标、必需处理器、AUTO 终止性等集中校验。

Spring 扫描时遇到非法枚举状态，catch 后仅记日志；应用可以启动成功，但所需引擎未注册。没有初始状态时用 `getDeclaredMethods()` 的遍历结果选第一个，反射顺序不是可依赖的建模规则；继承的方法不在扫描范围内。

**建议：** 构建或容器启动时汇总并拒绝非法定义；明确继承支持策略；使用稳定排序与显式初始状态。若确需容忍局部失败，应以可查询健康状态呈现，而不是只留下日志。

### F08 · P2：输出、条件结果和上下文更新没有贯通到统一结果

**证据：** [ActionExecutor.execute](https://github.com/parrot-forest/merak-fsm/blob/7b4a21840c32da3773a8f00aab95abc32a0383a8/merak-fsm-core/src/main/java/merak/fsm/action/ActionExecutor.java#L42)、[executeExitActions](https://github.com/parrot-forest/merak-fsm/blob/7b4a21840c32da3773a8f00aab95abc32a0383a8/merak-fsm-core/src/main/java/merak/fsm/core/StateMachineEngine.java#L501)、[TransitionResult](https://github.com/parrot-forest/merak-fsm/blob/7b4a21840c32da3773a8f00aab95abc32a0383a8/merak-fsm-core/src/main/java/merak/fsm/core/TransitionResult.java#L24)。动态复现 R14–R16、R29。

- 多动作执行中，前面成功动作的上下文已经修改；后面动作失败时直接返回后者，前面收集的输出和更新摘要丢失。
- 退出动作的上下文更新实际上会被 ActionExecutor 立即应用，但返回输出未被引擎收集。这也说明已有教程“退出动作不会合并更新”的描述不准确。
- ConditionResult 包含 matchedBranch、confidence、extractedData，但引擎未将它写入 TransitionResult，也未自动合并 extractedData。若扩展约定本就不合并，至少应返回原始决策数据；目前其字段承诺与行为脱节。
- 成功转换返回一个新的空成功 ActionResult，导致 `getContextUpdates()` 不能反映实际成功动作的更新。
- `contextUpdateCallback` 主要在输入合并时通知，动作产生更新不会自动通知。不能把它当作完整变更事件流。
- AUTO 链返回最后一跳结果，初始请求起点、中间路径和最后一跳的语义没有分别表示。

**建议：** 返回聚合的执行报告，区分原始起点、最终状态、微步路径、条件决策、每阶段动作、更新和输出。输出收集与状态提交需要独立的明确契约。

### F09 · P1（恢复场景）：存储 SPI 不等于可靠恢复协议

**证据：** [PersistenceProvider](https://github.com/parrot-forest/merak-fsm/blob/7b4a21840c32da3773a8f00aab95abc32a0383a8/merak-fsm-core/src/main/java/merak/fsm/spi/PersistenceProvider.java#L15)、[doTransition](https://github.com/parrot-forest/merak-fsm/blob/7b4a21840c32da3773a8f00aab95abc32a0383a8/merak-fsm-core/src/main/java/merak/fsm/core/StateMachineEngine.java#L366)。动态复现 R20–R21。

一次简单且无 AUTO 的匹配 `fire` 典型会 save 4 次；对应 `evaluate` 典型会 save 5 次。次数来自当前控制流，不是性能压测数据。每次 save 之间都有可能崩溃，状态更新与外部动作也不在一个原子提交中。

当前接口没有版本、CAS、事务边界、事件 ID、执行阶段、定义版本或 Outbox。中途重试时无法判断“动作没执行”与“动作已执行但保存失败”。实现一个 Redis/数据库 save/load 不能自动补足这些语义。

所谓 transient `outputFrames` 仍在上下文 Map 内，转换中途会被传给 save；快照存储可以持久化这些帧，随后才发生清空。R21 验证了这一点。代码注释中的“不持久化”并不是 SPI 保障。

**建议：** 如果目标是可恢复流程，先定义一致性与故障模型，再选择版本快照、执行日志和 Outbox。可靠恢复还需要外部动作幂等，不能承诺框架独自实现所有副作用的 exactly-once。

### F10 · P2：泛型上下文与实际 Map 契约不匹配

**证据：** [updateContext](https://github.com/parrot-forest/merak-fsm/blob/7b4a21840c32da3773a8f00aab95abc32a0383a8/merak-fsm-core/src/main/java/merak/fsm/core/StateMachineEngine.java#L527)、[applyActionResultToContext](https://github.com/parrot-forest/merak-fsm/blob/7b4a21840c32da3773a8f00aab95abc32a0383a8/merak-fsm-core/src/main/java/merak/fsm/core/StateMachineEngine.java#L551)。动态复现 R17。

类型参数 C 允许 POJO，但输入合并不会更新 POJO，动作的 Map 更新也没有统一适配器。对于 Map，上下文还混入 `outputFrames`、`outputHistory` 等引擎保留键，业务字段与运行时元数据共享命名空间。

调用方可以直接拿到默认存储的内部实例引用，绕过引擎修改 currentState、status 或上下文。它便于测试，却削弱了状态不变量。

**建议：** 选择明确的 `ExecutionContext`，把业务数据和运行元数据分开；如保留泛型，增加 `ContextAccessor` 或 reducer。只读查询返回快照；需要可变访问时明确其适用边界。

### F11 · P2：插件系统可替换，但多实现和类型隔离能力不足

**证据：** [registerHandler](https://github.com/parrot-forest/merak-fsm/blob/7b4a21840c32da3773a8f00aab95abc32a0383a8/merak-fsm-core/src/main/java/merak/fsm/action/ActionExecutor.java#L30)、[FSMEngineFactory](https://github.com/parrot-forest/merak-fsm/blob/7b4a21840c32da3773a8f00aab95abc32a0383a8/merak-fsm-spring/src/main/java/merak/fsm/spring/registry/FSMEngineFactory.java#L35)。动态复现 R25。

处理器用 `ActionType` 作为唯一键，两个 FIXED Bean 中后注册者覆盖前者；`getHandlerId()` 没有参与路由。条件求值器也采用类似注册方式；ALWAYS 在路由器内提前返回，自定义 ALWAYS evaluator 不会按预期接管。

Spring 工厂把所有处理器/求值器注入所有引擎，并依赖原始类型转换。多个引擎使用不同上下文类型时，没有按机器隔离的注册与类型检查。ActionType/ConditionType 是闭合枚举，扩展方不能自由新增独立的命名类型。

LLM、AGENT、FLOW、COMPOSITE、NOOP 枚举不是自带实现；尤其没有默认 NOOP 处理器时，也会返回“缺少处理器”。这可以由使用方补齐，但应与内置能力明确区分。

**建议：** 支持按机器及 handlerRef/handlerId 注册；重复绑定默认报错；在编译定义时校验所需能力。短期不必引入复杂插件加载框架。

### F12 · P2：注册表按前缀猜测归属，且暴露可修改视图

**证据：** [StateMachineRegistry.getEngineByInstanceId](https://github.com/parrot-forest/merak-fsm/blob/7b4a21840c32da3773a8f00aab95abc32a0383a8/merak-fsm-core/src/main/java/merak/fsm/core/StateMachineRegistry.java#L123)、[getMachineIds](https://github.com/parrot-forest/merak-fsm/blob/7b4a21840c32da3773a8f00aab95abc32a0383a8/merak-fsm-core/src/main/java/merak/fsm/core/StateMachineRegistry.java#L96)。代码确认。

`startsWith(machineId)` 没有分隔符或最长前缀策略，`flow` 与 `flow_v2` 一类机器可产生歧义；ConcurrentHashMap 遍历顺序不承诺匹配优先级。方法也不验证实例真实存在。

`getMachineIds()` 返回内部 keySet 活视图，可以从外部移除定义，同时没有同步移除 engines，形成注册不一致。

**建议：** 优先显式传入 machineId，或维护可靠的实例归属索引；返回不可修改快照；让定义和引擎注册成为一致操作。

### F13 · 能力边界 / P2 契约：超时配置与时间处理不构成定时服务

**证据：** [handleTimeout](https://github.com/parrot-forest/merak-fsm/blob/7b4a21840c32da3773a8f00aab95abc32a0383a8/merak-fsm-core/src/main/java/merak/fsm/core/StateMachineEngine.java#L251)、[executeCompletionDelay](https://github.com/parrot-forest/merak-fsm/blob/7b4a21840c32da3773a8f00aab95abc32a0383a8/merak-fsm-core/src/main/java/merak/fsm/core/StateMachineEngine.java#L481)、[FSMProperties](https://github.com/parrot-forest/merak-fsm/blob/7b4a21840c32da3773a8f00aab95abc32a0383a8/merak-fsm-spring/src/main/java/merak/fsm/spring/config/FSMProperties.java#L14)。动态复现 R30。

30 天超时也可在创建后立即调用并完成超时转换。这符合 README 已披露的“外部负责到期判断”边界，不应伪装成自动定时器缺陷；但调用方必须承担调度、重启恢复、重复/过期定时信号和状态版本校验。

`fsm.persistence.*` 与 `fsm.timeout.*` 多数字段仅绑定配置，没有相应外部存储或调度实现。绑定成功的测试不能证明功能存在。

`completionDelay` 使用 Thread.sleep 阻塞调用线程；它不提供可靠消息送达保证，也不宜作为通用限流机制。核心构建器没有对称的 completionDelay 方法，注解入口有。

**建议：** 简化未实现的配置或标为保留；明确同步时间语义。真正需要可靠定时器时，以 deadline、timerId 和实例版本建立独立调度契约。

### F14 · P3：标识与审计信息不够稳定

**证据：** [ActionDefinition.fixed](https://github.com/parrot-forest/merak-fsm/blob/7b4a21840c32da3773a8f00aab95abc32a0383a8/merak-fsm-core/src/main/java/merak/fsm/definition/ActionDefinition.java#L59)、[FSMAnnotationScanner.scanTransition](https://github.com/parrot-forest/merak-fsm/blob/7b4a21840c32da3773a8f00aab95abc32a0383a8/merak-fsm-spring/src/main/java/merak/fsm/spring/registry/FSMAnnotationScanner.java#L172)。动态复现 R28。

毫秒时间戳生成的 actionId 会碰撞。注解转换 ID 仅取 from_to，相同起终点但不同事件/规则的转换不能被唯一追踪。nanoTime 生成的 ID 则不能跨重启稳定对应同一定义。

当前代码未将这些 ID 用于所有关键存储键，因此不能夸大为已造成存储数据损坏；但在引入去重、审计、追踪或重放之前必须解决。

**建议：** 优先显式模型 ID 或稳定结构 ID，执行 ID 使用单独生成机制；区分定义标识、定义版本、实例 ID、事件 ID 和动作执行 ID。

## 6. 实现质量与测试质量

### 6.1 覆盖率实测

以下是原有测试在各模块自己的 JaCoCo 报告中得到的结果。Lombok 生成代码可能被过滤；覆盖率分母不是物理源码行数。**没有把不同模块测试对依赖类的执行数据合并成一个全局覆盖率，也不包含本次独立复现用例。**

| 模块/类 | 行覆盖率 | 分支覆盖率 |
| --- | ---: | ---: |
| Core 模块 | 807/910 = 88.7% | 253/325 = 77.8% |
| Spring 模块 | 158/170 = 92.9% | 57/74 = 77.0% |
| StateMachineEngine（Core 测试） | 240/262 = 91.6% | 85/112 = 75.9% |
| RuleConditionEvaluator | 75/112 = 67.0% | 50/87 = 57.5% |
| ActionExecutor | 52/54 = 96.3% | 19/20 = 95.0% |
| StateMachineRegistry | 36/36 = 100% | 12/12 = 100% |
| FSMAnnotationScanner | 111/114 = 97.4% | 44/50 = 88.0% |
| FSMEngineFactory | 40/49 = 81.6% | 13/24 = 54.2% |

原始计数见 [metrics.json](metrics.json)。Registry 达到 100% 覆盖仍不代表覆盖了前缀歧义的正确性要求。

### 6.2 已有测试的优点

使用 JUnit 5、AssertJ、Mockito，核心与 Spring 测试分层明确；包含 API 基本行为、输入与输出、简单优先级、生命周期动作、实际自动配置和注解扫描。两个中立示例也有执行测试，正常路径比较容易复现。

测试数量与测试源码投入说明项目并非完全没有验证意识。需要补强的是验证目标与断言强度。

### 6.3 为什么 484 个测试全绿仍会有关键缺陷

1. **DTO 与工厂测试占比高。** 按 ActionResult、ConditionResult、TransitionResult、RouteResult、StateMachineInstance 与四个 Definition 测试类分组，共 188 个，占 38.8%。这些有价值，但不能替代执行语义测试。
2. **部分测试名字比断言更强。** “同一实例并发操作”最终仅断言实例非 null，没有断言副作用一次、历史一致或输入不丢失。
3. **失败路径没有贯穿引擎。** “动作失败优雅处理”没有在条件同时成立时检查不得成功完成，也没有验证外部错误可见性。
4. **唯一性测试未证明唯一性。** 测试中 sleep(1) 后只检查 ID 前缀，并未比较两个 ID 不相等。
5. **复合规则缺口明显。** 当前 RuleConditionEvaluator 的逻辑拆分、括号等代码在本模块测试中存在大片未覆盖区域；简单比较测试不能覆盖解析器语法。
6. **持久化测试过度接近引用内存实现。** 它验证了保存同一对象引用的行为，未验证独立快照、提交冲突和中途失败。
7. **部分测试验证了宽松行为。** null/空规则满足、同类型处理器覆盖等行为被测试固定下来，但尚未证明这些默认策略适合目标场景。

### 6.4 建议补充的验证体系

- 状态不变量：所有运行状态必须已定义；FINAL 与 COMPLETED 一致；终态不能意外改变。
- 故障矩阵：exit / transition / entry / during 分别返回 fail、抛异常、持久化失败，检查返回值、状态和副作用。
- 模型约束：重复状态、目标不存在、多个初始状态、冲突触发器、AUTO 环、缺失处理器。
- 规则性质：括号、引号、运算符优先级、长整型精度、非法表达式、递归与长度预算。
- 并发语义：相同事件并发、相同实例不同事件竞争、取消竞争、独立快照存储、CAS 冲突。
- 恢复语义：每个保存边界崩溃、动作成功但提交失败、超时重投、旧定义实例升级。
- 建模/性质测试：随机合法事件序列与小模型对照，验证不会进入未定义状态或违反终态不变量。

建议采用能捕获真实回归的断言；无需继续大量增加 setter/getter 或仅复制实现结构的测试。

## 7. 使用场景评估

| 场景 | 当前适配程度 | 前提或缺口 |
| --- | --- | --- |
| FSM 学习、机制演示、原型 | 高 | 实现小，入口直观，示例完整；教程需修正细节 |
| 小型向导、步骤状态控制 | 中 | 调用方串行；先修复失败与状态约束 |
| 服务内短任务调度/控制 | 中偏低 | 需定义动作失败、重入、取消与并发策略 |
| 设备/协议状态建模 | 低到中 | 简单平面模型可定制；时间精度、事件队列和层次语义不足 |
| 多阶段模型调用试验 | 中 | 自行实现模型处理器；只适合容错成本较低的试验 |
| 正式 AI Agent 编排 | 低 | 无异步任务生命周期、可靠工具调用、背压、成本预算、人工等待恢复 |
| 长时间审批或人工任务 | 低 | 缺持久定时器、人工任务模型、版本升级与可靠恢复 |
| 多节点可靠业务流程 | 低 | 缺事件去重、原子状态协议、幂等/Outbox 与运维工具 |
| 多活动区域的复杂 Statecharts | 不适配 | 无层次、并行区域和历史状态 |

“适合小型流程”不等于状态数少就天然安全。一个只有两个状态、但包含重要外部副作用的流程，也可能比多状态的纯内存界面逻辑更需要可靠性保障。

## 8. 性能、扩展性和资源管理

### 8.1 静态复杂度

设状态数 V、转换总数 E、当前状态候选转换 k：

- `getStateDefinition` 线性查找，为 O(V)。
- `getTransitionsFrom` 扫描全部转换，为 O(E)。
- 每次路由筛选后再排序，约 O(E + k log k)。
- 一次转换多次查找状态、分配临时列表并保存；AUTO 链会重复这些成本。
- `findByMachineAndStatus` 扫描全部内存实例；没有分页/批量上限契约。

对于小状态图，这些成本通常可以接受，但没有实测吞吐量支撑“性能极高”的表述。若要支持大状态图，可在模型编译阶段建立按状态/事件索引，并预排序候选转换。

### 8.2 更可能先遇到的瓶颈

外部动作与存储延迟通常比路由本身更值得关注。同步处理器阻塞调用线程；多次 save 放大远程存储往返；completionDelay 直接占用线程；每个动作多条 INFO 日志增加吞吐与可读性成本。

`outputHistory`、`transitionHistory` 与默认内存实例表没有保留上限或自动清理，长期运行或循环流程存在持续增长风险。快照持久化还可能反复写入增长中的整个上下文和历史。

### 8.3 本报告不作出的性能结论

没有给出 QPS、P99、内存峰值或同类项目速度排名。可靠比较应使用同一状态图、同一动作/存储策略、相同 JVM 与并发模型，并区分纯路由和端到端执行，再用 JMH 与系统压测分别测量。

## 9. 安全性、可观测性与工程化

### 9.1 安全与输入边界

未发现内置任意代码执行或直接远程服务调用链；自写规则也不能直接等同于 SpEL/RCE。已确认的风险主要是解析器可用性、输入/元数据混用和实例归属校验不足。

若上层将外部输入直接合并到上下文，调用方可以覆盖守卫依赖字段或保留输出键；必须区分可信状态与外部事件载荷。反射读取字段包含 `setAccessible(true)`，需限制对象与可访问路径。规则 DEBUG 日志输出实际值，也应考虑敏感上下文脱敏。

框架不自带 HTTP/RPC 暴露，认证和权限应由应用入口负责；实例 machineId 检查和执行隔离则属于引擎自身应维护的正确性边界。

### 9.2 可观测性

已有结构化参数日志、动作耗时与实例历史，适合本机调试。尚缺统一 executionId/eventId、阶段化失败原因、状态变更监听器、Micrometer/OpenTelemetry 集成、冲突/重试指标和慢动作诊断。

当前日志可能宣告创建成功或引擎初始化，但执行结果/注册状态不完整；日志本身不能代替可查询的健康状态与执行记录。

### 9.3 构建与发布

优点包括：Java/Maven 版本约束、公开依赖解析、固定主要插件版本、明确模块、Spring 发现元数据以及本机可构建。

基线未发现：CI 工作流、Maven Wrapper、稳定版本发布配置、源码/Javadoc 发布流程、制品签名、SBOM/SCA、兼容性矩阵、贡献指南、变更日志，以及 LICENSE 文件。

这些不是核心算法缺陷，但会影响“对外通用库”的可采用性和维护成本。没有 LICENSE 时不能把公开仓库自动当作已授予开源许可；本报告不代替许可证选择。未运行漏洞库扫描，因此不能声称依赖零漏洞或当前 BOM 版本已满足安全更新要求。

### 9.4 文档准确性

README 对内存存储、同步串行要求、未实现的定时/存储配置和模型接口边界已有披露，这是优点。

仍需修正：Condition 注释称规则为 SpEL，实际不是；教程对 exit 更新的描述不符；泛型 C 的支持范围、ActionHandler 的按类型单实现限制、AUTO 链结果含义、终态重开策略和持久化中间快照语义不够清楚。

## 10. 与业界同类项目比较

比较资料来自审查当日读取的官方仓库、接口源码和文档，链接见第 14 节。**外部项目的能力按官方说明比较，并未执行相同的完整代码审计或性能基准。** 未依据 Star 数或未经验证的“企业广泛使用”进行排名。

### 10.1 先区分比较层级

1. **轻量状态转换库**：COLA StateMachine、stateless4j，与本项目最接近。
2. **较完整 Statecharts/FSM 框架**：Squirrel、Spring Statemachine、XState，强调更丰富的状态语义和运行模型。
3. **持久工作流平台**：Temporal，解决跨故障恢复、任务重试和长时间执行，需要服务端基础设施。

不能简单把“功能更多”当成更适合，也不能把一个可 save/load 的 FSM 与持久工作流系统视为同等能力。

### 10.2 能力与取舍对照

| 项目 | 定位与主要能力 | 与 Merak FSM 的关键区别 | 选型成本/限制 |
| --- | --- | --- | --- |
| **Merak FSM** | Java 同步平面 FSM；实例管理、生命周期动作、Builder、Spring 注解、扩展接口 | 实现小、易修改；失败语义、约束、并发与恢复协议不完整 | 自研维护责任；关键场景需补齐可靠性基础 |
| **COLA StateMachine** | 轻量 Java 转换 DSL；显式 sourceState/event/context；内部转换、并行转换接口及结构导出 | 更接近“由应用保存状态的转换决策组件”；Merak 额外承担实例与存储生命周期，因此责任面更大 | 业务持久化、事务与幂等仍由应用设计；并行转换接口不等于完整 Statecharts 并行区域 |
| **stateless4j** | Java 泛型状态/触发器；层次状态、守卫、进入/退出、内部转换、可内省结构 | 标准状态语义更丰富；Merak 的 Spring 集成和动作类型接口更显式 | 官方 README 明确主项目不支持并行状态；当前维护/JDK 兼容需另行核实 |
| **Squirrel Foundation** | Java 状态机；DSL/注解、层次/并行/历史状态、异步动作、状态数据导出/装载、结构导出 | 在状态图表达与运行配套上明显更完整 | 更大 API 与复杂度；导出/装载不等于具备跨副作用的持久执行保证；维护兼容性需核实 |
| **Spring Statemachine** | Spring 状态机体系；层次、区域、守卫、持久化集成、监控、测试工具等 | 历史上在框架配套和复杂状态语义上更丰富 | **当前官方仓库已明确标注不再维护**；新项目不能只按历史功能推荐 |
| **XState** | TypeScript/JavaScript 的 Statecharts 与 Actor 模型；层次/并行状态、事件逻辑、快照恢复、可视化生态 | 执行模型与建模工具更完整；Merak 是 Java 应用内同步库，生态与语言场景不同 | 不能直接替换 Java 库；持久化快照不自动等价于 Temporal 式服务端持久执行 |
| **Temporal** | 工作流执行历史、故障恢复、持久等待/定时、Activity 重试和服务端协调 | 解决的是可靠执行平台层面的问题，Merak 当前没有这些协议 | 需要 Temporal 服务与运维；工作流有确定性约束；Activity 仍需幂等以应对重试 |

### 10.3 对 Merak FSM 的现实竞争判断

**能够形成优势的方向**：小而清楚的 Java 嵌入式 FSM；少量概念；好的错误信息；可验证的执行契约；对模型调用结果的自然接入。这个方向不要求复制所有层次状态和平台功能。

**尚未形成的差异化**：代码中存在 LLMGateway、PromptResolver 等接口，但没有完整 AI 运行链与可靠性治理，因此“支持 AI 的状态机”目前更多是扩展意图，尚不是能够与其他方案拉开距离的成品能力。

**不应竞争的方向**：短期内同时追求 BPMN、完整 Statecharts、分布式工作流和 Agent 平台，会扩大状态空间与维护责任，反而推迟现有执行语义的修复。

### 10.4 按需求给出的选择建议

- **只需要业务对象状态转换和守卫**：优先评估 COLA 或 stateless4j；如果 Merak 的上下文/生命周期模型更贴合需求，也可在修复关键问题后继续使用。
- **需要复杂父子、并行和历史状态**：评估专门的 Statecharts 实现；Java 可研究 Squirrel，前端/Node 可研究 XState，并独立确认维护状态。
- **已经使用 Spring Statemachine 的存量系统**：可以将其功能语义作为参考，但需制定维护与替代策略；不建议仅因品牌熟悉就在新项目引入已停止维护的项目。
- **必须跨进程恢复、长时间等待、自动重试重要外部工作**：优先评估 Temporal 一类持久执行系统，或明确接受自建同等级协议的成本。
- **希望保有可掌控的小内核**：Merak 有继续投资价值，但应先发布边界明确、语义可靠的小版本。

## 11. 专业维度评分

这是基于本次代码与证据的主观工程评分，不是外部认证，也不是对作者个人能力的评分。

尺度：1=关键能力缺失/接口占位；2=原型可运行、明显边界缺口；3=组件组织较完整、仍有重要补强项；4=该维度实现较成熟；5=还需要长期维护、广泛使用等独立证据。不同目标需要不同权重，因此不计算一个掩盖场景差异的总分。

| 维度 | 评分 / 5 | 说明 |
| --- | ---: | --- |
| 可读性与规模控制 | 4 | 代码路径直接，体量小，定位问题成本低 |
| 模块划分与依赖方向 | 3 | Core/Spring 分离合理；核心仍混有专门的模型调用 DTO，执行职责偏集中 |
| 公共 API 与类型契约 | 2 | Map 隐含契约、可变内部对象、String 事件及不一致失败行为 |
| 已支持功能的运行正确性 | 2 | 正常路径成立；存在失败成功化、递归溢出、状态矛盾 |
| 定义校验与语义确定性 | 1 | 无统一 Validator/编译层，错误可进入运行期 |
| 并发与多实例隔离 | 1 | 容器线程安全不能替代实例执行协议；共享存储归属未验证 |
| 可恢复性与持久化契约 | 1 | SPI 存在，但一致性、版本与恢复阶段未定义 |
| 扩展性 | 3 | 有主要 SPI；处理器覆盖与上下文类型限制明显 |
| Spring 集成 | 3 | 自动发现、扫描、装配可用；失败启动、作用域和泛型隔离不足 |
| 测试工程 | 3 | 构建可复现、正常路径覆盖高；关键性质与故障语义缺测 |
| 可观测性 | 2 | 日志与简单历史存在，执行报告与指标链路不完整 |
| AI 编排完整度 | 1 | 以接口与 DTO 为主，没有完整的执行治理 |
| 发布与维护工程 | 2 | 能独立构建；CI、许可证、正式发布与兼容治理不足 |
| 文档与可上手性 | 3 | 示例可以运行、边界有所披露；存在与实现不一致的描述 |

**架构有可保留的骨架，可靠性要通过明确的不变量与故障协议来补齐。** 单纯增加设计模式、抽象层或测试总数，不会自动提高后几项评分。

## 12. 建议的改进路线与验收门槛

### 阶段 A：修复现有语义，形成可信内核

优先处理 F01、F02、F03、F06、F07，连同 F05 的创建/归属保护。

验收条件：

1. 任一关键动作失败不能返回“成功完成”；错误结果保留阶段、原因和已发生更新。
2. 所有创建、转换、跳转入口保持“当前状态已定义”和 FINAL/COMPLETED 一致。
3. 非法定义在 build 或启动期失败；重复状态、缺失目标、冲突触发组合有明确错误。
4. 合法复合规则可正确执行；畸形/过深表达式不栈溢出；AUTO 有执行预算。
5. 实例创建不静默覆盖；错误机器不能驱动别的机器的实例。
6. 将本次对应观察用例改成正确性断言，连同原测试纳入回归。

### 阶段 B：明确“可靠的应用内 FSM”边界

构建不可变 `CompiledDefinition`，预索引状态/事件与候选转换；引入独立 `ExecutionContext`、聚合 `ExecutionResult`、可查询失败状态和阶段化监听。

若只支持单进程，可用实例级串行执行作为明确保证，不必立即引入分布式平台。补齐并发取消、事件去重策略与只读快照，消除 F04、F08、F10–F12 中的主要问题。

验收应围绕可观测行为：同实例事件次序明确；副作用重试策略明确；结果能解释“为什么到达这个状态”；长时间运行有历史与输出的保留上限。

### 阶段 C：按明确需求增加外部可靠性

仅在确实需要跨进程恢复时开展：定义版本化、存储 CAS、状态提交协议、事件/动作幂等键、Outbox、快照升级、持久定时器和故障点测试。

对 LLM 调用，建议把非确定性决策作为有 ID、可记录的外部工作，其结果再驱动状态转换。避免让多个候选守卫无约束地重复调用模型。进一步定义超时、取消、结构化输出校验、重试上限和预算。

这一阶段工作量显著高于实现一个 Redis save/load。若目标已经是复杂长流程，直接使用成熟持久执行平台通常比继续扩大此内核责任面更划算。

### 阶段 D：形成可采用的公开库

补齐许可证、CI（至少覆盖声明支持的 JDK/Spring 组合）、正式版本与 CHANGELOG、Maven 发布步骤、API 兼容检查、依赖扫描、问题模板和贡献指南。

删除或明确标识未实现配置；文档逐项对齐真实契约。核心接受的模型范围与保证写入 README，未覆盖的长期执行/分布式场景也写清。

### 建议的目标架构

```mermaid
flowchart LR
    D[Builder / 注解定义] --> V[统一校验器]
    V --> C[不可变编译模型与索引]
    E[带 ID 的事件] --> Q[实例串行执行或版本协调]
    Q --> P[路由与转换计划]
    C --> P
    P --> X[有失败策略的动作执行]
    X --> R[聚合执行报告]
    X --> S[明确提交协议]
    S --> O[可选 Outbox / 外部动作投递]
```

这是职责边界建议，不要求把每个框都做成独立模块。若选择轻量组件路线，优先保留少量对象与清晰契约；不要为尚不存在的复杂场景预建一套平台。

## 13. 建议结论

**建议继续保留并改进这个项目，但先把“状态流转的正确性”做成它的核心竞争力。** 当前最有价值的投入是统一模型校验、失败语义、状态不变量、实例隔离和可解释执行结果。

用于教学、试验和可控短流程，它已经具备实用价值；用于关键业务与可恢复长期执行，当前仍缺少决定性保证。在完成阶段 A/B 前，不建议以“通用生产级状态机”或“完整 AI 编排引擎”的名义推广。

本次没有修改库实现或现有测试，也没有提交/推送审查材料。报告与独立复现项目保留在工作区，便于后续逐项修复和验收。

## 14. 官方对照资料

以下均在 2026-12-07 访问。分支文档可能继续变化；外部资料读取记录与内容摘要哈希见 [references.json](references.json)。这些材料不是对外部项目的完整安全或质量认证。

1. [COLA StateMachine 模块说明](https://github.com/alibaba/COLA/tree/master/cola-components/cola-component-statemachine)。
2. [COLA StateMachine 接口](https://github.com/alibaba/COLA/blob/master/cola-components/cola-component-statemachine/src/main/java/com/alibaba/cola/statemachine/StateMachine.java) 与 [Builder 接口](https://github.com/alibaba/COLA/blob/master/cola-components/cola-component-statemachine/src/main/java/com/alibaba/cola/statemachine/builder/StateMachineBuilder.java)。
3. [stateless4j 官方 README](https://github.com/stateless4j/stateless4j/blob/master/README.md)：层次状态、内部转换及主项目不支持并行状态的说明。
4. [Squirrel 官方 README](https://github.com/hekailiang/squirrel/blob/master/README.md)：层次、并行、历史、异步执行与数据/结构导出。
5. [Spring Statemachine 当前仓库 README](https://github.com/spring-projects/spring-statemachine/blob/main/README.adoc)：不再维护的明确声明。
6. [Spring Statemachine 参考文档](https://docs.spring.io/spring-statemachine/docs/current/reference/)：历史能力与集成接口。
7. [XState 官方 README](https://github.com/statelyai/xstate/blob/main/README.md)、[并行状态](https://stately.ai/docs/parallel-states)、[持久化与恢复](https://stately.ai/docs/persistence)。
8. [Temporal Workflow Execution](https://docs.temporal.io/workflow-execution)、[Activities](https://docs.temporal.io/activities)：持久执行、失败恢复、Activity 重试与幂等建议。

## 15. 附件与复跑

- [逐文件审查清单与测试分布](INVENTORY.md)
- [30 个观察用例、结果与复跑命令](REPRODUCTIONS.md)
- [原测试与覆盖率数据](metrics.json)
- [官方资料读取记录](references.json)
- [独立复现测试源码](repro/src/test/java/merak/fsm/review/ImplementationObservationsTest.java)

运行时应先确保 Maven 实际使用 JDK 17+。原测试与覆盖率：

```bash
mvn -s .mvn/public-settings.xml \
  org.jacoco:jacoco-maven-plugin:0.8.13:prepare-agent \
  verify org.jacoco:jacoco-maven-plugin:0.8.13:report
```

如需重新采集互不叠加的覆盖率数据，先清理各模块旧的 JaCoCo 执行文件或运行 clean。独立复现项目通过本机 Maven 仓库引用库，运行前应安装当前源码构建结果：

```bash
mvn -s .mvn/public-settings.xml -pl merak-fsm-spring -am -DskipTests install
mvn -s .mvn/public-settings.xml -f docs/review-2026-12-07/repro/pom.xml test
```

审查结论固定于上述提交，不自动代表之后修改的实现。
