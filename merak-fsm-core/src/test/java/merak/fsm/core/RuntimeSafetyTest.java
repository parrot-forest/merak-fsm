package merak.fsm.core;

import static org.assertj.core.api.Assertions.*;

import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiFunction;
import merak.fsm.action.*;
import merak.fsm.condition.RuleConditionEvaluator;
import merak.fsm.definition.*;
import merak.fsm.exception.FSMException;
import merak.fsm.persistence.InMemoryPersistence;
import merak.fsm.spi.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * Behavioral regressions for the audit findings and the new execution contracts.
 *
 * @author zshuo336@gmail.com
 */
class RuntimeSafetyTest {
  enum Step {
    READY,
    WORKING,
    DONE,
    UNKNOWN
  }

  static StateMachineBuilder<Step, Map<String, Object>> model(String id) {
    return StateMachineBuilder.<Step, Map<String, Object>>create(id, Step.class)
        .state(Step.READY)
        .initial()
        .end()
        .state(Step.WORKING)
        .end()
        .state(Step.DONE)
        .finalState()
        .end();
  }

  static ActionHandler<Map<String, Object>> handler(
      BiFunction<ActionDefinition, Map<String, Object>, ActionResult> fn) {
    return new ActionHandler<>() {
      public ActionType supportedType() {
        return ActionType.FIXED;
      }

      public ActionResult execute(ActionDefinition action, Map<String, Object> context) {
        return fn.apply(action, context);
      }
    };
  }

  @Test
  void transitionFailureStopsAndRetainsItsPhase() {
    var engine =
        model("fail")
            .transition(Step.READY, Step.DONE)
            .event("go")
            .action(ActionDefinition.fixed("fail"))
            .end()
            .actionHandler(handler((a, c) -> ActionResult.fail("unavailable")))
            .build();
    engine.create("one", new HashMap<>());
    var result = engine.fire("one", "go", Map.of());
    assertThat(result.isCompleted()).isFalse();
    assertThat(result.isTransitioned()).isFalse();
    assertThat(result.getActionResult().isSuccess()).isFalse();
    assertThat(result.getErrorMessage()).isEqualTo("unavailable");
    assertThat(result.getFailedPhase()).isEqualTo("transition");
    assertThat(engine.getInstance("one").getStatus()).isEqualTo(InstanceStatus.FAILED);
    assertThat(engine.getInstance("one").getCurrentState()).isEqualTo(Step.READY);
  }

  @Test
  void entryFailureNeverReportsSuccessfulCompletion() {
    var engine =
        StateMachineBuilder.<Step, Map<String, Object>>create("entry", Step.class)
            .state(Step.READY)
            .initial()
            .end()
            .state(Step.DONE)
            .finalState()
            .onEntry(ActionDefinition.fixed("fail"))
            .end()
            .transition(Step.READY, Step.DONE)
            .event("go")
            .end()
            .actionHandler(handler((a, c) -> ActionResult.fail("entry failed")))
            .build();
    engine.create("one", new HashMap<>());
    var result = engine.fire("one", "go", Map.of());
    assertThat(result.isTransitioned()).isTrue();
    assertThat(result.isCompleted()).isFalse();
    assertThat(result.getFailedPhase()).isEqualTo("entry");
    assertThat(result.getToState()).isEqualTo(Step.DONE);
    assertThat(engine.getInstance("one").getStatus()).isEqualTo(InstanceStatus.FAILED);
  }

  @Test
  void duringFailurePreventsAnOtherwiseMatchingRoute() {
    var engine =
        StateMachineBuilder.<Step, Map<String, Object>>create("during", Step.class)
            .state(Step.READY)
            .initial()
            .during(ActionDefinition.fixed("fail"))
            .end()
            .state(Step.DONE)
            .finalState()
            .end()
            .transition(Step.READY, Step.DONE)
            .always()
            .end()
            .actionHandler(handler((a, c) -> ActionResult.fail("during failed")))
            .build();
    engine.create("one", new HashMap<>());
    var result = engine.evaluate("one", Map.of());
    assertThat(result.isTransitioned()).isFalse();
    assertThat(result.getFailedPhase()).isEqualTo("during");
  }

