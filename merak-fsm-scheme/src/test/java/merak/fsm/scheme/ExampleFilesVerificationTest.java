package merak.fsm.scheme;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import parrot.lang.scheme.Engine;
import parrot.lang.scheme.EngineSecurityPolicy;
import parrot.lang.scheme.NativeLibrary;
import parrot.lang.scheme.ResourceLimits;

/**
 * Loads and executes the actual on-disk example files in {@code merak-fsm/examples/scheme/} ({@code
 * order-flow.sexp}, {@code order-flow-dsl.ss}, {@code host-drive-fsm.ss}) to eliminate
 * documentation/example drift.
 */
class ExampleFilesVerificationTest {

  private static Path examplesDir() {
    Path p = Path.of("../examples/scheme").toAbsolutePath().normalize();
    if (!Files.isDirectory(p)) {
      p = Path.of("examples/scheme").toAbsolutePath().normalize();
    }
    assertTrue(Files.isDirectory(p), "examples/scheme directory must exist at " + p);
    return p;
  }

  @Test
  void loadsAndExecutesOrderFlowSexpAndDslAndHostScriptFromDisk() throws Exception {
    Path dir = examplesDir();
    FsmEngineRegistry registry = new FsmEngineRegistry();
    SchemeScriptRegistry scripts = new SchemeScriptRegistry();
    scripts.register(
        "order-pay-audit",
        "(import (rnrs base) (rnrs lists))\n"
            + "(define (execute-action action-meta ctx)\n"
            + "  (let ((amount (cdr (assq 'amount ctx))))\n"
            + "    `((ok . #t) (context-updates . ((paid-amount . ,amount) (audit . \"order-paid\")))\n"
            + "      (outputs . (\"order-paid\")))))");
    scripts.register(
        "order-ship-audit",
        "(import (rnrs base))\n"
            + "(define (execute-action action-meta ctx)\n"
            + "  '((ok . #t) (context-updates . ((shipped . #t))) (outputs . (\"order-shipped\"))))");

    try (SchemeFsmRuntime runtime = new SchemeFsmRuntime()) {
      // 1) L0 DATA_ONLY: examples/scheme/order-flow.sexp
      var orderMachine =
          SchemeFsmConfigLoader.loadDatum(
              dir.resolve("order-flow.sexp"), registry, scripts, runtime);
      orderMachine.create("ORD-FILE-1", new LinkedHashMap<>(Map.of("amount", 199L)));
      var payRes = orderMachine.fire("ORD-FILE-1", "e1", "PAY", Map.of());
      assertTrue(payRes.isTransitioned());
      assertEquals("PAID", orderMachine.formatState(payRes.getToState()));
      var shipRes = orderMachine.fire("ORD-FILE-1", "e2", "SHIP", Map.of());
      assertTrue(shipRes.isTransitioned());
      assertEquals("SHIPPED", orderMachine.formatState(shipRes.getToState()));

      // 2) L1 RESTRICTED_PURE: examples/scheme/order-flow-dsl.ss + deterministic SHA-256 snapshot
      String dslSrc = Files.readString(dir.resolve("order-flow-dsl.ss"), StandardCharsets.UTF_8);
      var snap1 =
          SchemeFsmConfigLoader.snapshot(
              "order-flow-dsl.ss", dslSrc, EngineSecurityPolicy.restrictedPure());
      var snap2 =
          SchemeFsmConfigLoader.snapshot(
              "order-flow-dsl.ss", dslSrc, EngineSecurityPolicy.restrictedPure());
      assertEquals(snap1.sha256(), snap2.sha256());

      var pipelineMachine =
          SchemeFsmConfigLoader.evalConfig(
              dir.resolve("order-flow-dsl.ss"),
              EngineSecurityPolicy.restrictedPure(),
              registry,
              scripts,
              runtime);
      pipelineMachine.create("DOC-1", new LinkedHashMap<>());
      assertEquals(
          "REVIEWED",
          pipelineMachine.formatState(
              pipelineMachine.fire("DOC-1", "p1", "SUBMIT", Map.of()).getToState()));
      assertEquals(
          "APPROVED",
          pipelineMachine.formatState(
              pipelineMachine.fire("DOC-1", "p2", "APPROVE", Map.of()).getToState()));
      assertEquals(
          "PUBLISHED",
          pipelineMachine.formatState(
              pipelineMachine.fire("DOC-1", "p3", "PUBLISH", Map.of()).getToState()));

      // 3) Pure Scheme host script: examples/scheme/host-drive-fsm.ss
      String hostSrc = Files.readString(dir.resolve("host-drive-fsm.ss"), StandardCharsets.UTF_8);
      StringBuilder stdout = new StringBuilder();
      NativeLibrary fsmLib = MerakFsmSchemeLibrary.create(registry, scripts, runtime);
      try (Engine hostEngine =
          new Engine(stdout::append, Map.of(), List.of(fsmLib), ResourceLimits.DEFAULT)) {
        hostEngine.evaluate("host-drive-fsm.ss", hostSrc);
      }
      assertTrue(stdout.toString().contains("SHIPPED"), "host-drive-fsm.ss output: " + stdout);
    }
  }
}
