package merak.fsm.scheme;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import merak.fsm.action.ActionResult;
import merak.fsm.definition.ActionDefinition;
import merak.fsm.definition.ConditionDefinition;
import merak.fsm.spi.ActionType;
import merak.fsm.spi.ConditionResult;
import merak.fsm.spi.ConditionType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import parrot.lang.scheme.ResourceLimits;
import parrot.lang.scheme.Value;

class FsmSchemeCodecAndRegistryTest {

  @Test
  void codecHandlesAllPrimitivesCollectionsBigIntsBytesAndDepthLimit() {
    assertEquals(FsmSchemeCodec.NULL_SYMBOL, FsmSchemeCodec.toScheme(null));
    assertNull(FsmSchemeCodec.toJava(null));
    assertNull(FsmSchemeCodec.toJava(Value.UNSPECIFIED));
    assertNull(FsmSchemeCodec.toJava(FsmSchemeCodec.NULL_SYMBOL));
    assertEquals("sym", FsmSchemeCodec.toJava(new Value.Sym("sym")));
    assertEquals(Boolean.TRUE, FsmSchemeCodec.toJava(FsmSchemeCodec.toScheme(true)));
    assertEquals(42L, FsmSchemeCodec.toJava(FsmSchemeCodec.toScheme(42)));
    assertEquals(1234567890123L, FsmSchemeCodec.toJava(FsmSchemeCodec.toScheme(1234567890123L)));

    BigInteger huge = BigInteger.ONE.shiftLeft(100);
    assertEquals(huge, FsmSchemeCodec.toJava(FsmSchemeCodec.toScheme(huge)));
    assertEquals(3.25, (Double) FsmSchemeCodec.toJava(FsmSchemeCodec.toScheme(3.25)), 1e-9);
    assertEquals(
        0.5, (Double) FsmSchemeCodec.toJava(Value.rational(BigInteger.ONE, BigInteger.TWO)), 1e-9);

    byte[] raw = new byte[] {1, 2, (byte) 255};
    assertArrayEquals(raw, (byte[]) FsmSchemeCodec.toJava(FsmSchemeCodec.toScheme(raw)));

    Value vec = new Value.Vec(List.of(new Value.Int(1), new Value.Str("x", false)), false);
    assertEquals(List.of(1L, "x"), FsmSchemeCodec.toJava(vec));

    // Improper pair list
    Value improper = new Value.Pair(new Value.Int(1), new Value.Int(2), false);
    assertEquals(List.of(1L, 2L), FsmSchemeCodec.toJava(improper));

    // Empty / false toMap
    assertTrue(FsmSchemeCodec.toMap(null).isEmpty());
    assertTrue(FsmSchemeCodec.toMap(Value.NIL).isEmpty());
    assertTrue(FsmSchemeCodec.toMap(Value.FALSE).isEmpty());
    assertThrows(IllegalArgumentException.class, () -> FsmSchemeCodec.toMap(new Value.Int(9)));
    assertThrows(IllegalArgumentException.class, () -> FsmSchemeCodec.asKey(new Value.Int(9)));

    // Depth limit > 64 rejected on both directions
    Object deepJava = "leaf";
    for (int i = 0; i < 70; i++) deepJava = List.of(deepJava);
    Object finalDeepJava = deepJava;
    assertThrows(IllegalArgumentException.class, () -> FsmSchemeCodec.toScheme(finalDeepJava));

    Value deepScheme = new Value.Int(1);
    for (int i = 0; i < 70; i++) deepScheme = new Value.Pair(deepScheme, Value.NIL, false);
    Value finalDeepScheme = deepScheme;
    assertThrows(IllegalArgumentException.class, () -> FsmSchemeCodec.toJava(finalDeepScheme));
  }

