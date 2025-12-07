# 逐文件审查清单与测试分布

作者：zshuo336@gmail.com

基线：`7b4a21840c32da3773a8f00aab95abc32a0383a8`。共 91 个受版本控制文件；本目录新增的审查材料不计入基线。

主源码逐文件检查职责与边界；测试清单覆盖全部测试类，重点复核失败、并发、规则、生命周期与 Spring 边界断言。

## 主源码（54 个 Java 文件）

| 文件 | 物理行数 | 审查要点 |
| --- | ---: | --- |
| [examples/core/src/main/java/merak/fsm/examples/core/CoreExample.java](../../examples/core/src/main/java/merak/fsm/examples/core/CoreExample.java) | 80 | 纯 Java 可执行示例；规则、动作、暂停恢复 |
| [examples/spring/src/main/java/merak/fsm/examples/spring/SpringExample.java](../../examples/spring/src/main/java/merak/fsm/examples/spring/SpringExample.java) | 36 | 真实 Boot 容器示例入口；无 Web，执行后关闭 |
| [examples/spring/src/main/java/merak/fsm/examples/spring/TutorialActions.java](../../examples/spring/src/main/java/merak/fsm/examples/spring/TutorialActions.java) | 35 | 本机动作分派；无外部依赖 |
| [examples/spring/src/main/java/merak/fsm/examples/spring/TutorialDefinition.java](../../examples/spring/src/main/java/merak/fsm/examples/spring/TutorialDefinition.java) | 57 | 声明事件、规则、AUTO、超时和生命周期动作 |
| [examples/spring/src/main/java/merak/fsm/examples/spring/TutorialState.java](../../examples/spring/src/main/java/merak/fsm/examples/spring/TutorialState.java) | 8 | 中立状态枚举 |
| [merak-fsm-core/src/main/java/merak/fsm/action/ActionExecutor.java](../../merak-fsm-core/src/main/java/merak/fsm/action/ActionExecutor.java) | 152 | 按动作类型分派、顺序执行与立即合并更新；重点检查失败聚合与覆盖行为 |
| [merak-fsm-core/src/main/java/merak/fsm/action/ActionResult.java](../../merak-fsm-core/src/main/java/merak/fsm/action/ActionResult.java) | 116 | 动作输出、更新、异常和停止序列标志的可变 DTO |
| [merak-fsm-core/src/main/java/merak/fsm/condition/AlwaysTrueEvaluator.java](../../merak-fsm-core/src/main/java/merak/fsm/condition/AlwaysTrueEvaluator.java) | 26 | 无条件满足求值器；路由器对 ALWAYS 还有内置短路 |
| [merak-fsm-core/src/main/java/merak/fsm/condition/RuleConditionEvaluator.java](../../merak-fsm-core/src/main/java/merak/fsm/condition/RuleConditionEvaluator.java) | 273 | 轻量规则解析、反射/Map 取值和类型比较；重点复现递归与精度 |
| [merak-fsm-core/src/main/java/merak/fsm/core/StateMachineBuilder.java](../../merak-fsm-core/src/main/java/merak/fsm/core/StateMachineBuilder.java) | 319 | 定义与引擎构造；缺少统一验证、冻结和 completionDelay 对称入口 |
| [merak-fsm-core/src/main/java/merak/fsm/core/StateMachineEngine.java](../../merak-fsm-core/src/main/java/merak/fsm/core/StateMachineEngine.java) | 638 | 实例生命周期、动作、路由、输出、存储与 AUTO；主要正确性审查对象 |
| [merak-fsm-core/src/main/java/merak/fsm/core/StateMachineInstance.java](../../merak-fsm-core/src/main/java/merak/fsm/core/StateMachineInstance.java) | 166 | 可变执行实例、状态、上下文、时间与转换历史 |
| [merak-fsm-core/src/main/java/merak/fsm/core/StateMachineRegistry.java](../../merak-fsm-core/src/main/java/merak/fsm/core/StateMachineRegistry.java) | 151 | 按 ID 管理定义和引擎；检查前缀查找与可修改 keySet |
| [merak-fsm-core/src/main/java/merak/fsm/core/TransitionResult.java](../../merak-fsm-core/src/main/java/merak/fsm/core/TransitionResult.java) | 160 | 公开执行结果与工厂；核对字段是否由引擎实际填充 |
| [merak-fsm-core/src/main/java/merak/fsm/definition/ActionDefinition.java](../../merak-fsm-core/src/main/java/merak/fsm/definition/ActionDefinition.java) | 97 | 动作模型与时间戳 ID 工厂；检查稳定性/碰撞 |
| [merak-fsm-core/src/main/java/merak/fsm/definition/ConditionDefinition.java](../../merak-fsm-core/src/main/java/merak/fsm/definition/ConditionDefinition.java) | 85 | 守卫模型、规则/模型引用与参数；注释与实际规则语言不一致 |
| [merak-fsm-core/src/main/java/merak/fsm/definition/StateDefinition.java](../../merak-fsm-core/src/main/java/merak/fsm/definition/StateDefinition.java) | 76 | 进入/退出/状态中动作、超时与结束延迟配置 |
| [merak-fsm-core/src/main/java/merak/fsm/definition/StateMachineDefinition.java](../../merak-fsm-core/src/main/java/merak/fsm/definition/StateMachineDefinition.java) | 96 | 可变状态图；按状态/转换线性查找；无编译验证 |
| [merak-fsm-core/src/main/java/merak/fsm/definition/StateType.java](../../merak-fsm-core/src/main/java/merak/fsm/definition/StateType.java) | 24 | INITIAL / NORMAL / FINAL 状态类型 |
| [merak-fsm-core/src/main/java/merak/fsm/definition/TransitionDefinition.java](../../merak-fsm-core/src/main/java/merak/fsm/definition/TransitionDefinition.java) | 81 | 事件、条件、动作、优先级及触发类型判定 |
| [merak-fsm-core/src/main/java/merak/fsm/exception/FSMException.java](../../merak-fsm-core/src/main/java/merak/fsm/exception/FSMException.java) | 44 | 带实例/机器元信息的异常基类；未形成统一执行错误模型 |
| [merak-fsm-core/src/main/java/merak/fsm/exception/InstanceNotFoundException.java](../../merak-fsm-core/src/main/java/merak/fsm/exception/InstanceNotFoundException.java) | 17 | 实例不存在异常；引擎常以返回值或 IllegalArgumentException 表达该情况 |
| [merak-fsm-core/src/main/java/merak/fsm/exception/StateNotFoundException.java](../../merak-fsm-core/src/main/java/merak/fsm/exception/StateNotFoundException.java) | 25 | 未定义状态异常；不是全部状态入口的统一校验路径 |
| [merak-fsm-core/src/main/java/merak/fsm/persistence/InMemoryPersistence.java](../../merak-fsm-core/src/main/java/merak/fsm/persistence/InMemoryPersistence.java) | 86 | ConcurrentHashMap 保存内部实例引用；无实例级隔离/版本/保留上限 |
| [merak-fsm-core/src/main/java/merak/fsm/router/RouteResult.java](../../merak-fsm-core/src/main/java/merak/fsm/router/RouteResult.java) | 64 | 候选转换与条件结果的内部路由 DTO |
| [merak-fsm-core/src/main/java/merak/fsm/router/TransitionRouter.java](../../merak-fsm-core/src/main/java/merak/fsm/router/TransitionRouter.java) | 170 | 事件/无事件/AUTO/超时路由与优先级；每次筛选排序 |
| [merak-fsm-core/src/main/java/merak/fsm/spi/ActionHandler.java](../../merak-fsm-core/src/main/java/merak/fsm/spi/ActionHandler.java) | 40 | 动作 SPI；getHandlerId 尚未参与执行器索引 |
| [merak-fsm-core/src/main/java/merak/fsm/spi/ActionType.java](../../merak-fsm-core/src/main/java/merak/fsm/spi/ActionType.java) | 39 | 闭合动作类型枚举；多个类型没有默认实现 |
| [merak-fsm-core/src/main/java/merak/fsm/spi/ConditionEvaluator.java](../../merak-fsm-core/src/main/java/merak/fsm/spi/ConditionEvaluator.java) | 30 | 条件扩展接口；无通用求值预算和类型隔离 |
| [merak-fsm-core/src/main/java/merak/fsm/spi/ConditionResult.java](../../merak-fsm-core/src/main/java/merak/fsm/spi/ConditionResult.java) | 69 | 匹配、置信度、提取数据；结果未贯通到引擎公共返回值 |
| [merak-fsm-core/src/main/java/merak/fsm/spi/ConditionType.java](../../merak-fsm-core/src/main/java/merak/fsm/spi/ConditionType.java) | 36 | 规则、模型、组合、ALWAYS 和 AUTO 类型 |
| [merak-fsm-core/src/main/java/merak/fsm/spi/InstanceStatus.java](../../merak-fsm-core/src/main/java/merak/fsm/spi/InstanceStatus.java) | 34 | 运行、暂停、完成、失败、取消；缺少集中转换约束 |
| [merak-fsm-core/src/main/java/merak/fsm/spi/LLMGateway.java](../../merak-fsm-core/src/main/java/merak/fsm/spi/LLMGateway.java) | 29 | 同步/回调式模型接口；无默认适配与取消/背压协议 |
| [merak-fsm-core/src/main/java/merak/fsm/spi/LLMRequest.java](../../merak-fsm-core/src/main/java/merak/fsm/spi/LLMRequest.java) | 65 | 模型请求 DTO 与嵌套 Message |
| [merak-fsm-core/src/main/java/merak/fsm/spi/LLMResponse.java](../../merak-fsm-core/src/main/java/merak/fsm/spi/LLMResponse.java) | 54 | 模型响应 DTO 与成功/失败工厂 |
| [merak-fsm-core/src/main/java/merak/fsm/spi/PersistenceProvider.java](../../merak-fsm-core/src/main/java/merak/fsm/spi/PersistenceProvider.java) | 57 | save/load/delete/existence/query SPI；无 CAS、事务或定义版本 |
| [merak-fsm-core/src/main/java/merak/fsm/spi/PromptResolver.java](../../merak-fsm-core/src/main/java/merak/fsm/spi/PromptResolver.java) | 21 | 提示模板解析接口；无内置实现 |
| [merak-fsm-core/src/main/java/merak/fsm/spi/ResolvedPrompt.java](../../merak-fsm-core/src/main/java/merak/fsm/spi/ResolvedPrompt.java) | 43 | 解析后的提示 DTO |
| [merak-fsm-core/src/main/java/merak/fsm/spi/ResponseParser.java](../../merak-fsm-core/src/main/java/merak/fsm/spi/ResponseParser.java) | 28 | 模型输出解析接口；无内置校验实现 |
| [merak-fsm-spring/src/main/java/merak/fsm/spring/annotation/Action.java](../../merak-fsm-spring/src/main/java/merak/fsm/spring/annotation/Action.java) | 36 | 动作注解；ref 需由应用处理器解释 |
| [merak-fsm-spring/src/main/java/merak/fsm/spring/annotation/Actions.java](../../merak-fsm-spring/src/main/java/merak/fsm/spring/annotation/Actions.java) | 15 | 可重复动作注解容器 |
| [merak-fsm-spring/src/main/java/merak/fsm/spring/annotation/Condition.java](../../merak-fsm-spring/src/main/java/merak/fsm/spring/annotation/Condition.java) | 33 | 条件注解；SpEL 描述不符合内置实现 |
| [merak-fsm-spring/src/main/java/merak/fsm/spring/annotation/During.java](../../merak-fsm-spring/src/main/java/merak/fsm/spring/annotation/During.java) | 19 | 状态中动作注解；核对 fire/evaluate 时机差异 |
| [merak-fsm-spring/src/main/java/merak/fsm/spring/annotation/FSMDefinition.java](../../merak-fsm-spring/src/main/java/merak/fsm/spring/annotation/FSMDefinition.java) | 38 | 状态机声明及 Component 元注解 |
| [merak-fsm-spring/src/main/java/merak/fsm/spring/annotation/FSMState.java](../../merak-fsm-spring/src/main/java/merak/fsm/spring/annotation/FSMState.java) | 49 | 状态、超时与结束延迟声明 |
| [merak-fsm-spring/src/main/java/merak/fsm/spring/annotation/FSMTransition.java](../../merak-fsm-spring/src/main/java/merak/fsm/spring/annotation/FSMTransition.java) | 45 | 可重复转换声明；未限制冲突的 event/AUTO 组合 |
| [merak-fsm-spring/src/main/java/merak/fsm/spring/annotation/FSMTransitions.java](../../merak-fsm-spring/src/main/java/merak/fsm/spring/annotation/FSMTransitions.java) | 15 | 可重复转换注解容器 |
| [merak-fsm-spring/src/main/java/merak/fsm/spring/annotation/OnEntry.java](../../merak-fsm-spring/src/main/java/merak/fsm/spring/annotation/OnEntry.java) | 19 | 进入动作声明 |
| [merak-fsm-spring/src/main/java/merak/fsm/spring/annotation/OnExit.java](../../merak-fsm-spring/src/main/java/merak/fsm/spring/annotation/OnExit.java) | 19 | 退出动作声明；输出与更新实际行为需要区分 |
| [merak-fsm-spring/src/main/java/merak/fsm/spring/annotation/OnTransition.java](../../merak-fsm-spring/src/main/java/merak/fsm/spring/annotation/OnTransition.java) | 19 | 转换动作声明 |
| [merak-fsm-spring/src/main/java/merak/fsm/spring/config/FSMAutoConfiguration.java](../../merak-fsm-spring/src/main/java/merak/fsm/spring/config/FSMAutoConfiguration.java) | 54 | 条件开关和默认 Bean；核对 Boot 发现元数据与容器测试 |
| [merak-fsm-spring/src/main/java/merak/fsm/spring/config/FSMProperties.java](../../merak-fsm-spring/src/main/java/merak/fsm/spring/config/FSMProperties.java) | 65 | 配置绑定；多数存储/超时字段不驱动实现 |
| [merak-fsm-spring/src/main/java/merak/fsm/spring/registry/FSMAnnotationScanner.java](../../merak-fsm-spring/src/main/java/merak/fsm/spring/registry/FSMAnnotationScanner.java) | 225 | Bean 后处理扫描；检查吞异常、反射顺序、继承与模型校验 |
| [merak-fsm-spring/src/main/java/merak/fsm/spring/registry/FSMEngineFactory.java](../../merak-fsm-spring/src/main/java/merak/fsm/spring/registry/FSMEngineFactory.java) | 146 | 组装执行器并注册；全局处理器与共享存储的作用域/类型契约 |

