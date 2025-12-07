# 纯 Java 示例

作者：zshuo336@gmail.com

使用 `merak.fsm.core.StateMachineBuilder` 构建通用步骤流程。入口为 `CoreExample`，演示事件、规则拒绝与通过、自定义动作和暂停恢复；`CoreExampleTest` 另外覆盖超时和取消。

在项目根目录运行（JDK 17+）：

```bash
mvn -s .mvn/public-settings.xml install
mvn -s .mvn/public-settings.xml -pl examples/core exec:java
```

成功后日志显示 `Core example: DONE`。仅使用内存，不需要外部服务。

完整解释见 [使用教程](../../docs/tutorial.md)。
