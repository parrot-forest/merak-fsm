# Spring 注解示例

作者：zshuo336@gmail.com

使用 Spring Boot 自动配置与注解描述通用步骤流程：

- `TutorialState`：中立状态枚举。
- `TutorialDefinition`：状态、进入/退出/状态中动作、事件、规则、优先级、超时和 AUTO 转换。
- `TutorialActions`：以显式分发表实现 FIXED 动作。
- `SpringExample`：创建无 Web 服务的容器，执行流程后关闭。
- `SpringExampleTest`：通过真实自动配置验证流程、超时和取消分支。

在项目根目录运行（JDK 17+）：

```bash
mvn -s .mvn/public-settings.xml install
mvn -s .mvn/public-settings.xml -pl examples/spring exec:java
```

成功后日志显示 `Spring example: DONE`。两次 `evaluate` 分别累计步骤计数，达到 2 后进入 PROCESSING，再自动进入 DONE。无需模型、数据库或网络服务。

完整解释见 [使用教程](../../docs/tutorial.md)。
