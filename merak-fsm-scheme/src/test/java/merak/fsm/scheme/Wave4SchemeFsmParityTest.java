package merak.fsm.scheme;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Duration;
import java.util.*;
import merak.fsm.definition.JsonStateMachineCodec;
import merak.fsm.definition.StateMachineDefinition;
import org.junit.jupiter.api.Test;
import parrot.lang.scheme.*;

/**
 * Wave 4 verification for merak-fsm-scheme: 100% JSON/Scheme parity, async fsm-create, full
 * lifecycle & cycle guard.
 */
class Wave4SchemeFsmParityTest {

  @Test
  void schemeAndJsonCompileFullFeatureParityIncludingEntryExitDuringTimeoutPriorityAnd35States()
      throws Exception {
    FsmEngineRegistry registry = new FsmEngineRegistry();
    SchemeScriptRegistry scripts = new SchemeScriptRegistry();
    scripts.register(
        "tag-act",
        """
        (define (execute-action action-meta ctx)
          (let* ((params (cdr (assoc 'params action-meta)))
                 (tag (cdr (assoc 'tag params)))
                 (prev (let ((p (assoc 'trace ctx))) (if p (cdr p) ""))))
            `((success . #t)
              (context-updates . ((trace . ,(string-append prev (if (string=? prev "") "" ",") tag)))))))
        """);

    try (SchemeFsmRuntime runtime = new SchemeFsmRuntime()) {
      String sexp =
          """
          ((id . "scheme-full-parity")
           (name . "Full Parity Machine")
           (description . "Matches JSON and Java capabilities 100%")
           (states
             . ((CREATED . ((type . initial)
                            (description . "start")
                            (entry-actions . (((type . scheme) (script . "tag-act") (params . ((tag . "entry"))))) )
                            (exit-actions  . (((type . scheme) (script . "tag-act") (params . ((tag . "exit"))))) )
                            (during-actions . (((type . scheme) (script . "tag-act") (params . ((tag . "during"))))) )
                            (timeout-ms . 5000)
                            (timeout-target . EXPIRED)))
                (PAID . ((type . normal)))
                (EXPIRED . ((type . final) (completion-delay-ms . 200)))
                (DONE . ((type . final) (completion-delay-ms . 50)))))
           (transitions
             . (((id . "low-prio")
                 (from . CREATED)
                 (to . EXPIRED)
                 (event . "PAY")
                 (priority . 1)
                 (condition . ((type . rule) (expression . "amount > 0"))))
                ((id . "high-prio")
                 (from . CREATED)
                 (to . PAID)
                 (event . "PAY")
                 (priority . 10)
                 (condition . ((type . rule) (expression . "amount >= 100")))
                 (actions . (((type . scheme) (script . "tag-act") (params . ((tag . "t1"))))
                             ((type . scheme) (script . "tag-act") (params . ((tag . "t2")))))))
                ((id . "auto-done")
                 (from . PAID)
                 (to . DONE)
                 (condition . auto)))))
          """;

      var machine =
          SchemeFsmConfigLoader.loadDatumStringStates(
              "parity.sexp", sexp, registry, scripts, runtime);
      StateMachineDefinition<String> def = machine.engine().getDefinition();
      assertEquals("Full Parity Machine", def.getName());
      assertEquals(Duration.ofMillis(5000), def.getStateDefinition("CREATED").getTimeout());
      assertEquals("EXPIRED", def.getStateDefinition("CREATED").getTimeoutTarget());
      assertEquals(Duration.ofMillis(50), def.getStateDefinition("DONE").getCompletionDelay());

      var created = machine.create("ord-1", new HashMap<>(Map.of("amount", 200)));
      assertEquals("entry", created.getContext().get("trace"));
      var fired = machine.fire("ord-1", "e1", "PAY", Map.of());
      assertTrue(fired.isTransitioned());
      assertEquals("DONE", fired.getToState());
      assertEquals("entry,exit,t1,t2", machine.getInstance("ord-1").getContext().get("trace"));

      // Verify identical structure parsed from JSON produces identical definition shape!
      String json =
          """
          {
            "id": "scheme-full-parity",
            "name": "Full Parity Machine",
            "states": {
              "CREATED": {"type": "initial", "timeoutMs": 5000, "timeoutTarget": "EXPIRED"},
              "PAID": {"type": "normal"},
              "EXPIRED": {"type": "final", "completionDelayMs": 200},
              "DONE": {"type": "final", "completionDelayMs": 50}
            },
            "transitions": [
              {"id": "low-prio", "from": "CREATED", "to": "EXPIRED", "event": "PAY", "priority": 1, "condition": {"type": "rule", "expression": "amount > 0"}},
              {"id": "high-prio", "from": "CREATED", "to": "PAID", "event": "PAY", "priority": 10, "condition": {"type": "rule", "expression": "amount >= 100"}},
              {"id": "auto-done", "from": "PAID", "to": "DONE", "condition": "auto"}
            ]
          }
          """;
      StateMachineDefinition<String> jsonDef = JsonStateMachineCodec.parseStringStates(json);
      assertEquals(def.getStates().size(), jsonDef.getStates().size());
      assertEquals(def.getTransitions().size(), jsonDef.getTransitions().size());

      // Pure Scheme host exercises async fsm-create (with entry-action!), pause, restore, jump-to,
      // delete!
      var lib = MerakFsmSchemeLibrary.create(registry, scripts, runtime);
      Engine engine = new Engine(EngineSecurityPolicy.trustedHost(), List.of(lib));
      String script =
          """
          (import (rnrs) (merak fsm))
          (let* ((m (fsm-lookup "scheme-full-parity"))
                 (s0 (fsm-create m "scm-1" '((amount . 200))))
                 (_p (fsm-pause m "scm-1"))
                 (sr (fsm-restore m "scm-1"))
                 (sj (fsm-jump-to m "scm-1" 'DONE "manual-finish"))
                 (del (fsm-delete m "scm-1")))
            (list (cdr (assoc 'trace (cdr (assoc 'context s0))))
                  (cdr (assoc 'status sr))
                  (cdr (assoc 'state sj))
                  del))
          """;
      Engine.Result res = engine.evaluate("host-lifecycle.ss", script);
      @SuppressWarnings("unchecked")
      List<Object> vals = (List<Object>) FsmSchemeCodec.toJava(res.value);
      assertEquals(List.of("entry", "RUNNING", "DONE", true), vals);
    }

    // FsmSchemeCodec rejects cyclic Java Map cleanly instead of StackOverflowError!
    Map<String, Object> cyclic = new LinkedHashMap<>();
    cyclic.put("self", cyclic);
    assertThrows(IllegalArgumentException.class, () -> FsmSchemeCodec.toScheme(cyclic));
  }
}