  @Test
  void missingHandlersFailBeforeAnEngineCanRun() {
    assertThatThrownBy(
            () ->
                model("missing")
                    .transition(Step.READY, Step.DONE)
                    .event("go")
                    .action(ActionDefinition.fixed("unbound"))
                    .end()
                    .build())
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void creationCannotOverwriteStateOrHistory() {
    var engine = model("unique").transition(Step.READY, Step.WORKING).event("go").end().build();
    engine.create("one", new HashMap<>());
    engine.fire("one", "go", Map.of());
    assertThatThrownBy(() -> engine.create("one", new HashMap<>()))
        .isInstanceOf(FSMException.class);
    assertThat(engine.getInstance("one").getCurrentState()).isEqualTo(Step.WORKING);
    assertThat(engine.getInstance("one").getTransitionHistory()).hasSize(1);
  }

  @Test
  void directFinalCreationCompletes() {
    var instance = model("final").build().createFrom("one", Step.DONE, new HashMap<>());
    assertThat(instance.getStatus()).isEqualTo(InstanceStatus.COMPLETED);
    assertThat(instance.getDeadline()).isNull();
  }

  @Test
  void invalidJumpDoesNotChangeInstanceAndValidJumpRecordsReason() {
    var engine = model("jump").build();
    engine.create("one", new HashMap<>());
    assertThatThrownBy(() -> engine.jumpTo("one", Step.UNKNOWN, "reason"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThat(engine.getInstance("one").getCurrentState()).isEqualTo(Step.READY);
    var jumped = engine.jumpTo("one", Step.WORKING, "manual correction");
    assertThat(jumped.getTransitionHistory().get(0).getReason()).isEqualTo("manual correction");
  }

  @Test
  void terminalChangesRequireExplicitReopen() {
    var engine = model("terminal").build();
    engine.createFrom("one", Step.DONE, new HashMap<>());
    engine.cancel("one");
    assertThat(engine.getInstance("one").getStatus()).isEqualTo(InstanceStatus.COMPLETED);
    assertThatThrownBy(() -> engine.jumpTo("one", Step.WORKING, "reason"))
        .isInstanceOf(FSMException.class);
    var reopened = engine.reopen("one", Step.WORKING, "approved restart");
    assertThat(reopened.isRunning()).isTrue();
    assertThat(reopened.getCurrentState()).isEqualTo(Step.WORKING);
  }

  @Test
  void parserHandlesParenthesesQuotesPrecedenceAndEscapes() {
    var evaluator = new RuleConditionEvaluator<Map<String, Object>>();
    assertThat(
            evaluator
                .evaluate(
                    ConditionDefinition.rule("(a == 1 && b == 2) || c == 3"),
                    Map.of("a", 1, "b", 2, "c", 0))
                .isSatisfied())
        .isTrue();
    assertThat(
            evaluator
                .evaluate(ConditionDefinition.rule("mode == 'A||B'"), Map.of("mode", "A||B"))
                .isSatisfied())
        .isTrue();
    assertThat(
            evaluator
                .evaluate(ConditionDefinition.rule("mode == 'A\\'B'"), Map.of("mode", "A'B"))
                .isSatisfied())
        .isTrue();
    assertThat(
            evaluator
                .evaluate(
                    ConditionDefinition.rule("a == 0 || b == 2 && c == 3"),
                    Map.of("a", 0, "b", 0, "c", 0))
                .isSatisfied())
        .isTrue();
  }

  @Test
  void parserIsBoundedAndMalformedGuardsNeverPass() {
    var evaluator = new RuleConditionEvaluator<Map<String, Object>>();
    for (String invalid :
        List.of("", "a ==", "a == 1 garbage", "a = 1", "(".repeat(40) + "a == 1" + ")".repeat(40)))
      assertThat(
              evaluator.evaluate(ConditionDefinition.rule(invalid), Map.of("a", 1)).isSatisfied())
          .as(invalid)
          .isFalse();
    assertThat(evaluator.evaluate(ConditionDefinition.rule(null), Map.of()).isSatisfied())
        .isFalse();
  }

  @Test
  void numbersDoNotLoseLongPrecisionOrNumericEquality() {
    var evaluator = new RuleConditionEvaluator<Map<String, Object>>();
    assertThat(
            evaluator
                .evaluate(
                    ConditionDefinition.rule("value > 9007199254740992"),
                    Map.of("value", 9007199254740993L))
                .isSatisfied())
        .isTrue();
    assertThat(
            evaluator
                .evaluate(ConditionDefinition.rule("value == 1.00"), Map.of("value", 1))
                .isSatisfied())
        .isTrue();
    assertThat(
            evaluator
                .evaluate(ConditionDefinition.rule("value > 0"), Map.of("value", "nonnumeric"))
                .isSatisfied())
        .isFalse();
  }

  @Test
  void partialFailureRetainsPriorOutputsAndUpdates() {
    var executor = new ActionExecutor<Map<String, Object>>();
    executor.registerHandler(
        handler(
            (a, c) ->
                "first".equals(a.getHandlerRef())
                    ? ActionResult.builder()
                        .success(true)
                        .outputs(List.of("prior output"))
                        .contextUpdates(Map.of("updated", true))
                        .build()
                    : ActionResult.fail("second failed")));
    var context = new HashMap<String, Object>();
    var result =
        executor.execute(
            List.of(ActionDefinition.fixed("first"), ActionDefinition.fixed("second")), context);
    assertThat(result.isSuccess()).isFalse();
    assertThat(result.getOutputs()).containsExactly("prior output");
    assertThat(result.getContextUpdates()).containsEntry("updated", true);
    assertThat(result.getCompletedActionIds()).hasSize(1);
    assertThat(context).containsEntry("updated", true);
  }

  @Test
  void exitOutputAndContextUpdatesReachThePublicResult() {
    var engine =
        StateMachineBuilder.<Step, Map<String, Object>>create("exit", Step.class)
            .state(Step.READY)
            .initial()
            .onExit(ActionDefinition.fixed("exit"))
            .end()
            .state(Step.DONE)
            .finalState()
            .end()
            .transition(Step.READY, Step.DONE)
            .event("go")
            .end()
            .actionHandler(
                handler(
                    (a, c) ->
                        ActionResult.builder()
                            .success(true)
                            .outputs(List.of("exit output"))
                            .contextUpdates(Map.of("exited", true))
                            .build()))
            .build();
    engine.create("one", new HashMap<>());
    var result = engine.fire("one", "go", Map.of());
    assertThat(result.getOutputs()).containsExactly("exit output");
    assertThat(result.getContextUpdates()).containsEntry("exited", true);
    assertThat(engine.getInstance("one").getContext()).containsEntry("exited", true);
  }

  @Test
  void conditionDecisionAndExtractedDataArePreserved() {
    ConditionEvaluator<Map<String, Object>> evaluator =
        new ConditionEvaluator<>() {
          public ConditionType supportedType() {
            return ConditionType.LLM;
          }

          public ConditionResult evaluate(ConditionDefinition d, Map<String, Object> c) {
            return ConditionResult.withBranch("accepted", Map.of("extracted", "value"));
          }
        };
    var engine =
        model("decision")
            .conditionEvaluator(evaluator)
            .transition(Step.READY, Step.DONE)
            .when(ConditionDefinition.llm("local", "accepted"))
            .end()
            .build();
    engine.create("one", new HashMap<>());
    var result = engine.evaluate("one", Map.of());
    assertThat(result.getConditionResult().getMatchedBranch()).isEqualTo("accepted");
    assertThat(result.getContextUpdates()).containsEntry("extracted", "value");
    assertThat(engine.getInstance("one").getContext()).containsEntry("extracted", "value");
  }

  static final class Data {
    int count;
  }

  @Test
  void explicitPojoAdapterCopiesAndUpdatesTheContext() {
    ContextAdapter<Data> adapter =
        new ContextAdapter<>() {
          public Data copy(Data value) {
            Data copy = new Data();
            copy.count = value.count;
            return copy;
          }

          public void apply(Data value, Map<String, Object> updates) {
            if (updates.containsKey("count"))
              value.count = ((Number) updates.get("count")).intValue();
          }
        };
    var engine =
        StateMachineBuilder.<Step, Data>create("pojo", Step.class)
            .contextAdapter(adapter)
            .state(Step.READY)
            .initial()
            .end()
            .build();
    Data original = new Data();
    engine.create("one", original);
    engine.fire("one", "unknown", Map.of("count", 9));
    assertThat(engine.getInstance("one").getContext().count).isEqualTo(9);
    assertThat(original.count).isZero();
    var copy = engine.getInstance("one");
    copy.getContext().count = 99;
    assertThat(engine.getInstance("one").getContext().count).isEqualTo(9);
  }

  @Test
  void definitionAndNestedInputMutationCannotAlterTheEngineOrStorage() {
    var engine = model("isolated").transition(Step.READY, Step.DONE).event("go").end().build();
    var list = new ArrayList<>(List.of("original"));
    var input = new HashMap<String, Object>();
    input.put("nested", list);
    engine.create("one", input);
    list.add("outside");
    assertThat((List<?>) engine.getInstance("one").getContext().get("nested")).hasSize(1);
    assertThatThrownBy(() -> engine.getDefinition().getTransitions().clear())
        .isInstanceOf(UnsupportedOperationException.class);
    engine.getDefinition().getTransitions().get(0).setTarget(Step.UNKNOWN);
    assertThat(engine.fire("one", "go", Map.of()).isCompleted()).isTrue();
  }

  @Test
  void sharedStorageRejectsTheWrongMachine() {
    var storage = new InMemoryPersistence<Step, Map<String, Object>>();
    var first = model("first").persistence(storage).build();
    var second =
        model("second")
            .persistence(storage)
            .transition(Step.READY, Step.DONE)
            .event("go")
            .end()
            .build();
    first.create("one", new HashMap<>());
    assertThatThrownBy(() -> second.fire("one", "go", Map.of())).isInstanceOf(FSMException.class);
    assertThat(first.getInstance("one").getCurrentState()).isEqualTo(Step.READY);
  }

  @Test
  @Timeout(10)
  void concurrentEventsExecuteTheTransitionSideEffectOnce() throws Exception {
    var count = new AtomicInteger();
    var storage = new InMemoryPersistence<Step, Map<String, Object>>();
    var engine =
        model("concurrent")
            .persistence(storage)
            .transition(Step.READY, Step.DONE)
            .event("go")
            .action(ActionDefinition.fixed("effect"))
            .end()
            .actionHandler(
                handler(
                    (a, c) -> {
                      count.incrementAndGet();
                      return ActionResult.success();
                    }))
            .build();
    engine.create("one", new HashMap<>());
    var pool = Executors.newFixedThreadPool(8);
    var start = new CountDownLatch(1);
    try {
      var futures = new ArrayList<Future<TransitionResult<Step>>>();
      for (int i = 0; i < 40; i++)
        futures.add(
            pool.submit(
                () -> {
                  start.await();
                  return engine.fire("one", "go", Map.of());
                }));
      start.countDown();
      int transitioned = 0;
      for (var future : futures)
        if (future.get(5, TimeUnit.SECONDS).isTransitioned()) transitioned++;
      assertThat(transitioned).isEqualTo(1);
      assertThat(count.get()).isEqualTo(1);
      assertThat(engine.getInstance("one").getTransitionHistory()).hasSize(1);
    } finally {
      pool.shutdownNow();
    }
  }

  @Test
  void duplicateEventIdsArePersistedAndDoNotRepeatSelfTransitionActions() {
    var count = new AtomicInteger();
    var engine =
        model("dedup")
            .transition(Step.READY, Step.READY)
            .event("tick")
            .action(ActionDefinition.fixed("effect"))
            .end()
            .actionHandler(
                handler(
                    (a, c) -> {
                      count.incrementAndGet();
                      return ActionResult.success();
                    }))
            .build();
    engine.create("one", new HashMap<>());
    engine.fire("one", "event-1", "tick", Map.of());
    var duplicate = engine.fire("one", "event-1", "tick", Map.of());
    assertThat(duplicate.isDuplicate()).isTrue();
    assertThat(count.get()).isEqualTo(1);
    assertThat(engine.getInstance("one").getProcessedEventIds()).containsExactly("event-1");
  }

  @Test
  void outputFramesNeverReachPersistence() {
    var storage = new InMemoryPersistence<Step, Map<String, Object>>();
    var engine =
        model("outputs")
            .persistence(storage)
            .transition(Step.READY, Step.DONE)
            .event("go")
            .action(ActionDefinition.fixed("output"))
            .end()
            .actionHandler(handler((a, c) -> ActionResult.success(List.of("output"))))
            .build();
    engine.create("one", new HashMap<>());
    assertThat(engine.fire("one", "go", Map.of()).getOutputs()).containsExactly("output");
    assertThat(storage.load("one").getOutputs()).isEmpty();
    assertThat(storage.load("one").getContext())
        .doesNotContainKeys("outputFrames", "outputHistory");
    assertThat(storage.load("one").getOutputHistory()).containsExactly("output");
  }

  @Test
  void invalidModelsAndAutoEventsAreRejectedBeforeExecution() {
    assertThatThrownBy(
            () -> model("bad").transition(Step.READY, Step.UNKNOWN).event("go").end().build())
        .isInstanceOf(IllegalArgumentException.class);
    var auto = ConditionDefinition.builder().type(ConditionType.AUTO).build();
    assertThatThrownBy(
            () ->
                model("bad").transition(Step.READY, Step.DONE).event("go").when(auto).end().build())
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(
            () -> model("bad").transition(Step.READY, Step.READY).when(auto).end().build())
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void automaticChainsReportTheOriginalStateAndEveryStep() {
    var auto = ConditionDefinition.builder().type(ConditionType.AUTO).build();
    var engine =
        model("chain")
            .transition(Step.READY, Step.WORKING)
            .event("go")
            .end()
            .transition(Step.WORKING, Step.DONE)
            .when(auto)
            .end()
            .build();
    engine.create("one", new HashMap<>());
    var result = engine.fire("one", "go", Map.of());
    assertThat(result.getFromState()).isEqualTo(Step.READY);
    assertThat(result.getToState()).isEqualTo(Step.DONE);
    assertThat(result.getSteps()).hasSize(2);
    assertThat(result.isCompleted()).isTrue();
  }

  @Test
  void autoBudgetFailsWithoutRecursion() {
    var auto = ConditionDefinition.builder().type(ConditionType.AUTO).build();
    var engine =
        model("budget")
            .executionOptions(new ExecutionOptions(1, 10, 10, 10))
            .transition(Step.READY, Step.WORKING)
            .when(auto)
            .end()
            .transition(Step.WORKING, Step.DONE)
            .when(auto)
            .end()
            .build();
    var instance = engine.create("one", new HashMap<>());
    assertThat(instance.getStatus()).isEqualTo(InstanceStatus.FAILED);
    assertThat(instance.getFailurePhase()).isEqualTo("auto");
  }

  @Test
  void retentionAndCapacityAreBounded() {
    var storage = new InMemoryPersistence<Step, Map<String, Object>>(ContextValues.mapAdapter(), 1);
    var engine =
        model("bounded")
            .persistence(storage)
            .executionOptions(new ExecutionOptions(4, 2, 2, 2))
            .transition(Step.READY, Step.READY)
            .event("tick")
            .action(ActionDefinition.fixed("output"))
            .end()
            .actionHandler(handler((a, c) -> ActionResult.success(List.of("output"))))
            .build();
    engine.create("one", new HashMap<>());
    for (int i = 0; i < 8; i++) engine.fire("one", "event-" + i, "tick", Map.of());
    var snapshot = engine.getInstance("one");
    assertThat(snapshot.getTransitionHistory()).hasSize(2);
    assertThat(snapshot.getOutputHistory()).hasSize(2);
    assertThat(snapshot.getProcessedEventIds()).hasSize(2);
    assertThatThrownBy(() -> engine.create("two", new HashMap<>()))
        .isInstanceOf(IllegalStateException.class);
    storage.delete("one");
    assertThatCode(() -> engine.create("two", new HashMap<>())).doesNotThrowAnyException();
  }

  @Test
  void factoryIdsDoNotRequireClockGranularity() {
    var ids = new HashSet<String>();
    for (int i = 0; i < 10000; i++)
      assertThat(ids.add(ActionDefinition.fixed("same").getActionId())).isTrue();
  }

  @Test
  void updatesNotifyObserversUsingCopies() {
    var calls = new AtomicInteger();
    var engine =
        StateMachineBuilder.<Step, Map<String, Object>>create("observer", Step.class)
            .state(Step.READY)
            .initial()
            .onEntry(ActionDefinition.fixed("update"))
            .end()
            .actionHandler(handler((a, c) -> ActionResult.successWithUpdates(Map.of("value", 1))))
            .build();
    engine.setContextUpdateCallback(
        context -> {
          calls.incrementAndGet();
          context.put("value", 99);
        });
    engine.create("one", new HashMap<>());
    assertThat(calls.get()).isEqualTo(1);
    assertThat(engine.getInstance("one").getContext()).containsEntry("value", 1);
  }

  static final class MutableClock extends Clock {
    Instant now = Instant.parse("2025-01-01T00:00:00Z");

    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    public Clock withZone(ZoneId zone) {
      return this;
    }

    public Instant instant() {
      return now;
    }
  }

  @Test
  void deadlinesAndCapturedTimerRevisionsAreEnforced() {
    var clock = new MutableClock();
    var engine =
        StateMachineBuilder.<Step, Map<String, Object>>create("timer", Step.class)
            .clock(clock)
            .state(Step.READY)
            .initial()
            .timeout(Duration.ofDays(30), Step.DONE)
            .end()
            .state(Step.DONE)
            .finalState()
            .end()
            .build();
    var created = engine.create("one", new HashMap<>());
    assertThat(engine.handleTimeout("one").isCompleted()).isFalse();
    clock.now = clock.now.plus(Duration.ofDays(31));
    assertThat(engine.handleTimeout("one", created.getVersion() + 1, Step.READY).isCompleted())
        .isFalse();
    assertThat(engine.handleTimeout("one", created.getVersion(), Step.READY).isCompleted())
        .isTrue();
  }

  @Test
  void completionDelayIsAnAvailabilityTimestampRatherThanBlocking() {
    var clock = new MutableClock();
    var engine =
        StateMachineBuilder.<Step, Map<String, Object>>create("delivery", Step.class)
            .clock(clock)
            .state(Step.READY)
            .initial()
            .end()
            .state(Step.DONE)
            .finalState()
            .completionDelay(Duration.ofHours(1))
            .end()
            .transition(Step.READY, Step.DONE)
            .event("go")
            .end()
            .build();
    engine.create("one", new HashMap<>());
    var result = engine.fire("one", "go", Map.of());
    assertThat(result.getOutputAvailableAt()).isEqualTo(clock.instant().plusSeconds(3600));
  }

  @Test
  void compareAndSetConflictsAreSurfacedInsteadOfReportingSuccess() {
    var storage =
        new InMemoryPersistence<Step, Map<String, Object>>() {
          public boolean compareAndSet(
              StateMachineInstance<Step, Map<String, Object>> instance, long version) {
            return false;
          }
        };
    var engine =
        model("cas")
            .persistence(storage)
            .transition(Step.READY, Step.DONE)
            .event("go")
            .end()
            .build();
    engine.create("one", new HashMap<>());
    assertThatThrownBy(() -> engine.fire("one", "go", Map.of()))
        .isInstanceOf(FSMException.class)
        .hasMessageContaining("Snapshot conflict");
    assertThat(engine.getInstance("one").getCurrentState()).isEqualTo(Step.READY);
  }

  @Test
  void storageFailuresNeverReturnSuccessOrMutateCommittedSnapshots() {
    var storage =
        new InMemoryPersistence<Step, Map<String, Object>>() {
          public boolean compareAndSet(
              StateMachineInstance<Step, Map<String, Object>> instance, long version) {
            throw new IllegalStateException("storage unavailable");
          }
        };
    var engine =
        model("store")
            .persistence(storage)
            .transition(Step.READY, Step.DONE)
            .event("go")
            .end()
            .build();
    engine.create("one", new HashMap<>());
    assertThatThrownBy(() -> engine.fire("one", "go", Map.of())).hasMessage("storage unavailable");
    assertThat(engine.getInstance("one").getCurrentState()).isEqualTo(Step.READY);
  }

  @Test
  void changingAModelRequiresExplicitSnapshotMigration() {
    var storage = new InMemoryPersistence<Step, Map<String, Object>>();
    var original = model("versioned").persistence(storage).build();
    original.create("one", new HashMap<>());
    var replacement =
        model("versioned")
            .persistence(storage)
            .transition(Step.READY, Step.DONE)
            .event("new-event")
            .end()
            .build();
    assertThatThrownBy(() -> replacement.fire("one", "new-event", Map.of()))
        .isInstanceOf(FSMException.class)
        .hasMessageContaining("Definition version mismatch");
  }

  @Test
  void reservedInputKeysCannotCorruptExecutionMetadata() {
    var engine = model("input").build();
    engine.create("one", new HashMap<>());
    assertThatThrownBy(() -> engine.fire("one", "go", Map.of("outputFrames", List.of("forged"))))
        .isInstanceOf(IllegalArgumentException.class);
    assertThat(engine.getInstance("one").isRunning()).isTrue();
  }

  @Test
  void nestedMutationsFailWithoutRecursiveSideEffects() {
    var reference =
        new java.util.concurrent.atomic.AtomicReference<
            StateMachineEngine<Step, Map<String, Object>>>();
    var engine =
        model("reentry")
            .transition(Step.READY, Step.DONE)
            .event("go")
            .action(ActionDefinition.fixed("nested"))
            .end()
            .actionHandler(
                handler(
                    (a, c) -> {
                      reference.get().fire("one", "go", Map.of());
                      return ActionResult.success();
                    }))
            .build();
    reference.set(engine);
    engine.create("one", new HashMap<>());
    var result = engine.fire("one", "go", Map.of());
    assertThat(result.isCompleted()).isFalse();
    assertThat(result.getFailedPhase()).isEqualTo("transition");
    assertThat(result.getErrorMessage()).contains("Nested mutating engine calls");
  }

  @Test
  void duplicateFailedEventsRetainFailureVisibility() {
    var engine =
        model("failed-dedup")
            .transition(Step.READY, Step.DONE)
            .event("go")
            .action(ActionDefinition.fixed("fail"))
            .end()
            .actionHandler(handler((a, c) -> ActionResult.fail("failed")))
            .build();
    engine.create("one", new HashMap<>());
    engine.fire("one", "event", "go", Map.of());
    var result = engine.fire("one", "event", "go", Map.of());
    assertThat(result.isDuplicate()).isTrue();
    assertThat(result.getActionResult().isSuccess()).isFalse();
    assertThat(result.getErrorMessage()).isEqualTo("failed");
  }

  @Test
  void executionObserversSeeCommittedStatusAndCannotInvalidateIt() {
    var observed = new java.util.concurrent.CopyOnWriteArrayList<ExecutionEvent<Step>>();
    var engine =
        model("observed")
            .transition(Step.READY, Step.DONE)
            .event("go")
            .end()
            .executionListener(observed::add)
            .build();
    engine.create("one", new HashMap<>());
    var result = engine.fire("one", "go", Map.of());
    assertThat(observed).hasSize(2);
    assertThat(observed.get(1).executionId()).isEqualTo(result.getExecutionId());
    assertThat(observed.get(1).status()).isEqualTo(InstanceStatus.COMPLETED);
    assertThat(observed.get(1).transitionCount()).isEqualTo(1);
    engine.setExecutionListener(
        event -> {
          throw new IllegalStateException("observer unavailable");
        });
    assertThatCode(() -> engine.create("two", new HashMap<>())).doesNotThrowAnyException();
    assertThat(engine.getInstance("two")).isNotNull();
  }

  @Test
  void fingerprintsAreIndependentOfStateAndTransitionListOrdering() {
    var first =
        model("stable")
            .transition(Step.READY, Step.WORKING)
            .event("go")
            .end()
            .transition(Step.WORKING, Step.DONE)
            .event("finish")
            .end()
            .buildDefinition();
    var reordered = DefinitionSnapshots.copy(first);
    var states = new ArrayList<>(reordered.getStates());
    Collections.reverse(states);
    reordered.setStates(states);
    var transitions = new ArrayList<>(reordered.getTransitions());
    Collections.reverse(transitions);
    reordered.setTransitions(transitions);
    assertThat(DefinitionSnapshots.fingerprint(first))
        .isEqualTo(DefinitionSnapshots.fingerprint(reordered));
  }

  @Test
  void handlersCannotMutateTheCompiledActionDefinition() {
    var engine =
        StateMachineBuilder.<Step, Map<String, Object>>create("action-copy", Step.class)
            .state(Step.READY)
            .initial()
            .onEntry(ActionDefinition.fixed("original"))
            .end()
            .actionHandler(
                handler(
                    (action, context) -> {
                      String original = action.getHandlerRef();
                      action.setHandlerRef("changed");
                      action.getParams().put("changed", true);
                      return ActionResult.successWithUpdates(Map.of("seen", original));
                    }))
            .build();
    assertThat(engine.create("one", Map.of()).getContext()).containsEntry("seen", "original");
    assertThat(engine.create("two", Map.of()).getContext()).containsEntry("seen", "original");
    assertThat(engine.getDefinition().getStates().get(0).getEntryActions().get(0).getParams())
        .isEmpty();
  }

  @Test
  void publishedEnginesFreezeTheirExtensionBindings() {
    var definition = model("frozen").buildDefinition();
    var router = new merak.fsm.router.TransitionRouter<Step, Map<String, Object>>(definition);
    var actions = new ActionExecutor<Map<String, Object>>();
    new StateMachineEngine<>(
        definition, router, actions, new InMemoryPersistence<Step, Map<String, Object>>());
    assertThatThrownBy(() -> actions.registerHandler(handler((a, c) -> ActionResult.success())))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("frozen");
    assertThatThrownBy(() -> router.registerEvaluator(new RuleConditionEvaluator<>()))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("frozen");
  }

  @Test
  void generatedBranchIdsIncludeExpectationsAndAreStableAcrossRebuilds() {
    ConditionEvaluator<Map<String, Object>> evaluator =
        new ConditionEvaluator<>() {
          public ConditionType supportedType() {
            return ConditionType.LLM;
          }

          public ConditionResult evaluate(
              ConditionDefinition condition, Map<String, Object> context) {
            return Objects.equals(condition.getExpectation(), context.get("branch"))
                ? ConditionResult.withBranch(condition.getExpectation(), Map.of())
                : ConditionResult.notSatisfied("other branch");
          }
        };
    var draft =
        model("branches")
            .transition(Step.READY, Step.DONE)
            .when(ConditionDefinition.llm("same-prompt", "first"))
            .end()
            .transition(Step.READY, Step.DONE)
            .when(ConditionDefinition.llm("same-prompt", "second"))
            .end();
    var engine = draft.conditionEvaluator(evaluator).build();
    assertThat(engine.getDefinition().getTransitions())
        .extracting(TransitionDefinition::getTransitionId)
        .doesNotHaveDuplicates();
    engine.create("one", Map.of());
    assertThat(
            engine
                .evaluate("one", Map.of("branch", "second"))
                .getConditionResult()
                .getMatchedBranch())
        .isEqualTo("second");
    assertThat(DefinitionSnapshots.identity("a|b", "c"))
        .isNotEqualTo(DefinitionSnapshots.identity("a", "b|c"));
    var rebuilt =
        model("branches")
            .transition(Step.READY, Step.DONE)
            .when(ConditionDefinition.llm("same-prompt", "first"))
            .end()
            .transition(Step.READY, Step.DONE)
            .when(ConditionDefinition.llm("same-prompt", "second"))
            .end()
            .buildDefinition();
    assertThat(DefinitionSnapshots.fingerprint(engine.getDefinition()))
        .isEqualTo(DefinitionSnapshots.fingerprint(rebuilt));
  }

  @Test
  void manuallyAssembledEnginesRejectMismatchedRouters() {
    var expected = model("expected").buildDefinition();
    var other = model("other").buildDefinition();
    var router = new merak.fsm.router.TransitionRouter<Step, Map<String, Object>>(other);
    assertThatThrownBy(
            () ->
                new StateMachineEngine<>(
                    expected,
                    router,
                    new ActionExecutor<Map<String, Object>>(),
                    new InMemoryPersistence<Step, Map<String, Object>>()))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("does not match");
  }

  @Test
  void invalidCustomRoutesNeverPersistUndefinedStates() {
    var definition = model("route-guard").buildDefinition();
    var router =
        new merak.fsm.router.TransitionRouter<Step, Map<String, Object>>(definition) {
          public merak.fsm.router.RouteResult<Step> route(
              Step state, String event, Map<String, Object> context) {
            return merak.fsm.router.RouteResult.matched(
                TransitionDefinition.<Step>builder()
                    .transitionId("invalid")
                    .source(state)
                    .target(Step.UNKNOWN)
                    .build(),
                ConditionResult.satisfied());
          }
        };
    var engine =
        new StateMachineEngine<>(
            definition,
            router,
            new ActionExecutor<Map<String, Object>>(),
            new InMemoryPersistence<Step, Map<String, Object>>());
    engine.create("one", Map.of());
    var result = engine.fire("one", "go", Map.of());
    assertThat(result.isTransitioned()).isFalse();
    assertThat(engine.getInstance("one").getCurrentState()).isEqualTo(Step.READY);
    assertThat(engine.getInstance("one").getStatus()).isEqualTo(InstanceStatus.FAILED);
  }
}
