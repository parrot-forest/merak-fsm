<h1 align="center">Merak FSM</h1>

<p align="center">
  <strong>确定性、可审计的 Java 17 有限状态机引擎，支持 Spring Boot、R6RS Scheme 与 Parrot 多语言联邦</strong>
</p>

<p align="center">
  <a href="https://central.sonatype.com/artifact/io.github.parrot-forest/merak-fsm-core"><img src="https://img.shields.io/maven-central/v/io.github.parrot-forest/merak-fsm-core?label=Maven%20Central&color=blue" alt="Maven Central" /></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-Apache--2.0-green.svg" alt="License: Apache-2.0" /></a>
  <img src="https://img.shields.io/badge/Java-17%2B-orange.svg" alt="Java 17+" />
  <a href="CHANGELOG.md"><img src="https://img.shields.io/badge/Version-1.0.1-informational.svg" alt="Version 1.0.1" /></a>
</p>

<p align="center">
  <a href="README.md">English</a> | <strong>简体中文</strong>
</p>

---

## 简介

**Merak FSM** 是 [Parrot Forest](https://github.com/parrot-forest) 生态下的轻量级 Java 17 同步有限状态机库，专注于**定义冻结、确定性执行、幂等事件去重与清晰的状态快照契约**。核心模块零外部框架依赖，并按需提供 Spring Boot 自动装配、R6RS Scheme 声明式配置与脚本化动作/守卫、以及 Parrot Wire 1.0 跨语言组件接入。

### 核心特性

- **构建期严格校验与定义隔离**：在引擎构建前校验初始状态、目标可达性、重复标识、规则表达式、`AUTO` 环路与处理器完整性；运行态定义与外部 DTO 完全隔离，路由按状态预索引并按优先级预排序。
- **确定性生命周期与 Fail-Stop 语义**：支持状态级 `entry` / `exit` / `during` 动作与多动作转移；任意阶段失败或抛异常即刻中止后续阶段并标记 `FAILED`，返回完整阶段诊断、已完成动作、已产生输出与上下文变更。
- **并发串行化、幂等去重与版本快照**：同一实例通过存储提供者串行执行并执行 CAS 版本检查；支持基于 `eventId` 的有界幂等去重窗口、终态保护与显式 `reopen` 恢复、有界 `AUTO` 微步推进。
- **超时与完成延迟提示**：内置 `enteredAt` / `deadline` 超时状态推进（`handleTimeout` 附带版本与状态防过期校验）与可注入 `Clock` 的 `completionDelay` 提示，不隐式创建后台调度线程。
- **Scheme 声明式构图与多语言联邦**：通过 `merak-fsm-scheme` 使用 L0 `.sexp` / L1 `.ss` 定义完整状态机并嵌入受限 Scheme 动作与守卫；通过 `merak-fsm-parrot` 将状态机暴露为 Parrot `/user/merak-fsm` 跨语言服务（JSON + `+datum` 双协议）。

---

## 模块矩阵

| 模块 | Maven 坐标 (`io.github.parrot-forest:*`) | 说明 |
|---|---|---|
| `merak-fsm-core` | `merak-fsm-core:1.0.1` | 核心校验、执行引擎、规则求值、共享定义编译器、`ContextAdapter` / `PersistenceProvider` SPI |
| `merak-fsm-spring` | `merak-fsm-spring:1.0.1` | Spring Boot 注解扫描、严格 `fsm.*` 配置校验、按机器绑定持久化与上下文适配器 |
| `merak-fsm-scheme` | `merak-fsm-scheme:1.0.1` | `parrot-scheme-jvm` 双向集成、完整 L0/L1 `SchemeFsmConfigLoader` 与内联 `scheme-ast` 动作/守卫 |
| `merak-fsm-parrot` | `merak-fsm-parrot:1.0.1` | Parrot Wire 1.0 多语言联邦组件（`/user/merak-fsm`，支持 JSON 与 `+datum` 协商） |

---

## 快速开始

### 引入 Maven 依赖

纯 Java 项目引入 `merak-fsm-core`（Spring Boot 项目直接替换为 `merak-fsm-spring`）：

```xml
<dependency>
  <groupId>io.github.parrot-forest</groupId>
  <artifactId>merak-fsm-core</artifactId>
  <version>1.0.1</version>
</dependency>
```

### 最小 Java 示例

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
// 重复投递同一 eventId："event-001" -> result.isDuplicate() == true，不重复执行动作
```

### Spring Boot 配置示例

```yaml
fsm:
  enabled: true
  max-auto-steps: 128
  max-history: 1000
  max-output-history: 1000
  max-event-ids: 256
  max-instances: 10000
```

> 未知配置项会在启动阶段快速失败；外部持久化通过 `PersistenceProvider` 或 `FSMPersistenceBinding` 注入，自定义 POJO 上下文通过 `FSMContextBinding` 注册 `ContextAdapter<C>`。

---

## 执行边界与持久化约定

- **内存与外部存储**：默认内存实现使用固定条带锁与原子创建，不具备跨进程恢复能力；生产多实例部署须提供支持原子快照读写、CAS 与跨进程独占协调/Fencing 的 `PersistenceProvider`（详见 [持久化说明](docs/PERSISTENCE.md)）。
- **可观测性**：通过 `ExecutionListener` 订阅提交后的不可变执行事件，禁止在动作或监听器中同步嵌套修改同一状态机实例。
- **产品边界**：本库定位为确定性状态机内核，不内置分布式事务、Outbox 服务或后台定时调度线程；需要复杂 DAG / 长运行编排 / AI Agent 工作流时可与 [Merak](https://github.com/parrot-forest/merak) 协同使用。

---

## 文档与示例

- **使用与扩展**：[使用教程](docs/tutorial.md) · [持久化说明](docs/PERSISTENCE.md) · [Scheme 集成设计](docs/SCHEME-INTEGRATION-DESIGN.md) · [迁移指南](docs/MIGRATION.md) · [发布说明](docs/RELEASING.md)
- **可运行示例**：[`examples/core/`](examples/core)（纯 Java） · [`examples/spring/`](examples/spring)（Spring Boot） · [`examples/scheme/`](examples/scheme/README.md)（L0 `.sexp` / L1 `.ss` 状态机配置）

---

## 构建与测试

需要 JDK 17+（内置 Maven Wrapper 3.9.9）：

```sh
./mvnw -Pquality verify
./mvnw -pl examples/core exec:java
./mvnw -pl examples/spring exec:java
```

---

## Parrot Forest 生态

| 项目 | 定位 |
|---|---|
| **[parrot](https://github.com/parrot-forest/parrot)** | 多引擎 Rust Actor 框架与 Wire 1.0 多语言联邦运行时 |
| **[merak](https://github.com/parrot-forest/merak)** | 进程内与集群化的 Java 任务图、持久工作流与 AI Agent 运行时 |
| **[merak-fsm](https://github.com/parrot-forest/merak-fsm)** | 确定性 Java 17 有限状态机库（含 Spring / Scheme / Parrot 适配）*（本仓库）* |
| **[parrot-scheme-jvm](https://github.com/parrot-forest/parrot-scheme-jvm)** | 面向 JVM 的 R6RS Scheme 解释器、分层字节码沙箱与百万级 Actor 运行时 |
| **[parrot-scheme-rust](https://github.com/parrot-forest/parrot-scheme-rust)** | 面向嵌入式的 `no_std + alloc` Rust R6RS Scheme 字节码虚拟机 |

---

## 参与贡献

欢迎通过面向 `main` 分支的 Pull Request 参与贡献。较大的改动请先提交 Issue 讨论设计方案。
每个提交都必须带有可核验的作者身份（`git config user.name` / `user.email`），并在推送前确保
本地 `./tools/verify.sh` 通过。

---

## 更新日志与许可证

- **更新日志**：详见 [CHANGELOG.md](CHANGELOG.md)。
- **许可证**：基于 [Apache License 2.0](LICENSE) 开源。
