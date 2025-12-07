# 构建、质量与发布

作者：zshuo336@gmail.com

许可证为 Apache-2.0；LICENSE 与 NOTICE 随 JAR 一起发布。当前版本仍为开发快照，未自动发布到外部仓库。

## 本机检查

```bash
./mvnw -s .mvn/public-settings.xml -Pquality verify
./mvnw -s .mvn/public-settings.xml -Pquality spotless:apply
./mvnw -s .mvn/public-settings.xml -Prelease package
./mvnw -s .mvn/public-settings.xml -Psbom verify
python3 -m unittest discover -s scripts -p 'test_*.py'
python3 scripts/check-dependencies.py
```

quality 包含 Java 格式检查、JaCoCo 报告及核心/Spring 模块的行覆盖率 80%、分支覆盖率 60% 门槛。测试结论以行为回归为准，覆盖率门槛不代表语义正确性的证明。

release profile 在本机构建源码与 Javadoc 附件；sbom profile 生成 CycloneDX 依赖清单。SBOM 是资产清单，不是“零漏洞”证明。

GitHub CI 配置验证 JDK 17 和 21，PR 执行依赖差异审查，JDK 17 作业另对生成的 SBOM 执行 OSV 版本匹配。服务错误或不完整结果将失败，不会被当作零匹配。该流程需提交到 GitHub 后才实际执行；不能用工作区 YAML 代替远端 CI 成功记录。

## 正式发布前

1. 在 CHANGELOG 标明行为变更和最低依赖版本，确定稳定版本号。
2. 运行质量检查、兼容性测试、两个示例及依赖漏洞扫描；审查 SBOM。
3. 按目标仓库要求配置命名空间、制品签名和发布凭据，凭据仅存于本机或 CI secret。
4. 使用发布版本构建并检查主 JAR、sources、Javadoc、许可证与校验值。
5. 由维护者执行 deploy、创建标签及发布说明，不将凭据写入仓库。

目前没有配置任何自动上传、标签创建或制品签名密钥。
