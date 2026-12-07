# 独立边界观察用例

作者：zshuo336@gmail.com

基线：`8c38f67cae279479e76b47f71c9e0441cfca55a7`。本目录不属于根 Maven reactor，也不参与主项目 CI。8 项测试断言的是本次评估实际观察到的行为，不是期望行为验收标准。测试通过表示复现成功；修复相关问题后，观察断言可能失败，应将期望行为加入主测试。

## 复现方法

需要 JDK 17+，显式设置 JAVA_HOME，并检查 Wrapper 实际选择的 JDK。以下命令从 merak-fsm 仓库根目录运行，在临时目录导出固定基线，使用隔离的 Maven 本地仓库，避免其他开发快照干扰：

```bash
review_workspace=$(mktemp -d /tmp/merak-fsm-reassessment.XXXXXX)
git archive 8c38f67cae279479e76b47f71c9e0441cfca55a7 | tar -x -C "$review_workspace"
cp -R docs/reassessment-2026-12-07/repro "$review_workspace/reassessment-repro"
(
  set -e
  cd "$review_workspace"
  MAVEN_SKIP_RC=1 ./mvnw -s .mvn/public-settings.xml -B -ntp \
    -Dmaven.repo.local="$review_workspace/.m2" -DskipTests install
  MAVEN_SKIP_RC=1 ./mvnw -s .mvn/public-settings.xml -B -ntp \
    -Dmaven.repo.local="$review_workspace/.m2" -f reassessment-repro/pom.xml clean test
)
```

首次运行需要下载公开 Maven 依赖。仅执行本机内存动作，没有远程业务调用，不修改基线源码。安装步骤用于保证观察项目使用的 `1.0.0-SNAPSHOT` 对应固定提交。复现完成后可自行删除临时目录。

本轮实际在已核对 HEAD 的工作区重新构建、安装同一基线，然后使用 JDK 17 执行独立测试，结果为 8 tests、0 failures、0 errors、0 skipped；未采用隔离仓库重复下载依赖。上述临时导出方法供后续独立复现。

## 用例与报告映射

| 报告项 | 测试方法 | 成功复现的观察 |
| --- | --- | --- |
| R01 | explicitUnknownBeanReferenceFallsBackToSoleHandler | 不存在的显式引用回退到唯一处理器 |
| R02 | exhaustedCapacityStillExecutesEntryBeforeRejectingCreate | 容量拒绝发生在 entry 副作用之后 |
| R03 | updateCallbackRunsBeforeFailedCommit | 未提交更新已经通知上下文回调 |
| R04 | negativeAnnotationTimeoutSilentlyDisappears | 负注解超时及目标被丢弃 |
| R05 | finalStateTimeoutIsAcceptedButClearedOnEntry | 终态超时被接受但不能生效 |
| R06 | registryAcceptsAnAliasThatDisagreesWithMachineIdentity | 分拆注册的键与真实 ID 可不一致 |
| R07 | invalidNumericInputSelectsFallbackWithoutExposingFailedGuard | 非数字值触发规则错误后走兜底，错误候选未公开保留 |
| R08 | missingActionIdIsAcceptedAndReportedAsNull | 缺失 actionId 的动作执行成功并记录 null |

完整判断、证据和契约差异见 [评估报告](../REPORT.md)，测试统计见 [verification.json](../verification.json)。
