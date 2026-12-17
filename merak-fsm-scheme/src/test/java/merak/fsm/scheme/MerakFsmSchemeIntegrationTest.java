package merak.fsm.scheme;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicReference;
import merak.fsm.core.StateMachineBuilder;
import merak.fsm.core.StateMachineEngine;
import org.junit.jupiter.api.Test;
import parrot.lang.scheme.Engine;
import parrot.lang.scheme.NativeLibrary;
import parrot.lang.scheme.ResourceLimits;
import parrot.lang.scheme.Source;

class MerakFsmSchemeIntegrationTest {

  enum TimeoutState {
    WAITING,
    EXPIRED,
    DONE
  }

  @Test
  void timeoutReopenLookupAndBoundaryValidationInScheme() {
    FsmEngineRegistry registry = new FsmEngineRegistry();
    AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-12-11T00:00:00Z"));
    Clock mutableClock =
        new Clock() {
          @Override
          public java.time.ZoneId getZone() {
            return ZoneOffset.UTC;
          }

          @Override
          public Clock withZone(java.time.ZoneId zone) {
            return this;
          }

          @Override
          public Instant instant() {
            return now.get();
          }
        };

    StateMachineEngine<TimeoutState, Map<String, Object>> engine =
        StateMachineBuilder.<TimeoutState, Map<String, Object>>create("timed", TimeoutState.class)
            .clock(mutableClock)
            .state(TimeoutState.WAITING)
            .initial()
            .timeout(Duration.ofSeconds(10), TimeoutState.EXPIRED)
            .end()
            .state(TimeoutState.EXPIRED)
            .finalState()
            .end()
            .state(TimeoutState.DONE)
            .finalState()
            .end()
            .transition(TimeoutState.WAITING, TimeoutState.DONE)
            .event("finish")
            .always()
            .end()
            .build();
    registry.registerEnumMachine("timed", TimeoutState.class, engine);

    try (SchemeFsmRuntime rt = new SchemeFsmRuntime()) {
      NativeLibrary lib = MerakFsmSchemeLibrary.create(registry, new SchemeScriptRegistry(), rt);
      try (Engine scheme = new Engine(text -> {}, Map.of(), List.of(lib), ResourceLimits.DEFAULT)) {
        // Lookup missing -> #f; get missing -> #f
        assertEquals(
            "#f",
            Engine.write(
                scheme.evaluate("t1.ss", "(import (rnrs) (merak fsm)) (fsm-lookup \"nope\")")
                    .value));
        assertEquals(
            "#f",
            Engine.write(
                scheme.evaluate(
                        "t2.ss",
                        "(import (rnrs) (merak fsm)) (fsm-get (fsm-lookup \"timed\") \"missing\")")
                    .value));

        // Create, advance clock past timeout, trigger fsm-handle-timeout, then fsm-reopen -> finish
        // -> DONE
        scheme.evaluate(
            "t3.ss",
            "(import (rnrs) (merak fsm)) (fsm-create (fsm-lookup \"timed\") \"inst-1\" '((k . 1)))");
        now.set(now.get().plusSeconds(30));
        Engine.Result rTimeout =
            scheme.evaluate(
                "t4.ss",
                "(import (rnrs) (merak fsm)) (cdr (assoc 'to-state (fsm-handle-timeout (fsm-lookup \"timed\") \"inst-1\")))");
        assertEquals("\"EXPIRED\"", Engine.write(rTimeout.value));

        Engine.Result rReopen =
            scheme.evaluate(
                "t5.ss",
                "(import (rnrs) (merak fsm)) (cdr (assoc 'state (fsm-reopen (fsm-lookup \"timed\") \"inst-1\" 'WAITING \"retry\")))");
        assertEquals("\"WAITING\"", Engine.write(rReopen.value));

        Engine.Result rFinish =
            scheme.evaluate(
                "t6.ss",
                "(import (rnrs) (merak fsm)) (cdr (assoc 'completed (fsm-fire (fsm-lookup \"timed\") \"inst-1\" #f \"finish\")))");
        assertEquals("#t", Engine.write(rFinish.value));

        // Rule condition + validation boundaries
        Engine.Result rRule =
            scheme.evaluate(
                "t7.ss",
                "(import (rnrs) (merak fsm))\n"
                    + "(define rm (fsm-define '((id . \"rule-m\") (states . ((A . initial) (B . final)))\n"
                    + "  (transitions . (((from . A) (to . B) (event . \"go\")\n"
                    + "    (condition . ((type . rule) (expression . \"score > 5\")))))))))\n"
                    + "(fsm-create rm \"r1\" '((score . 10)))\n"
                    + "(cdr (assoc 'to-state (fsm-fire rm \"r1\" \"e1\" \"go\")))");
        assertEquals("\"B\"", Engine.write(rRule.value));

        // Invalid machine handle & invalid spec
        assertThrows(
            Source.Error.class,
            () -> scheme.evaluate("bad1.ss", "(import (rnrs) (merak fsm)) (fsm-get 123 \"x\")"));
        assertThrows(
            Source.Error.class,
            () ->
                scheme.evaluate(
                    "bad2.ss", "(import (rnrs) (merak fsm)) (fsm-define '((id . \"x\")))"));
      }
    }
  }

