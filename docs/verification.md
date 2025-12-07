# 验证记录

作者：zshuo336@gmail.com

验证日期：2026-12-07（Asia/Shanghai）。本记录对应 [优化与验收记录](REMEDIATION.md) 中的本地改动；原审查基线为 `7b4a21840c32da3773a8f00aab95abc32a0383a8`。

## 构建与测试

使用 Maven Wrapper 3.9.9，分别在 JDK 17.0.8.1、JDK 21 执行：

```bash
MAVEN_SKIP_RC=1 ./mvnw -s .mvn/public-settings.xml -B -ntp \
  -Pquality,release,sbom clean verify
```

执行前通过 `JAVA_HOME` 选择对应 JDK。两套环境全部 5 个 Maven 模块构建成功，各通过 541 项测试，失败、错误和跳过均为 0：

| 模块 | JDK 17 测试数 | JDK 21 测试数 |
| --- | ---: | ---: |
| merak-fsm-core | 473 | 473 |
| merak-fsm-spring | 64 | 64 |
| examples/core | 2 | 2 |
| examples/spring | 2 | 2 |
| 合计 | 541 | 541 |

相较原始 484 项测试新增 57 项正确性回归测试。历史报告中的缺陷观察测试保留在审查目录，不加入正常验收测试。两套 JDK 的 JaCoCo 覆盖率相同：

| 模块 | 行覆盖率 | 分支覆盖率 |
| --- | ---: | ---: |
| Core | 92.48%（1316/1423） | 79.67%（619/777） |
| Spring | 94.98%（227/239） | 79.63%（86/108） |

Spotless 检查与 Core/Spring 行覆盖率 80%、分支覆盖率 60% 门槛均通过。release profile 成功生成源码与 Javadoc JAR；sbom profile 成功生成 CycloneDX 清单。各构建测试统计、覆盖率和当次制品摘要见 [verification-results.json](verification-results.json)。完整本机测试结果位于各模块 `target/surefire-reports`，覆盖率报告位于 `target/site/jacoco`。

依赖审计脚本的 4 项离线测试全部通过，覆盖正常结果、公告匹配、不完整响应、网络故障与过期成功报告替换：

```bash
python3 -m unittest discover -s scripts -p 'test_*.py'
```

## 实际运行

在 JDK 17 执行本机 `install` 后，分别实际运行两个入口，均退出码为 0，并观察到对应完成消息：

```bash
./mvnw -s .mvn/public-settings.xml -B -ntp -pl examples/core exec:java
# Core example: DONE

./mvnw -s .mvn/public-settings.xml -B -ntp -pl examples/spring exec:java
# Spring example: DONE
```

两个示例均使用内存上下文和本机动作，无需外部服务。

## 依赖与许可证

实际查询 OSV 后修复依赖版本公告匹配：Spring Boot 更新到 3.5.16、Spring Framework 6.2.19、Logback 1.5.34、SLF4J 2.0.18，并优先导入 Log4j BOM 2.25.6。

首次扫描有 6 个组件匹配公告；最终 SBOM 共 26 个组件，其中 22 个第三方 Maven 组件参与查询，匹配公告数为 0。原始结果分别保存在 [更新前记录](dependency-audit-before.json) 和 [最终记录](dependency-audit.json)。此结果仅代表该次 SBOM 范围内的公开版本公告匹配，不等于应用可利用性证明，也未覆盖构建插件和全部测试依赖。脚本对查询故障或不完整结果返回非零状态。

项目使用 Apache-2.0，根目录包含 LICENSE、NOTICE，POM 声明许可证，二进制与源码 JAR 的许可证资源已检查。Maven 分发包经官方 SHA-512 核验后固定 SHA-256：

```text
4ec3f26fb1a692473aea0235c300bd20f0f9fe741947c82c1234cefd76ac3a3c
```

## 独立性与能力边界

项目 Java 包以 `merak.fsm` 开头；自身作者和邮箱统一为 `zshuo336@gmail.com`。源码、文档、构建配置及制品条目已检查历史项目与组织标识，根 POM 不继承内部父项目。

内置存储仍为内存。多进程执行需要存储适配器实现后端原子 CAS 和覆盖整次操作的独占协调；外部副作用需要应用幂等或 Outbox，应用负责持久定时调度。详细契约见 [持久化说明](PERSISTENCE.md)，行为变更见 [迁移说明](MIGRATION.md)。

GitHub CI 已配置 JDK 17/21 检查、依赖审计和 PR 依赖差异检查，本记录未声称远端 CI 已运行。此次未发布制品。
