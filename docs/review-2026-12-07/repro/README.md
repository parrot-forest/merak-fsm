# 历史缺陷观察项目

作者：zshuo336@gmail.com

本目录仅观察原审查基线 `7b4a21840c32da3773a8f00aab95abc32a0383a8`。测试通过表示旧缺陷被观察到，**不适用于优化后的工作区，也不加入正常 reactor/CI**。

优化后的正确性回归位于：

- `merak-fsm-core/src/test/java/merak/fsm/core/RuntimeSafetyTest.java`
- `merak-fsm-spring/src/test/java/merak/fsm/spring/integration/SpringSafetyTest.java`

若要复现历史结果，应在独立临时目录中同时使用旧源码/父 POM 和此观察项目，不覆盖当前工作区：

```bash
audit_root=$(mktemp -d)
git archive 7b4a21840c32da3773a8f00aab95abc32a0383a8 | tar -x -C "$audit_root"
mkdir -p "$audit_root/docs/review-2026-12-07/repro"
cp docs/review-2026-12-07/repro/pom.xml "$audit_root/docs/review-2026-12-07/repro/"
cp -R docs/review-2026-12-07/repro/src "$audit_root/docs/review-2026-12-07/repro/"
mvn -s "$audit_root/.mvn/public-settings.xml" -f "$audit_root/pom.xml" -DskipTests install
mvn -s "$audit_root/.mvn/public-settings.xml" -f "$audit_root/docs/review-2026-12-07/repro/pom.xml" test
# 历史审查后重新安装当前版本，避免本机同名 SNAPSHOT 制品混用。
./mvnw -s .mvn/public-settings.xml -DskipTests install
```

原观察结果保存在上层 reproduction-results.json。本目录用于保留历史证据，不作为新实现应继续保留错误行为的规范。
