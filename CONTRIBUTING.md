# Contributing

作者：zshuo336@gmail.com

需要 JDK 17+。提交前运行：

```bash
./mvnw -s .mvn/public-settings.xml -Pquality spotless:apply
./mvnw -s .mvn/public-settings.xml -Pquality verify
```

行为变更应包含能验证实际契约的回归测试，尤其是动作失败、存储故障、状态不变量、并发和版本迁移。不要用测试数量、覆盖率或单纯 getter/setter 断言代替行为证据。

保持核心不依赖 Spring 与远程基础设施。新适配器需要明确上下文复制、锁作用域、提交原子性和外部副作用幂等边界。不要在测试中访问真实外部业务系统。

Java 文件记录作者为 zshuo336@gmail.com。保持所有示例中立，避免业务组织名称、内部地址、凭据和个人数据。遵循 Apache-2.0 许可证并在 CHANGELOG 和迁移说明中记录不兼容行为。