## 测试（23 个 Java 文件）

| 文件 | 执行测试数 | 物理行数 |
| --- | ---: | ---: |
| [examples/core/src/test/java/merak/fsm/examples/core/CoreExampleTest.java](../../examples/core/src/test/java/merak/fsm/examples/core/CoreExampleTest.java) | 2 | 41 |
| [examples/spring/src/test/java/merak/fsm/examples/spring/SpringExampleTest.java](../../examples/spring/src/test/java/merak/fsm/examples/spring/SpringExampleTest.java) | 2 | 47 |
| [merak-fsm-core/src/test/java/merak/fsm/action/ActionExecutorTest.java](../../merak-fsm-core/src/test/java/merak/fsm/action/ActionExecutorTest.java) | 22 | 409 |
| [merak-fsm-core/src/test/java/merak/fsm/action/ActionResultTest.java](../../merak-fsm-core/src/test/java/merak/fsm/action/ActionResultTest.java) | 31 | 451 |
| [merak-fsm-core/src/test/java/merak/fsm/condition/AlwaysTrueEvaluatorTest.java](../../merak-fsm-core/src/test/java/merak/fsm/condition/AlwaysTrueEvaluatorTest.java) | 12 | 186 |
| [merak-fsm-core/src/test/java/merak/fsm/condition/RuleConditionEvaluatorTest.java](../../merak-fsm-core/src/test/java/merak/fsm/condition/RuleConditionEvaluatorTest.java) | 34 | 459 |
| [merak-fsm-core/src/test/java/merak/fsm/core/StateMachineBuilderTest.java](../../merak-fsm-core/src/test/java/merak/fsm/core/StateMachineBuilderTest.java) | 29 | 532 |
| [merak-fsm-core/src/test/java/merak/fsm/core/StateMachineEngineTest.java](../../merak-fsm-core/src/test/java/merak/fsm/core/StateMachineEngineTest.java) | 46 | 875 |
| [merak-fsm-core/src/test/java/merak/fsm/core/StateMachineInstanceTest.java](../../merak-fsm-core/src/test/java/merak/fsm/core/StateMachineInstanceTest.java) | 29 | 457 |
| [merak-fsm-core/src/test/java/merak/fsm/core/StateMachineRegistryTest.java](../../merak-fsm-core/src/test/java/merak/fsm/core/StateMachineRegistryTest.java) | 30 | 436 |
| [merak-fsm-core/src/test/java/merak/fsm/core/TransitionResultTest.java](../../merak-fsm-core/src/test/java/merak/fsm/core/TransitionResultTest.java) | 29 | 419 |
| [merak-fsm-core/src/test/java/merak/fsm/definition/ActionDefinitionTest.java](../../merak-fsm-core/src/test/java/merak/fsm/definition/ActionDefinitionTest.java) | 17 | 268 |
| [merak-fsm-core/src/test/java/merak/fsm/definition/ConditionDefinitionTest.java](../../merak-fsm-core/src/test/java/merak/fsm/definition/ConditionDefinitionTest.java) | 19 | 277 |
| [merak-fsm-core/src/test/java/merak/fsm/definition/StateMachineDefinitionTest.java](../../merak-fsm-core/src/test/java/merak/fsm/definition/StateMachineDefinitionTest.java) | 13 | 242 |
| [merak-fsm-core/src/test/java/merak/fsm/definition/TransitionDefinitionTest.java](../../merak-fsm-core/src/test/java/merak/fsm/definition/TransitionDefinitionTest.java) | 18 | 301 |
| [merak-fsm-core/src/test/java/merak/fsm/integration/FSMCoreIntegrationTest.java](../../merak-fsm-core/src/test/java/merak/fsm/integration/FSMCoreIntegrationTest.java) | 19 | 637 |
| [merak-fsm-core/src/test/java/merak/fsm/persistence/InMemoryPersistenceTest.java](../../merak-fsm-core/src/test/java/merak/fsm/persistence/InMemoryPersistenceTest.java) | 34 | 497 |
| [merak-fsm-core/src/test/java/merak/fsm/router/RouteResultTest.java](../../merak-fsm-core/src/test/java/merak/fsm/router/RouteResultTest.java) | 12 | 214 |
| [merak-fsm-core/src/test/java/merak/fsm/router/TransitionRouterTest.java](../../merak-fsm-core/src/test/java/merak/fsm/router/TransitionRouterTest.java) | 18 | 349 |
| [merak-fsm-core/src/test/java/merak/fsm/spi/ConditionResultTest.java](../../merak-fsm-core/src/test/java/merak/fsm/spi/ConditionResultTest.java) | 20 | 289 |
| [merak-fsm-spring/src/test/java/merak/fsm/spring/config/FSMAutoConfigurationTest.java](../../merak-fsm-spring/src/test/java/merak/fsm/spring/config/FSMAutoConfigurationTest.java) | 12 | 172 |
| [merak-fsm-spring/src/test/java/merak/fsm/spring/integration/FSMSpringIntegrationTest.java](../../merak-fsm-spring/src/test/java/merak/fsm/spring/integration/FSMSpringIntegrationTest.java) | 9 | 318 |
| [merak-fsm-spring/src/test/java/merak/fsm/spring/registry/FSMAnnotationScannerTest.java](../../merak-fsm-spring/src/test/java/merak/fsm/spring/registry/FSMAnnotationScannerTest.java) | 27 | 413 |