  @Test
  void concurrentFiresAcrossSchemeAndJavaPreserveSingleInstanceSerialization() throws Exception {
    FsmEngineRegistry registry = new FsmEngineRegistry();
    SchemeScriptRegistry scripts = new SchemeScriptRegistry();
    scripts.register(
        "bump",
        "(import (rnrs))\n"
            + "(define (execute-action meta ctx)\n"
            + "  (let ((n (cdr (assoc 'count ctx))))\n"
            + "    `((ok . #t) (context-updates . ((count . ,(+ n 1)))))))");

    try (SchemeFsmRuntime rt = new SchemeFsmRuntime()) {
      NativeLibrary lib = MerakFsmSchemeLibrary.create(registry, scripts, rt);
      try (Engine setup = new Engine(text -> {}, Map.of(), List.of(lib), ResourceLimits.DEFAULT)) {
        setup.evaluate(
            "setup.ss",
            "(import (rnrs) (merak fsm))\n"
                + "(define m (fsm-define '((id . \"counter\")\n"
                + "  (states . ((ACTIVE . initial)))\n"
                + "  (transitions . (((from . ACTIVE) (to . ACTIVE) (event . \"inc\")\n"
                + "    (action . ((type . scheme) (script . \"bump\")))))))))\n"
                + "(fsm-create m \"c1\" '((count . 0)))");
      }

      int workers = 6;
      int perWorker = 5;
      ExecutorService pool = Executors.newFixedThreadPool(workers);
      try {
        List<Callable<Void>> tasks = new ArrayList<>();
        for (int w = 0; w < workers; w++) {
          final int wid = w;
          tasks.add(
              () -> {
                if (wid % 2 == 0) {
                  // Half via Scheme library (Mode B)
                  try (Engine eng =
                      new Engine(text -> {}, Map.of(), List.of(lib), ResourceLimits.DEFAULT)) {
                    for (int i = 0; i < perWorker; i++) {
                      eng.evaluate(
                          "w.ss",
                          "(import (rnrs) (merak fsm))\n"
                              + "(fsm-fire (fsm-lookup \"counter\") \"c1\" \"e-"
                              + wid
                              + "-"
                              + i
                              + "\" \"inc\" '())");
                    }
                  }
                } else {
                  // Half via direct Java registry (Mode A shared engine)
                  var managed = registry.find("counter").orElseThrow();
                  for (int i = 0; i < perWorker; i++) {
                    managed.fire("c1", "e-" + wid + "-" + i, "inc", Map.of());
                  }
                }
                return null;
              });
        }
        for (Future<Void> f : pool.invokeAll(tasks)) {
          f.get();
        }
      } finally {
        pool.shutdownNow();
      }

      var inst = registry.find("counter").orElseThrow().getInstance("c1");
      assertEquals(workers * perWorker, ((Number) inst.getContext().get("count")).intValue());
      assertTrue(inst.getVersion() >= workers * perWorker);
    }
  }
}