  @Test
  void scriptRegistryResolvesDirectPrefixedInlineFileAndRejectsUnknown(@TempDir Path tempDir)
      throws Exception {
    SchemeScriptRegistry registry = new SchemeScriptRegistry();
    registry.register("my-act", "(import (rnrs)) (define (execute-action m c) #t)");
    assertEquals("my-act", registry.resolve("my-act").id());
    assertEquals("my-act", registry.resolve("scheme.my-act").id());
    assertEquals("my-act", registry.resolve("scheme:my-act").id());

    // Secure default: inline execution and arbitrary filesystem reads are denied!
    assertThrows(IllegalArgumentException.class, () -> registry.resolve("scheme:(import (rnrs))"));
    assertThrows(IllegalArgumentException.class, () -> registry.resolve("(import (rnrs))"));
    Path file = tempDir.resolve("file-act.ss");
    Files.writeString(
        file, "(import (rnrs)) (define (execute-action m c) #t)", StandardCharsets.UTF_8);
    assertThrows(IllegalArgumentException.class, () -> registry.resolve(file.toString()));

    // Explicit opt-in enables inline & confined directory resolution (still rejecting escapes)
    registry.allowInlineScripts(true);
    registry.allowScriptDirectory(tempDir);
    assertEquals("inline", registry.resolve("scheme:(import (rnrs))").id());
    assertEquals("inline", registry.resolve("(import (rnrs))").id());
    assertEquals(file.toString(), registry.resolve(file.toString()).id());
    assertThrows(IllegalArgumentException.class, () -> registry.resolve("../escape.ss"));

    registry.registerFile("from-file", file);
    assertNotNull(registry.resolve("from-file"));

    // Syntax error script still registers (falls back to runtime eval)
    registry.register("broken", "(define (x");
    assertEquals("broken", registry.resolve("broken").id());

    assertThrows(IllegalArgumentException.class, () -> registry.resolve("does-not-exist"));
  }

  @Test
  void runtimeEnforcesBudgetMissingBindingAndTimeout() {
    assertThrows(
        IllegalArgumentException.class,
        () -> new SchemeFsmRuntime(0, Duration.ofSeconds(1), ResourceLimits.DEFAULT, List.of()));

    SchemeScriptRegistry scripts = new SchemeScriptRegistry();
    scripts.register("inf", "(import (rnrs)) (define (execute-action m c) (let loop () (loop)))");
    scripts.register("not-proc", "(import (rnrs)) (define execute-action 123)");

    try (SchemeFsmRuntime smallBudget =
        new SchemeFsmRuntime(5_000L, Duration.ofSeconds(2), ResourceLimits.DEFAULT, List.of())) {
      SchemeActionHandler handler = new SchemeActionHandler(scripts, smallBudget);

      ActionResult rInf =
          handler.execute(
              ActionDefinition.builder()
                  .actionId("a1")
                  .type(ActionType.FIXED)
                  .handlerRef("scheme.inf")
                  .build(),
              Map.of());
      assertFalse(rInf.isSuccess());
      assertNotNull(rInf.getErrorMessage());

      ActionResult rNotProc =
          handler.execute(
              ActionDefinition.builder()
                  .actionId("a2")
                  .type(ActionType.FIXED)
                  .handlerRef("scheme.not-proc")
                  .build(),
              Map.of());
      assertFalse(rNotProc.isSuccess());
      assertTrue(rNotProc.getErrorMessage().contains("must define procedure"));
    }
  }

