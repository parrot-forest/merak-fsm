package merak.fsm.scheme;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import merak.fsm.core.StateMachineBuilder;
import merak.fsm.core.StateMachineEngine;
import merak.fsm.definition.ActionDefinition;
import merak.fsm.definition.ConditionDefinition;
import merak.fsm.spi.ActionType;
import merak.fsm.spi.ConditionType;
import merak.fsm.spi.InstanceStatus;
import org.junit.jupiter.api.Test;
import parrot.lang.scheme.Engine;
import parrot.lang.scheme.NativeLibrary;
import parrot.lang.scheme.ResourceLimits;

class MerakFsmSchemeTest {

  enum OrderState {
    INIT,
    PAID,
    DONE
  }

  @Test
  void javaFsmExecutesSchemeConditionAndSchemeAction() {
    SchemeScriptRegistry scripts = new SchemeScriptRegistry();
    scripts.register(
        "check-risk",
        "(import (rnrs))\n"
            + "(define (evaluate-condition meta ctx)\n"
            + "  (let ((score (cdr (assoc 'risk-score ctx))))\n"
            + "    `((matched . ,(< score 80)) (reason . \"checked\"))))\n");
    scripts.register(
        "charge-order",
        "(import (rnrs))\n"
            + "(define (execute-action meta ctx)\n"
            + "  (let ((amount (cdr (assoc 'amount ctx))))\n"
            + "    (if (<= amount 1000)\n"
            + "        `((ok . #t)\n"
            + "          (context-updates . ((charged . #t) (charged-amount . ,amount)))\n"
            + "          (outputs . (\"charged-ok\")))\n"
            + "        `((ok . #f) (error . \"limit-exceeded\")))))\n");

    try (SchemeFsmRuntime runtime = new SchemeFsmRuntime()) {
      StateMachineEngine<OrderState, Map<String, Object>> engine =
          StateMachineBuilder.<OrderState, Map<String, Object>>create("orders", OrderState.class)
              .conditionEvaluator(new SchemeConditionEvaluator(scripts, runtime))
              .actionHandler(new SchemeActionHandler(scripts, runtime))
              .state(OrderState.INIT)
              .initial()
              .end()
              .state(OrderState.PAID)
              .end()
              .state(OrderState.DONE)
              .finalState()
              .end()
              .transition(OrderState.INIT, OrderState.PAID)
              .event("pay")
              .when(
                  ConditionDefinition.builder()
                      .conditionId("c1")
                      .type(ConditionType.COMPOSITE)
                      .expression("check-risk")
                      .build())
              .action(
                  ActionDefinition.builder()
                      .actionId("a1")
                      .type(ActionType.FIXED)
                      .handlerRef("scheme.charge-order")
                      .build())
              .end()
              .transition(OrderState.PAID, OrderState.DONE)
              .event("ship")
              .always()
              .end()
              .build();

      // Low risk, within limit -> succeeds
      engine.create("ord-1", Map.of("amount", 250, "risk-score", 20));
      var r1 = engine.fire("ord-1", "evt-1", "pay", Map.of());
      assertTrue(r1.isTransitioned());
      assertEquals(OrderState.PAID, r1.getToState());
      assertEquals(List.of("charged-ok"), r1.getOutputs());
      assertEquals(Boolean.TRUE, engine.getInstance("ord-1").getContext().get("charged"));

      // High risk -> condition fails, stays INIT
      engine.create("ord-2", Map.of("amount", 250, "risk-score", 95));
      var r2 = engine.fire("ord-2", "evt-2", "pay", Map.of());
      assertFalse(r2.isTransitioned());
      assertEquals(OrderState.INIT, engine.getInstance("ord-2").getCurrentState());

      // Over limit -> action fails -> instance marked FAILED
      engine.create("ord-3", Map.of("amount", 5000, "risk-score", 10));
      var r3 = engine.fire("ord-3", "evt-3", "pay", Map.of());
      assertEquals(InstanceStatus.FAILED, engine.getInstance("ord-3").getStatus());
      assertTrue(r3.getErrorMessage().contains("limit-exceeded"));
    }
  }

  @Test
  void schemeCallsFsmFireWhichExecutesNestedSchemeActionWithoutReentrancyError() {
    FsmEngineRegistry registry = new FsmEngineRegistry();
    SchemeScriptRegistry scripts = new SchemeScriptRegistry();
    scripts.register(
        "nested-cond",
        "(import (rnrs))\n"
            + "(define (evaluate-condition meta ctx) (< (cdr (assoc 'risk-score ctx)) 50))\n");
    scripts.register(
        "nested-action",
        "(import (rnrs))\n"
            + "(define (execute-action meta ctx)\n"
            + "  `((ok . #t)\n"
            + "    (context-updates . ((paid . #t)))\n"
            + "    (outputs . (\"paid-receipt\"))))\n");

    try (SchemeFsmRuntime runtime =
        new SchemeFsmRuntime(
            1_000_000L, Duration.ofSeconds(5), ResourceLimits.DEFAULT, List.of())) {
      NativeLibrary fsmLib = MerakFsmSchemeLibrary.create(registry, scripts, runtime);

      String program =
          ""
              + "(import (rnrs) (merak fsm))\n"
              + "(define m\n"
              + "  (fsm-define\n"
              + "    '((id . \"scheme-orders\")\n"
              + "      (states . ((INIT . initial) (PAID . normal) (DONE . final)))\n"
              + "      (transitions .\n"
              + "        (((from . INIT) (to . PAID) (event . \"pay\")\n"
              + "          (condition . ((type . scheme) (script . \"nested-cond\")))\n"
              + "          (action . ((type . scheme) (script . \"nested-action\"))))\n"
              + "         ((from . PAID) (to . DONE) (event . \"ship\")))))))\n"
              + "(fsm-create m \"o-1\" '((risk-score . 10) (amount . 99)))\n"
              + "(define r1 (fsm-fire m \"o-1\" \"e-1\" \"pay\" '()))\n"
              + "(define rdup (fsm-fire m \"o-1\" \"e-1\" \"pay\" '()))\n"
              + "(define r2 (fsm-fire m \"o-1\" \"e-2\" \"ship\" '()))\n"
              + "(define snap (fsm-get (fsm-lookup \"scheme-orders\") \"o-1\"))\n"
              + "(list (cdr (assoc 'to-state r1))\n"
              + "      (cdr (assoc 'duplicate rdup))\n"
              + "      (cdr (assoc 'completed r2))\n"
              + "      (cdr (assoc 'state snap))\n"
              + "      (cdr (assoc 'paid (cdr (assoc 'context snap)))))\n";

      try (Engine engine =
          new Engine(text -> {}, Map.of(), List.of(fsmLib), ResourceLimits.DEFAULT)) {
        Engine.Result result = engine.evaluate("fsm-demo.ss", program);
        assertEquals("(\"PAID\" #t #t \"DONE\" #t)", Engine.write(result.value));
      }
    }
  }
}
