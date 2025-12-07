# 独立复现结果与复跑方法

作者：zshuo336@gmail.com

被审查提交：`7b4a21840c32da3773a8f00aab95abc32a0383a8`。

**30/30 观察用例通过：表示当前行为被复现，不表示库满足正确性要求。** 修复缺陷后应反转对应观察断言；不能把这些测试作为保持错误行为的兼容性规范。

## 运行

在项目根目录，并确保 Maven 使用 JDK 17+：

```bash
mvn -s .mvn/public-settings.xml -pl merak-fsm-spring -am -DskipTests install
mvn -s .mvn/public-settings.xml -f docs/review-2026-12-07/repro/pom.xml test
```

测试项目不在根 reactor 模块列表中，单独通过本机 Maven 仓库引用实现；执行前安装当前基线，避免误测旧制品。

复现包含两个受控的栈溢出观察；错误在测试边界捕获。并发观察通过两个独立快照和屏障控制读顺序，不是基于概率的压力测试。Action ID 观察通过密集生成查找同毫秒碰撞。

SnapshotStore 仅复制场景需要的字段，是隔离测试替身，不是可供生产使用的持久化实现。

## 观察用例

| 编号 | 对应问题 | 方法 | 实际观察 |
| --- | --- | --- | --- |
| R01 | F01 | [transitionFailureReportedAsSuccessfulCompletion](repro/src/test/java/merak/fsm/review/ImplementationObservationsTest.java#L59) | 转换动作 fail，结果仍 completed=true 且 actionResult.success=true |
| R02 | F01 | [entryFailureDoesNotStopCompletion](repro/src/test/java/merak/fsm/review/ImplementationObservationsTest.java#L72) | 进入动作 fail，仍进入完成状态 |
| R03 | F01 | [duringFailureStillRoutesWhenConditionMatches](repro/src/test/java/merak/fsm/review/ImplementationObservationsTest.java#L83) | During fail 后条件成立，仍完成转换 |
| R04 | F01 | [missingActionHandlerStillReportsCompletion](repro/src/test/java/merak/fsm/review/ImplementationObservationsTest.java#L94) | 缺少动作处理器，仍完成转换 |
| R05 | F05 | [duplicateCreateOverwritesExistingInstance](repro/src/test/java/merak/fsm/review/ImplementationObservationsTest.java#L102) | 相同实例 ID 再创建，覆盖状态、上下文与历史 |
| R06 | F06 | [creatingDirectlyInFinalStateLeavesRunningStatus](repro/src/test/java/merak/fsm/review/ImplementationObservationsTest.java#L113) | 直接创建到 FINAL，status 仍为 RUNNING |
| R07 | F06 | [jumpAcceptsUndefinedTargetAndDropsAuditReason](repro/src/test/java/merak/fsm/review/ImplementationObservationsTest.java#L121) | 跳到未定义状态，reason 未入转换历史 |
| R08 | F06 | [cancelRewritesAlreadyCompletedStatus](repro/src/test/java/merak/fsm/review/ImplementationObservationsTest.java#L131) | cancel 改写 COMPLETED 为 CANCELLED |
| R09 | F06 | [jumpOutOfFinalStateKeepsCompletedStatus](repro/src/test/java/merak/fsm/review/ImplementationObservationsTest.java#L140) | 跳出 FINAL 后 status 仍为 COMPLETED |
| R10 | F02 | [parenthesizedLogicalRuleOverflowsStack](repro/src/test/java/merak/fsm/review/ImplementationObservationsTest.java#L150) | 含逻辑运算的外层括号规则触发 StackOverflowError |
| R11 | F02 | [quotedLogicalOperatorIsParsedAsSyntax](repro/src/test/java/merak/fsm/review/ImplementationObservationsTest.java#L158) | 引号内 || 被当作语法，匹配返回 false |
| R12 | F02 | [doubleConversionLosesLongComparisonPrecision](repro/src/test/java/merak/fsm/review/ImplementationObservationsTest.java#L165) | 超出 double 精确整数范围的 Long 比较返回错误结果 |
| R13 | F02 | [emptyRuleIsUnconditionallySatisfied](repro/src/test/java/merak/fsm/review/ImplementationObservationsTest.java#L172) | 空规则无条件满足；作为边界观察而非新缺陷断言 |
| R14 | F08 | [partialFailureDropsEarlierOutputsButKeepsContextMutation](repro/src/test/java/merak/fsm/review/ImplementationObservationsTest.java#L178) | 后续动作 fail 导致先前输出丢失，但上下文已改 |
| R15 | F08 | [exitOutputsAreDroppedAlthoughExitUpdatesAreApplied](repro/src/test/java/merak/fsm/review/ImplementationObservationsTest.java#L192) | exit 更新已应用，exit 输出未收集，公共更新摘要为空 |
| R16 | F08 | [conditionMetadataAndExtractedDataAreNotPropagated](repro/src/test/java/merak/fsm/review/ImplementationObservationsTest.java#L207) | 条件分支、提取数据没有进入公共结果/上下文 |
| R17 | F10 | [pojoInputIsIgnored](repro/src/test/java/merak/fsm/review/ImplementationObservationsTest.java#L226) | POJO 上下文忽略输入 Map 更新 |
| R18 | 架构/定义 | [definitionsCanBeMutatedAfterEngineConstruction](repro/src/test/java/merak/fsm/review/ImplementationObservationsTest.java#L236) | 修改公开定义中的转换列表立即改变执行行为 |
| R19 | F05 | [sharedPersistenceAllowsOneEngineToOperateAnotherMachinesInstance](repro/src/test/java/merak/fsm/review/ImplementationObservationsTest.java#L244) | 共享存储下，一个引擎可驱动另一机器的实例 |
| R20 | F04/F09 | [concurrentSameInstanceEventsRepeatSideEffects](repro/src/test/java/merak/fsm/review/ImplementationObservationsTest.java#L293) | 两个相同起始快照并发，动作执行两次且均报告完成 |
| R21 | F09 | [outputFramesArePassedToPersistenceBeforeTheyAreConsumed](repro/src/test/java/merak/fsm/review/ImplementationObservationsTest.java#L312) | 输出帧消费前已经传给持久化 save |
| R22 | F07 | [buildAcceptsUndefinedTransitionTarget](repro/src/test/java/merak/fsm/review/ImplementationObservationsTest.java#L326) | 构建时接受未定义目标，运行时进入该目标 |
| R23 | F07 | [malformedSpringDefinitionDoesNotFailApplicationStartup](repro/src/test/java/merak/fsm/review/ImplementationObservationsTest.java#L339) | 错误 Spring 定义未使应用启动失败，但引擎不存在 |
| R24 | F07 | [inheritedStateMethodsAreNotScanned](repro/src/test/java/merak/fsm/review/ImplementationObservationsTest.java#L356) | 继承的状态方法未被扫描 |
| R25 | F11 | [handlersOfTheSameTypeSilentlyOverwriteEachOther](repro/src/test/java/merak/fsm/review/ImplementationObservationsTest.java#L363) | 相同类型处理器后注册覆盖前注册 |
| R26 | F03 | [autoTransitionIgnoresItsConfiguredEvent](repro/src/test/java/merak/fsm/review/ImplementationObservationsTest.java#L372) | AUTO 在未发送其配置事件时直接执行 |
| R27 | F03 | [autoCycleOverflowsStack](repro/src/test/java/merak/fsm/review/ImplementationObservationsTest.java#L380) | AUTO 自环触发 StackOverflowError |
| R28 | F14 | [actionFactoryIdsCollideWithinOneMillisecond](repro/src/test/java/merak/fsm/review/ImplementationObservationsTest.java#L388) | 同毫秒内工厂动作 ID 发生碰撞 |
| R29 | F08 | [actionOnlyUpdatesDoNotNotifyContextCallback](repro/src/test/java/merak/fsm/review/ImplementationObservationsTest.java#L398) | 仅由动作产生的更新未触发 contextUpdateCallback |
| R30 | F13 | [immediateTimeoutDoesNotCheckDeadline](repro/src/test/java/merak/fsm/review/ImplementationObservationsTest.java#L410) | 配置 30 天超时后立即调用 handleTimeout 也会完成 |

## 结果

| 测试 | 失败 | 错误 | 跳过 |
| ---: | ---: | ---: | ---: |
| 30 | 0 | 0 | 0 |

结构化结果见 [reproduction-results.json](reproduction-results.json)。原有模块的 484 个测试与该独立项目分开统计。
