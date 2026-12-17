package merak.fsm.scheme;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import parrot.lang.scheme.ResourceLimits;
import parrot.lang.scheme.Source;

@Timeout(30)
class Wave1FsmSecurityRedTeamTest {

  @Test
  void schemeFsmRuntimeBlocksFileIoAndReallyCancelsInfiniteLoop() {
    SchemeScriptRegistry scripts = new SchemeScriptRegistry();
    scripts.register(
        "evil-lib", "(import (rnrs files)) (define (execute-action m c) '((ok . #t)))");
    scripts.register(
        "evil-rnrs",
        "(import (rnrs)) (define (execute-action m c) (file-exists? \"/etc/passwd\"))");
    scripts.register(
        "spin", "(import (rnrs base)) (define (execute-action m c) (let loop () (loop)))");

    try (SchemeFsmRuntime rt =
        new SchemeFsmRuntime(
            10_000_000L, Duration.ofMillis(150), ResourceLimits.DEFAULT, List.of())) {
      Source.Error libErr =
          assertThrows(
              Source.Error.class,
              () -> rt.invokeFunction(scripts.resolve("evil-lib"), "execute-action", List.of()));
      assertEquals("security:library-denied", libErr.code);

      assertThrows(
          RuntimeException.class,
          () -> rt.invokeFunction(scripts.resolve("evil-rnrs"), "execute-action", List.of()));

      AtomicBoolean cancelled = new AtomicBoolean(false);
      long t0 = System.nanoTime();
      assertThrows(
          RuntimeException.class,
          () -> rt.invokeFunction(scripts.resolve("spin"), "execute-action", List.of(), cancelled));
      long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0);
      assertTrue(cancelled.get(), "Timeout must cancel VM fiber");
      assertTrue(elapsedMs < 3000, "Timeout took too long: " + elapsedMs + "ms");
    }
  }

  @Test
  void scriptRegistryBlocksSymlinkEscapeAndConfigLoaderBlocksL0SchemeAstAndUnknownTypes(
      @TempDir Path dir) throws Exception {
    Path allowed = dir.resolve("allowed");
    Path outside = dir.resolve("outside");
    Files.createDirectories(allowed);
    Files.createDirectories(outside);
    Path secret = outside.resolve("secret.ss");
    Files.writeString(
        secret,
        "(import (rnrs base)) (define (execute-action m c) '((ok . #t)))",
        StandardCharsets.UTF_8);
    Files.createSymbolicLink(allowed.resolve("sym.ss"), secret);

    SchemeScriptRegistry scripts = new SchemeScriptRegistry().allowScriptDirectory(allowed);
    assertThrows(IllegalArgumentException.class, () -> scripts.resolve("sym.ss"));
    assertThrows(IllegalArgumentException.class, () -> scripts.resolve("../outside/secret.ss"));

    FsmEngineRegistry registry = new FsmEngineRegistry();
    try (SchemeFsmRuntime rt = new SchemeFsmRuntime()) {
      // L0 loadDatum MUST reject inline scheme-ast
      String l0WithAst =
          "((id . \"m1\") (states (A . initial) (B . final))"
              + " (transitions ((from . A) (to . B) (event . \"go\")"
              + "   (action (type . scheme-ast) (ast . ((import (rnrs base)) (define (execute-action m c) '((ok . #t)))))))))";
      assertThrows(
          IllegalArgumentException.class,
          () -> SchemeFsmConfigLoader.loadDatum("l0.sexp", l0WithAst, registry, scripts, rt));

      // Unknown condition type must fail fast (NOT silently become ConditionDefinition.always()!)
      String unknownCond =
          "((id . \"m2\") (states (A . initial) (B . final))"
              + " (transitions ((from . A) (to . B) (event . \"go\") (condition (type . typo-cond)))))";
      assertThrows(
          IllegalArgumentException.class,
          () ->
              SchemeFsmConfigLoader.loadDatum("bad-cond.sexp", unknownCond, registry, scripts, rt));
    }
  }
}
