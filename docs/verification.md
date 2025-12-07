# 验证记录

作者：zshuo336@gmail.com

验证日期：2026-12-07（Asia/Shanghai）。环境：JDK 17.0.8.1、Maven 3.8.1，依赖通过公开 Maven Central 解析。

## 构建与测试

```bash
mvn -s .mvn/public-settings.xml verify
```

结果：全部 5 个 Maven 模块构建成功。

| 模块 | 测试数 | 失败 | 错误 | 跳过 |
| --- | ---: | ---: | ---: | ---: |
| merak-fsm-core | 432 | 0 | 0 | 0 |
| merak-fsm-spring | 48 | 0 | 0 | 0 |
| examples/core | 2 | 0 | 0 | 0 |
| examples/spring | 2 | 0 | 0 | 0 |
| 合计 | 484 | 0 | 0 | 0 |

可在各模块 `target/surefire-reports` 查看本机完整测试结果。

## 实际运行

完成本机 `install` 后，实际执行以下两个入口，均正常退出：

```bash
mvn -s .mvn/public-settings.xml -pl examples/core exec:java
# Core example: DONE

mvn -s .mvn/public-settings.xml -pl examples/spring exec:java
# Spring example: DONE
```

两个示例均使用内存上下文和本机动作。核心示例没有绑定 SLF4J 实现，运行时可能显示未配置日志提供者的提示；示例结果通过 JDK 日志输出。

## 独立性检查

- 77 个 Java 源文件的包名均以 `merak.fsm` 开头，且作者均为 `zshuo336@gmail.com`。
- 项目源码、文档和构建配置中的邮箱仅有 `zshuo336@gmail.com`。
- 检查文件路径、源码、资源和构建配置，已清理旧项目标识与组织命名；4 个 JAR 的条目路径也通过检查。
- 根 POM 不继承内部父项目，项目内依赖只使用新的 `merak.fsm` 坐标。
- Spring 两种自动配置发现资源均指向 `merak.fsm.spring.config.FSMAutoConfiguration`。
- 新目录已初始化独立 Git 仓库，没有复制既有提交历史或远程地址。

## 验证过程中修正的问题

- 规则解释器优先匹配 `>=`、`<=`，防止先匹配单字符比较符导致规则错误。
- `TransitionResult` 工厂方法复制动作输出；引擎操作会用本次累积输出替换该列表，避免丢失或重复输出。
- 输出测试遵循公开接口语义：从返回结果读取本次输出，并验证上下文中的临时帧已经清空。
- 修正 null 字面量断言，并将需要被引擎更新的测试上下文改为可变 Map。

超时调度、存储实现和同实例并发控制的边界见 [使用教程](tutorial.md) 与 [项目说明](../README.md)。
