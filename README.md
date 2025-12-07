# Merak FSM

一个独立的 Java 17 有限状态机库，提供事件驱动、规则路由、生命周期动作、超时目标、自动转换和持久化扩展接口。Spring Boot 集成为可选模块。

作者及联系邮箱：zshuo336@gmail.com

## 模块

| 路径 | Maven 坐标 | 用途 |
| --- | --- | --- |
| `merak-fsm-core` | `merak.fsm:merak-fsm-core` | 核心引擎、构建器、规则、内存持久化和 SPI |
| `merak-fsm-spring` | `merak.fsm:merak-fsm-spring` | 注解扫描、引擎注册与 Spring Boot 自动配置 |
| `examples/core` | `merak.fsm:merak-fsm-example-core` | 可运行的纯 Java 步骤示例 |
| `examples/spring` | `merak.fsm:merak-fsm-example-spring` | 可运行的 Spring 注解步骤示例 |

当前版本：`1.0.0-SNAPSHOT`。所有项目 Java 包均位于 `merak.fsm` 下。

## 构建与运行

需要 JDK 17 或更新版本，以及 Maven 3.6.3 或更新版本。先通过 `mvn -v` 检查 **Maven 实际使用的 Java 版本**。macOS 可用以下方式在当前终端选择 JDK 17：

```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 17)
```

在项目根目录运行：

```bash
# 使用公开 Maven Central，验证全部模块与测试
mvn -s .mvn/public-settings.xml verify

# 安装到本机 Maven 仓库，供独立应用和示例运行使用
mvn -s .mvn/public-settings.xml install

# 运行两个示例，成功后日志中均显示 DONE
mvn -s .mvn/public-settings.xml -pl examples/core exec:java
mvn -s .mvn/public-settings.xml -pl examples/spring exec:java
```

项目不依赖内部父 POM、私有仓库、远程配置中心、数据库或外部模型服务。提供的 settings 文件仅将依赖下载指向公开 Maven Central，不包含认证信息；也可按自己的公开镜像配置省略 `-s` 参数。

## 引入

纯 Java 应用：

```xml
<dependency>
    <groupId>merak.fsm</groupId>
    <artifactId>merak-fsm-core</artifactId>
    <version>1.0.0-SNAPSHOT</version>
</dependency>
```

Spring Boot 应用使用 `merak-fsm-spring`，会传递引入核心库：

```xml
<dependency>
    <groupId>merak.fsm</groupId>
    <artifactId>merak-fsm-spring</artifactId>
    <version>1.0.0-SNAPSHOT</version>
</dependency>
```

## 最小用法

```java
import merak.fsm.core.StateMachineBuilder;
import java.util.HashMap;
import java.util.Map;

enum Step { READY, DONE }

var engine = StateMachineBuilder.<Step, Map<String, Object>>create("steps", Step.class)
        .state(Step.READY).initial().end()
        .state(Step.DONE).finalState().end()
        .transition(Step.READY, Step.DONE).event("finish").always().end()
        .build();
engine.create("steps_001", new HashMap<>());
var result = engine.fire("steps_001", "finish", Map.of());
// result.isCompleted() == true
```

完整教程见 [使用教程](docs/tutorial.md)，运行说明也分别位于 [纯 Java 示例](examples/core/README.md) 和 [Spring 示例](examples/spring/README.md)。测试与实际运行结果见 [验证记录](docs/verification.md)。

## 扩展和边界

- `ActionHandler<C>`：为 `FIXED`、`LLM`、`AGENT`、`FLOW` 等动作类型提供实现。动作引用是标识，执行方式由处理器决定。
- `ConditionEvaluator<C>`：扩展条件类型；默认提供 ALWAYS、RULE，AUTO 由引擎在进入状态后处理。
- `PersistenceProvider<S, C>`：接入自己的存储。默认 `InMemoryPersistence` 保存对象引用，进程退出后数据丢失，不提供跨线程或跨进程的同实例串行执行保证。
- `LLMGateway`、`PromptResolver`、`ResponseParser`：仅定义接口；示例不调用模型服务。

`handleTimeout` 是显式路由入口，不检查经过时长，也不自带后台定时任务。应用应先检查是否到期再调用。`fsm.persistence.*`、`fsm.timeout.*` 是保留配置字段，当前不会自动创建外部存储或调度器；实际存储通过 `PersistenceProvider` 注入。

保持同一实例的事件串行执行。上下文使用可变 Map，输入与动作更新会合并进去。动作失败没有事务回滚语义；需要应用通过处理器和持久化策略定义失败处理。
