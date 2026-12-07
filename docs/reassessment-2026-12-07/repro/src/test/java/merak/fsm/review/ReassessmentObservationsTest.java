package merak.fsm.review;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Duration;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import merak.fsm.action.ActionResult;
import merak.fsm.core.*;
import merak.fsm.definition.*;
import merak.fsm.persistence.InMemoryPersistence;
import merak.fsm.spi.*;
import merak.fsm.spring.annotation.*;
import merak.fsm.spring.registry.FSMAnnotationScanner;
import org.junit.jupiter.api.Test;

/** Baseline observations, not desired-behavior acceptance tests. Author: zshuo336@gmail.com. */
class ReassessmentObservationsTest {
  enum Step { READY, DONE }

  private StateMachineBuilder<Step, Map<String, Object>> builder(String id) {
    return StateMachineBuilder.<Step, Map<String, Object>>create(id, Step.class)
        .state(Step.READY).initial().end()
        .state(Step.DONE).finalState().end();
  }

  private ActionHandler<Map<String, Object>> handler(AtomicInteger calls, boolean update) {
    return new ActionHandler<>() {
      public ActionType supportedType() { return ActionType.FIXED; }
      public String getHandlerId() { return "expected"; }
      public ActionResult execute(ActionDefinition action, Map<String, Object> context) {
        calls.incrementAndGet();
        return update ? ActionResult.successWithUpdates(Map.of("updated", true)) : ActionResult.success();
      }
    };
  }

  @Test void explicitUnknownBeanReferenceFallsBackToSoleHandler() {
    var calls = new AtomicInteger();
    var b = builder("reference").actionHandler(handler(calls, false));
    b.transition(Step.READY, Step.DONE).event("go")
        .action(ActionDefinition.fixed("@missing.perform")).end();
    var e = b.build();
    e.create("one", Map.of());
    assertTrue(e.fire("one", "go", Map.of()).isCompleted());
    assertEquals(1, calls.get());
  }

  @Test void exhaustedCapacityStillExecutesEntryBeforeRejectingCreate() {
    var calls = new AtomicInteger();
    var storage = new InMemoryPersistence<Step, Map<String, Object>>(ContextValues.mapAdapter(), 1);
    var b = StateMachineBuilder.<Step, Map<String, Object>>create("capacity", Step.class)
        .state(Step.READY).initial().onEntry(ActionDefinition.fixed("expected")).end()
        .actionHandler(handler(calls, false)).persistence(storage);
    var e = b.build();
    e.create("one", Map.of());
    assertThrows(IllegalStateException.class, () -> e.create("two", Map.of()));
    assertEquals(2, calls.get());
    assertNull(e.getInstance("two"));
  }

  @Test void updateCallbackRunsBeforeFailedCommit() {
    var calls = new AtomicInteger();
    var observed = new AtomicInteger();
    var storage = new InMemoryPersistence<Step, Map<String, Object>>() {
      @Override public boolean compareAndSet(StateMachineInstance<Step, Map<String, Object>> i, long v) {
        return false;
      }
    };
    var b = builder("callback").actionHandler(handler(calls, true)).persistence(storage);
    b.transition(Step.READY, Step.DONE).event("go")
        .action(ActionDefinition.fixed("expected")).end();
    var e = b.build();
    e.create("one", Map.of());
    e.setContextUpdateCallback(c -> { if (Boolean.TRUE.equals(c.get("updated"))) observed.incrementAndGet(); });
    assertThrows(RuntimeException.class, () -> e.fire("one", "go", Map.of()));
    assertEquals(1, observed.get());
    assertFalse(e.getInstance("one").getContext().containsKey("updated"));
  }

  @FSMDefinition(machineId = "negative", stateEnum = Step.class)
  static class NegativeTimeout {
    @FSMState(value = "READY", type = StateType.INITIAL, timeoutMs = -1, timeoutTarget = "DONE")
    void ready() {}
    @FSMState(value = "DONE", type = StateType.FINAL) void done() {}
  }

  @Test void negativeAnnotationTimeoutSilentlyDisappears() {
    var scanner = new FSMAnnotationScanner();
    scanner.postProcessAfterInitialization(new NegativeTimeout(), "negative");
    var d = scanner.<Step>getDefinition("negative");
    assertNull(d.getStateDefinition(Step.READY).getTimeout());
    assertNull(d.getStateDefinition(Step.READY).getTimeoutTarget());
  }

  @Test void finalStateTimeoutIsAcceptedButClearedOnEntry() {
    var b = StateMachineBuilder.<Step, Map<String, Object>>create("final-timeout", Step.class)
        .state(Step.READY).initial().end()
        .state(Step.DONE).finalState().timeout(Duration.ofSeconds(1), Step.READY).end();
    var e = b.build();
    assertNull(e.createFrom("one", Step.DONE, Map.of()).getDeadline());
    assertEquals(Step.DONE, e.handleTimeout("one").getFromState());
  }

  @Test void registryAcceptsAnAliasThatDisagreesWithMachineIdentity() {
    var e = builder("actual").build();
    var registry = new StateMachineRegistry();
    registry.registerEngine("alias", e);
    assertSame(e, registry.getEngine("alias"));
    assertEquals("actual", registry.getEngine("alias").getDefinition().getMachineId());
    assertTrue(registry.getMachineIds().isEmpty());
  }

  @Test void invalidNumericInputSelectsFallbackWithoutExposingFailedGuard() {
    var b = builder("invalid-rule");
    b.transition(Step.READY, Step.DONE).id("numeric").event("go").priority(10).when("amount > 10").end();
    b.transition(Step.READY, Step.READY).id("fallback").event("go").always().end();
    var e = b.build();
    e.create("one", Map.of());
    var r = e.fire("one", "go", Map.of("amount", "invalid"));
    assertEquals("fallback", r.getTransitionId());
    assertTrue(r.getActionResult().isSuccess());
    assertEquals(1, r.getConditionResults().size());
    assertTrue(r.getConditionResults().get(0).isSatisfied());
  }

  @Test void missingActionIdIsAcceptedAndReportedAsNull() {
    var calls = new AtomicInteger();
    var b = builder("action-id").actionHandler(handler(calls, false));
    b.transition(Step.READY, Step.DONE).event("go")
        .action(ActionDefinition.builder().type(ActionType.FIXED).handlerRef("expected").build()).end();
    var e = b.build();
    e.create("one", Map.of());
    var r = e.fire("one", "go", Map.of());
    assertEquals(Collections.singletonList(null), r.getActionResult().getCompletedActionIds());
  }
}