  @Test
  void actionHandlerAndConditionEvaluatorCoverAllReturnShapes() {
    SchemeScriptRegistry scripts = new SchemeScriptRegistry();
    scripts.register("act-true", "(import (rnrs)) (define (execute-action m c) #t)");
    scripts.register("act-false", "(import (rnrs)) (define (execute-action m c) #f)");
    scripts.register("act-nil", "(import (rnrs)) (define (execute-action m c) '())");
    scripts.register("cond-bool", "(import (rnrs)) (define (evaluate-condition m c) #f)");
    scripts.register(
        "cond-branch",
        "(import (rnrs))\n"
            + "(define (evaluate-condition m c)\n"
            + "  '((satisfied . #t) (reason . \"vip\") (matched-branch . \"FAST\")\n"
            + "    (extracted-data . ((tier . \"gold\")))))\n");

    try (SchemeFsmRuntime rt = new SchemeFsmRuntime()) {
      SchemeActionHandler actHandler =
          new SchemeActionHandler(scripts, rt, ActionType.FLOW, "custom-scheme", Set.of("m1"));
      assertEquals(ActionType.FLOW, actHandler.supportedType());
      assertEquals("custom-scheme", actHandler.getHandlerId());
      assertEquals(Set.of("m1"), actHandler.supportedMachineIds());

      assertTrue(
          actHandler
              .execute(
                  ActionDefinition.builder()
                      .actionId("1")
                      .type(ActionType.FLOW)
                      .params(Map.of("script", "act-true"))
                      .build(),
                  null)
              .isSuccess());
      assertFalse(
          actHandler
              .execute(
                  ActionDefinition.builder()
                      .actionId("2")
                      .type(ActionType.FLOW)
                      .params(Map.of("script", "act-false"))
                      .build(),
                  Map.of())
              .isSuccess());
      assertTrue(
          actHandler
              .execute(
                  ActionDefinition.builder()
                      .actionId("3")
                      .type(ActionType.FLOW)
                      .params(Map.of("script", "act-nil"))
                      .build(),
                  Map.of())
              .isSuccess());
      assertFalse(
          actHandler
              .execute(
                  ActionDefinition.builder().actionId("4").type(ActionType.FLOW).build(), Map.of())
              .isSuccess());

      SchemeConditionEvaluator condEval =
          new SchemeConditionEvaluator(scripts, rt, ConditionType.LLM, Set.of("m1"));
      assertEquals(ConditionType.LLM, condEval.supportedType());
      assertEquals(Set.of("m1"), condEval.supportedMachineIds());

      ConditionResult c1 =
          condEval.evaluate(
              ConditionDefinition.builder()
                  .conditionId("c1")
                  .type(ConditionType.LLM)
                  .expression("cond-bool")
                  .build(),
              null);
      assertFalse(c1.isSatisfied());

      ConditionResult c2 =
          condEval.evaluate(
              ConditionDefinition.builder()
                  .conditionId("c2")
                  .type(ConditionType.LLM)
                  .params(Map.of("script", "cond-branch"))
                  .build(),
              Map.of());
      assertTrue(c2.isSatisfied());
      assertEquals("FAST", c2.getMatchedBranch());
      assertEquals("gold", c2.getExtractedData().get("tier"));

      assertThrows(
          IllegalArgumentException.class,
          () ->
              condEval.evaluate(
                  ConditionDefinition.builder().conditionId("c3").type(ConditionType.LLM).build(),
                  Map.of()));
    }
  }

  @Test
  void launcherExecutesPureSchemeFsmFile(@TempDir Path tempDir) throws Exception {
    Path script = tempDir.resolve("run.ss");
    Files.writeString(
        script,
        "(import (rnrs) (merak fsm))\n"
            + "(define m (fsm-define '((id . \"cli-m\") (states . ((A . initial) (B . final)))\n"
            + "                        (transitions . (((from . A) (to . B) (event . \"go\")))))))\n"
            + "(fsm-create m \"i1\" '())\n"
            + "(fsm-fire m \"i1\" \"e1\" \"go\" '())\n",
        StandardCharsets.UTF_8);
    FsmEngineRegistry.shared().unregister("cli-m");
    MerakFsmSchemeLauncher.main(new String[] {script.toString()});
    assertTrue(FsmEngineRegistry.shared().find("cli-m").isPresent());
    FsmEngineRegistry.shared().unregister("cli-m");
  }
}
