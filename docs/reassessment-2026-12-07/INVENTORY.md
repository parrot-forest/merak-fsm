# 文件范围与证据清单

作者：zshuo336@gmail.com

基线：`8c38f67cae279479e76b47f71c9e0441cfca55a7`。物理行数包含注释与空行。清单覆盖构建模块内的全部主 Java 文件与测试文件；历史观察测试和本次独立观察模块不计入主项目规模。

| 文件 | 物理行 | 职责/范围 |
| --- | ---: | --- |
| [ActionExecutor.java](../../merak-fsm-core/src/main/java/merak/fsm/action/ActionExecutor.java) | 121 | 动作调度与阶段结果 |
| [ActionResult.java](../../merak-fsm-core/src/main/java/merak/fsm/action/ActionResult.java) | 94 | 动作调度与阶段结果 |
| [AlwaysTrueEvaluator.java](../../merak-fsm-core/src/main/java/merak/fsm/condition/AlwaysTrueEvaluator.java) | 24 | 内置条件与有界规则解释 |
| [RuleConditionEvaluator.java](../../merak-fsm-core/src/main/java/merak/fsm/condition/RuleConditionEvaluator.java) | 259 | 内置条件与有界规则解释 |
| [ContextValues.java](../../merak-fsm-core/src/main/java/merak/fsm/core/ContextValues.java) | 80 | 实例执行、上下文、Builder、注册表与结果 |
| [ExecutionOptions.java](../../merak-fsm-core/src/main/java/merak/fsm/core/ExecutionOptions.java) | 23 | 实例执行、上下文、Builder、注册表与结果 |
| [InstanceSnapshots.java](../../merak-fsm-core/src/main/java/merak/fsm/core/InstanceSnapshots.java) | 38 | 实例执行、上下文、Builder、注册表与结果 |
| [StateMachineBuilder.java](../../merak-fsm-core/src/main/java/merak/fsm/core/StateMachineBuilder.java) | 363 | 实例执行、上下文、Builder、注册表与结果 |
| [StateMachineEngine.java](../../merak-fsm-core/src/main/java/merak/fsm/core/StateMachineEngine.java) | 600 | 实例执行、上下文、Builder、注册表与结果 |
| [StateMachineInstance.java](../../merak-fsm-core/src/main/java/merak/fsm/core/StateMachineInstance.java) | 166 | 实例执行、上下文、Builder、注册表与结果 |
| [StateMachineRegistry.java](../../merak-fsm-core/src/main/java/merak/fsm/core/StateMachineRegistry.java) | 95 | 实例执行、上下文、Builder、注册表与结果 |
| [TransitionResult.java](../../merak-fsm-core/src/main/java/merak/fsm/core/TransitionResult.java) | 168 | 实例执行、上下文、Builder、注册表与结果 |
| [ActionDefinition.java](../../merak-fsm-core/src/main/java/merak/fsm/definition/ActionDefinition.java) | 75 | 定义 DTO、集中校验、快照与结构指纹 |
| [ConditionDefinition.java](../../merak-fsm-core/src/main/java/merak/fsm/definition/ConditionDefinition.java) | 62 | 定义 DTO、集中校验、快照与结构指纹 |
| [DefinitionSnapshots.java](../../merak-fsm-core/src/main/java/merak/fsm/definition/DefinitionSnapshots.java) | 189 | 定义 DTO、集中校验、快照与结构指纹 |
| [DefinitionValidator.java](../../merak-fsm-core/src/main/java/merak/fsm/definition/DefinitionValidator.java) | 121 | 定义 DTO、集中校验、快照与结构指纹 |
| [StateDefinition.java](../../merak-fsm-core/src/main/java/merak/fsm/definition/StateDefinition.java) | 53 | 定义 DTO、集中校验、快照与结构指纹 |
| [StateMachineDefinition.java](../../merak-fsm-core/src/main/java/merak/fsm/definition/StateMachineDefinition.java) | 72 | 定义 DTO、集中校验、快照与结构指纹 |
| [StateType.java](../../merak-fsm-core/src/main/java/merak/fsm/definition/StateType.java) | 17 | 定义 DTO、集中校验、快照与结构指纹 |
| [TransitionDefinition.java](../../merak-fsm-core/src/main/java/merak/fsm/definition/TransitionDefinition.java) | 54 | 定义 DTO、集中校验、快照与结构指纹 |
| [FSMException.java](../../merak-fsm-core/src/main/java/merak/fsm/exception/FSMException.java) | 43 | 异常类型 |
| [InstanceNotFoundException.java](../../merak-fsm-core/src/main/java/merak/fsm/exception/InstanceNotFoundException.java) | 17 | 异常类型 |
| [StateNotFoundException.java](../../merak-fsm-core/src/main/java/merak/fsm/exception/StateNotFoundException.java) | 24 | 异常类型 |
| [InMemoryPersistence.java](../../merak-fsm-core/src/main/java/merak/fsm/persistence/InMemoryPersistence.java) | 107 | 有界内存存储 |
| [RouteResult.java](../../merak-fsm-core/src/main/java/merak/fsm/router/RouteResult.java) | 49 | 索引路由与候选匹配 |
| [TransitionRouter.java](../../merak-fsm-core/src/main/java/merak/fsm/router/TransitionRouter.java) | 122 | 索引路由与候选匹配 |
| [ActionHandler.java](../../merak-fsm-core/src/main/java/merak/fsm/spi/ActionHandler.java) | 43 | 应用扩展接口与边界 DTO |
| [ActionType.java](../../merak-fsm-core/src/main/java/merak/fsm/spi/ActionType.java) | 26 | 应用扩展接口与边界 DTO |
| [ConditionEvaluator.java](../../merak-fsm-core/src/main/java/merak/fsm/spi/ConditionEvaluator.java) | 33 | 应用扩展接口与边界 DTO |
| [ConditionResult.java](../../merak-fsm-core/src/main/java/merak/fsm/spi/ConditionResult.java) | 50 | 应用扩展接口与边界 DTO |
| [ConditionType.java](../../merak-fsm-core/src/main/java/merak/fsm/spi/ConditionType.java) | 26 | 应用扩展接口与边界 DTO |
| [ContextAdapter.java](../../merak-fsm-core/src/main/java/merak/fsm/spi/ContextAdapter.java) | 15 | 应用扩展接口与边界 DTO |
| [ExecutionEvent.java](../../merak-fsm-core/src/main/java/merak/fsm/spi/ExecutionEvent.java) | 22 | 应用扩展接口与边界 DTO |
| [ExecutionListener.java](../../merak-fsm-core/src/main/java/merak/fsm/spi/ExecutionListener.java) | 11 | 应用扩展接口与边界 DTO |
| [InstanceStatus.java](../../merak-fsm-core/src/main/java/merak/fsm/spi/InstanceStatus.java) | 23 | 应用扩展接口与边界 DTO |
| [LLMGateway.java](../../merak-fsm-core/src/main/java/merak/fsm/spi/LLMGateway.java) | 29 | 应用扩展接口与边界 DTO |
| [LLMRequest.java](../../merak-fsm-core/src/main/java/merak/fsm/spi/LLMRequest.java) | 49 | 应用扩展接口与边界 DTO |
| [LLMResponse.java](../../merak-fsm-core/src/main/java/merak/fsm/spi/LLMResponse.java) | 38 | 应用扩展接口与边界 DTO |
| [PersistenceProvider.java](../../merak-fsm-core/src/main/java/merak/fsm/spi/PersistenceProvider.java) | 92 | 应用扩展接口与边界 DTO |
| [PromptResolver.java](../../merak-fsm-core/src/main/java/merak/fsm/spi/PromptResolver.java) | 20 | 应用扩展接口与边界 DTO |
| [ResolvedPrompt.java](../../merak-fsm-core/src/main/java/merak/fsm/spi/ResolvedPrompt.java) | 32 | 应用扩展接口与边界 DTO |
| [ResponseParser.java](../../merak-fsm-core/src/main/java/merak/fsm/spi/ResponseParser.java) | 27 | 应用扩展接口与边界 DTO |
| [ActionExecutorTest.java](../../merak-fsm-core/src/test/java/merak/fsm/action/ActionExecutorTest.java) | 389 | 行为/接口测试 |
| [ActionResultTest.java](../../merak-fsm-core/src/test/java/merak/fsm/action/ActionResultTest.java) | 445 | 行为/接口测试 |
| [AlwaysTrueEvaluatorTest.java](../../merak-fsm-core/src/test/java/merak/fsm/condition/AlwaysTrueEvaluatorTest.java) | 185 | 行为/接口测试 |
| [RuleConditionEvaluatorTest.java](../../merak-fsm-core/src/test/java/merak/fsm/condition/RuleConditionEvaluatorTest.java) | 454 | 行为/接口测试 |
| [RuntimeSafetyTest.java](../../merak-fsm-core/src/test/java/merak/fsm/core/RuntimeSafetyTest.java) | 936 | 行为/接口测试 |
| [StateMachineBuilderTest.java](../../merak-fsm-core/src/test/java/merak/fsm/core/StateMachineBuilderTest.java) | 620 | 行为/接口测试 |
| [StateMachineEngineTest.java](../../merak-fsm-core/src/test/java/merak/fsm/core/StateMachineEngineTest.java) | 883 | 行为/接口测试 |
| [StateMachineInstanceTest.java](../../merak-fsm-core/src/test/java/merak/fsm/core/StateMachineInstanceTest.java) | 471 | 行为/接口测试 |
| [StateMachineRegistryTest.java](../../merak-fsm-core/src/test/java/merak/fsm/core/StateMachineRegistryTest.java) | 430 | 行为/接口测试 |
| [TransitionResultTest.java](../../merak-fsm-core/src/test/java/merak/fsm/core/TransitionResultTest.java) | 424 | 行为/接口测试 |
| [ActionDefinitionTest.java](../../merak-fsm-core/src/test/java/merak/fsm/definition/ActionDefinitionTest.java) | 262 | 行为/接口测试 |
| [ConditionDefinitionTest.java](../../merak-fsm-core/src/test/java/merak/fsm/definition/ConditionDefinitionTest.java) | 272 | 行为/接口测试 |
| [StateMachineDefinitionTest.java](../../merak-fsm-core/src/test/java/merak/fsm/definition/StateMachineDefinitionTest.java) | 264 | 行为/接口测试 |
| [TransitionDefinitionTest.java](../../merak-fsm-core/src/test/java/merak/fsm/definition/TransitionDefinitionTest.java) | 296 | 行为/接口测试 |
| [FSMCoreIntegrationTest.java](../../merak-fsm-core/src/test/java/merak/fsm/integration/FSMCoreIntegrationTest.java) | 672 | 行为/接口测试 |
| [InMemoryPersistenceTest.java](../../merak-fsm-core/src/test/java/merak/fsm/persistence/InMemoryPersistenceTest.java) | 510 | 行为/接口测试 |
| [RouteResultTest.java](../../merak-fsm-core/src/test/java/merak/fsm/router/RouteResultTest.java) | 212 | 行为/接口测试 |
| [TransitionRouterTest.java](../../merak-fsm-core/src/test/java/merak/fsm/router/TransitionRouterTest.java) | 380 | 行为/接口测试 |
| [ConditionResultTest.java](../../merak-fsm-core/src/test/java/merak/fsm/spi/ConditionResultTest.java) | 284 | 行为/接口测试 |
| [Action.java](../../merak-fsm-spring/src/main/java/merak/fsm/spring/annotation/Action.java) | 27 | Spring 声明式模型注解 |
| [Actions.java](../../merak-fsm-spring/src/main/java/merak/fsm/spring/annotation/Actions.java) | 14 | Spring 声明式模型注解 |
| [Condition.java](../../merak-fsm-spring/src/main/java/merak/fsm/spring/annotation/Condition.java) | 25 | Spring 声明式模型注解 |
| [During.java](../../merak-fsm-spring/src/main/java/merak/fsm/spring/annotation/During.java) | 16 | Spring 声明式模型注解 |
| [FSMDefinition.java](../../merak-fsm-spring/src/main/java/merak/fsm/spring/annotation/FSMDefinition.java) | 28 | Spring 声明式模型注解 |
| [FSMState.java](../../merak-fsm-spring/src/main/java/merak/fsm/spring/annotation/FSMState.java) | 36 | Spring 声明式模型注解 |
| [FSMTransition.java](../../merak-fsm-spring/src/main/java/merak/fsm/spring/annotation/FSMTransition.java) | 32 | Spring 声明式模型注解 |
| [FSMTransitions.java](../../merak-fsm-spring/src/main/java/merak/fsm/spring/annotation/FSMTransitions.java) | 14 | Spring 声明式模型注解 |
| [OnEntry.java](../../merak-fsm-spring/src/main/java/merak/fsm/spring/annotation/OnEntry.java) | 16 | Spring 声明式模型注解 |
| [OnExit.java](../../merak-fsm-spring/src/main/java/merak/fsm/spring/annotation/OnExit.java) | 16 | Spring 声明式模型注解 |
| [OnTransition.java](../../merak-fsm-spring/src/main/java/merak/fsm/spring/annotation/OnTransition.java) | 16 | Spring 声明式模型注解 |
| [FSMAutoConfiguration.java](../../merak-fsm-spring/src/main/java/merak/fsm/spring/config/FSMAutoConfiguration.java) | 52 | Spring 自动配置、预算与绑定 |
| [FSMContextBinding.java](../../merak-fsm-spring/src/main/java/merak/fsm/spring/config/FSMContextBinding.java) | 19 | Spring 自动配置、预算与绑定 |
| [FSMPersistenceBinding.java](../../merak-fsm-spring/src/main/java/merak/fsm/spring/config/FSMPersistenceBinding.java) | 20 | Spring 自动配置、预算与绑定 |
| [FSMProperties.java](../../merak-fsm-spring/src/main/java/merak/fsm/spring/config/FSMProperties.java) | 27 | Spring 自动配置、预算与绑定 |
| [FSMAnnotationScanner.java](../../merak-fsm-spring/src/main/java/merak/fsm/spring/registry/FSMAnnotationScanner.java) | 253 | Spring 扫描和统一装配 |
| [FSMEngineFactory.java](../../merak-fsm-spring/src/main/java/merak/fsm/spring/registry/FSMEngineFactory.java) | 127 | Spring 扫描和统一装配 |
| [FSMAutoConfigurationTest.java](../../merak-fsm-spring/src/test/java/merak/fsm/spring/config/FSMAutoConfigurationTest.java) | 180 | 行为/接口测试 |
| [FSMSpringIntegrationTest.java](../../merak-fsm-spring/src/test/java/merak/fsm/spring/integration/FSMSpringIntegrationTest.java) | 333 | 行为/接口测试 |
| [SpringSafetyTest.java](../../merak-fsm-spring/src/test/java/merak/fsm/spring/integration/SpringSafetyTest.java) | 333 | 行为/接口测试 |
| [FSMAnnotationScannerTest.java](../../merak-fsm-spring/src/test/java/merak/fsm/spring/registry/FSMAnnotationScannerTest.java) | 436 | 行为/接口测试 |
| [CoreExample.java](../../examples/core/src/main/java/merak/fsm/examples/core/CoreExample.java) | 114 | 中立使用示例 |
| [CoreExampleTest.java](../../examples/core/src/test/java/merak/fsm/examples/core/CoreExampleTest.java) | 46 | 行为/接口测试 |
| [SpringExample.java](../../examples/spring/src/main/java/merak/fsm/examples/spring/SpringExample.java) | 38 | 中立使用示例 |
| [TutorialActions.java](../../examples/spring/src/main/java/merak/fsm/examples/spring/TutorialActions.java) | 37 | 中立使用示例 |
| [TutorialDefinition.java](../../examples/spring/src/main/java/merak/fsm/examples/spring/TutorialDefinition.java) | 61 | 中立使用示例 |
| [TutorialState.java](../../examples/spring/src/main/java/merak/fsm/examples/spring/TutorialState.java) | 15 | 中立使用示例 |
| [SpringExampleTest.java](../../examples/spring/src/test/java/merak/fsm/examples/spring/SpringExampleTest.java) | 65 | 行为/接口测试 |