执行测试数来自 Surefire XML，将嵌套测试类汇总到所属顶层类，不用方法名或文件行数推算测试数。

## 构建、资源与文档（14 个文件）

| 文件 | 检查内容 |
| --- | --- |
| [.gitignore](../../.gitignore) | 版本控制排除范围 |
| [.mvn/public-settings.xml](../../.mvn/public-settings.xml) | 公开仓库解析、无凭据的可复现构建 |
| [README.md](../../README.md) | 使用方式、示例、配置承诺及与实际实现一致性 |
| [docs/tutorial.md](../../docs/tutorial.md) | 使用方式、示例、配置承诺及与实际实现一致性 |
| [docs/verification.md](../../docs/verification.md) | 使用方式、示例、配置承诺及与实际实现一致性 |
| [examples/core/README.md](../../examples/core/README.md) | 使用方式、示例、配置承诺及与实际实现一致性 |
| [examples/core/pom.xml](../../examples/core/pom.xml) | 父子关系、依赖、插件、测试、版本约束与发布配置 |
| [examples/spring/README.md](../../examples/spring/README.md) | 使用方式、示例、配置承诺及与实际实现一致性 |
| [examples/spring/pom.xml](../../examples/spring/pom.xml) | 父子关系、依赖、插件、测试、版本约束与发布配置 |
| [merak-fsm-core/pom.xml](../../merak-fsm-core/pom.xml) | 父子关系、依赖、插件、测试、版本约束与发布配置 |
| [merak-fsm-spring/pom.xml](../../merak-fsm-spring/pom.xml) | 父子关系、依赖、插件、测试、版本约束与发布配置 |
| [merak-fsm-spring/src/main/resources/META-INF/spring.factories](../../merak-fsm-spring/src/main/resources/META-INF/spring.factories) | 自动配置类名、发现入口与包名一致性 |
| [merak-fsm-spring/src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports](../../merak-fsm-spring/src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports) | 自动配置类名、发现入口与包名一致性 |
| [pom.xml](../../pom.xml) | 父子关系、依赖、插件、测试、版本约束与发布配置 |
