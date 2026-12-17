package merak.fsm.scheme;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import merak.fsm.spi.InstanceStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import parrot.lang.scheme.EngineSecurityPolicy;
import parrot.lang.scheme.Source;

class SchemeFsmConfigLoaderTest {

  @Test
  void l0LoadDatumParsesStaticSexpConfigWithCommentsAndZeroEval(@TempDir Path tempDir)
      throws Exception {
    String sexp =
        ""
            + ";; Static L0 FSM config with native comments\n"
            + "((id . \"static-orders\")\n"
            + " (states (INIT . initial) (PAID . normal) (DONE . final))\n"
            + " (transitions\n"
            + "   ((from . INIT) (to . PAID) (event . \"pay\")\n"
            + "    (condition (type . rule) (expression . \"amount > 0\")))\n"
            + "   ((from . PAID) (to . DONE) (event . \"ship\"))))\n";
    Path file = tempDir.resolve("static-orders.sexp");
    Files.writeString(file, sexp, StandardCharsets.UTF_8);

    FsmEngineRegistry registry = new FsmEngineRegistry();
    try (SchemeFsmRuntime rt = new SchemeFsmRuntime()) {
      var machine = SchemeFsmConfigLoader.loadDatum(file, registry, new SchemeScriptRegistry(), rt);
      machine.create("o-1", Map.of("amount", 100));
      var r1 = machine.fire("o-1", "e-1", "pay", Map.of());
      assertTrue(r1.isTransitioned());
      assertEquals("PAID", machine.formatState(r1.getToState()));
      var r2 = machine.fire("o-1", "e-2", "ship", Map.of());
      assertTrue(r2.isCompleted());
    }
  }

  @Test
  void l1EvalConfigCompilesInlineSchemeAstAndBlocksMaliciousConfig(@TempDir Path tempDir)
      throws Exception {
    String dsl =
        ""
            + "(import (rnrs base))\n"
            + "(define max-limit 500)\n"
            + "(define (make-charge-ast limit)\n"
            + "  `((import (rnrs))\n"
            + "    (define (execute-action meta ctx)\n"
            + "      (let ((amt (cdr (assoc 'amount ctx))))\n"
            + "        (if (<= amt ,limit)\n"
            + "            `((ok . #t) (context-updates . ((charged . #t) (charged-amt . ,amt)))\n"
            + "              (outputs . (\"ok-charged\")))\n"
            + "            '((ok . #f) (error . \"over-limit\")))))))\n"
            + "(define (make-risk-ast threshold)\n"
            + "  `((import (rnrs))\n"
            + "    (define (evaluate-condition meta ctx)\n"
            + "      (< (cdr (assoc 'risk ctx)) ,threshold))))\n"
            + "`((id . \"dsl-orders\")\n"
            + "  (states (INIT . initial) (PAID . normal) (DONE . final))\n"
            + "  (transitions\n"
            + "    ((from . INIT) (to . PAID) (event . \"pay\")\n"
            + "     (condition (type . scheme-ast) (ast . ,(make-risk-ast 80)))\n"
            + "     (action    (type . scheme-ast) (ast . ,(make-charge-ast max-limit))))\n"
            + "    ((from . PAID) (to . DONE) (event . \"ship\"))))\n";

    Path dslFile = tempDir.resolve("dsl-orders.ss");
    Files.writeString(dslFile, dsl, StandardCharsets.UTF_8);

    // Deterministic canonical snapshot + SHA-256 fingerprint
    var snap1 =
        SchemeFsmConfigLoader.snapshot("dsl-orders.ss", dsl, EngineSecurityPolicy.restrictedPure());
    var snap2 =
        SchemeFsmConfigLoader.snapshot("dsl-orders.ss", dsl, EngineSecurityPolicy.restrictedPure());
    assertEquals(snap1.sha256(), snap2.sha256());
    assertEquals(64, snap1.sha256().length());

    FsmEngineRegistry registry = new FsmEngineRegistry();
    SchemeScriptRegistry scripts = new SchemeScriptRegistry();
    try (SchemeFsmRuntime rt = new SchemeFsmRuntime()) {
      var machine =
          SchemeFsmConfigLoader.evalConfig(
              dslFile, EngineSecurityPolicy.restrictedPure(), registry, scripts, rt);

      // Low risk, under limit -> PAID
      machine.create("i1", Map.of("risk", 20, "amount", 300));
      var r1 = machine.fire("i1", "e1", "pay", Map.of());
      assertTrue(r1.isTransitioned());
      assertEquals("PAID", machine.formatState(r1.getToState()));
      assertEquals(Boolean.TRUE, machine.getInstance("i1").getContext().get("charged"));

      // High risk -> stays INIT
      machine.create("i2", Map.of("risk", 95, "amount", 100));
      var r2 = machine.fire("i2", "e2", "pay", Map.of());
      assertFalse(r2.isTransitioned());

      // Over limit -> FAILED
      machine.create("i3", Map.of("risk", 10, "amount", 900));
      machine.fire("i3", "e3", "pay", Map.of());
      assertEquals(InstanceStatus.FAILED, machine.getInstance("i3").getStatus());

      // Malicious config attempting file I/O is blocked by L1 policy!
      String evilConfig = "(import (rnrs files)) (file-exists? \"/etc/passwd\")";
      Source.Error err =
          assertThrows(
              Source.Error.class,
              () ->
                  SchemeFsmConfigLoader.evalConfig(
                      "evil.ss",
                      evilConfig,
                      EngineSecurityPolicy.restrictedPure(),
                      registry,
                      scripts,
                      rt));
      assertEquals("security:library-denied", err.code);
    }
  }
}
