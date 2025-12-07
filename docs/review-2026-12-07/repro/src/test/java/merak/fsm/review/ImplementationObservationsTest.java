package merak.fsm.review;

import merak.fsm.action.ActionExecutor;
import merak.fsm.action.ActionResult;
import merak.fsm.condition.RuleConditionEvaluator;
import merak.fsm.core.StateMachineBuilder;
import merak.fsm.core.StateMachineEngine;
import merak.fsm.core.StateMachineInstance;
import merak.fsm.core.StateMachineRegistry;
import merak.fsm.definition.ActionDefinition;
import merak.fsm.definition.ConditionDefinition;
import merak.fsm.definition.StateType;
import merak.fsm.persistence.InMemoryPersistence;
import merak.fsm.spi.*;
import merak.fsm.spring.annotation.FSMDefinition;
import merak.fsm.spring.annotation.FSMState;
import merak.fsm.spring.config.FSMAutoConfiguration;
import merak.fsm.spring.registry.FSMAnnotationScanner;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiFunction;

import static org.assertj.core.api.Assertions.*;

/**
 * These tests intentionally assert observed defects and semantic boundaries.
 * Passing means the observation was reproduced, not that the behavior is desirable.
 *
 * @author zshuo336@gmail.com
 */
class ImplementationObservationsTest {
    enum Step { A, B, C, UNDEFINED }

    private static StateMachineBuilder<Step, Map<String, Object>> builder(String id) {
        return StateMachineBuilder.<Step, Map<String, Object>>create(id, Step.class)
                .state(Step.A).initial().end()
                .state(Step.B).end()
                .state(Step.C).finalState().end();
    }

    private static ActionHandler<Map<String, Object>> handler(
            BiFunction<ActionDefinition, Map<String, Object>, ActionResult> action) {
        return new ActionHandler<>() {
            public ActionType supportedType() { return ActionType.FIXED; }
            public ActionResult execute(ActionDefinition definition, Map<String, Object> context) {
                return action.apply(definition, context);
            }
        };
    }

    @Test
    void transitionFailureReportedAsSuccessfulCompletion() {
        var engine = builder("failure")
                .transition(Step.A, Step.C).event("go").action(ActionDefinition.fixed("fail")).end()
                .actionHandler(handler((a, c) -> ActionResult.fail("action failed"))).build();
        engine.create("failure_1", new HashMap<>());
        var result = engine.fire("failure_1", "go", Map.of());
        assertThat(result.isCompleted()).isTrue();
        assertThat(result.getActionResult().isSuccess()).isTrue();
        assertThat(result.getErrorMessage()).isNull();
        assertThat(engine.getInstance("failure_1").getStatus()).isEqualTo(InstanceStatus.COMPLETED);
    }

    @Test
    void entryFailureDoesNotStopCompletion() {
        var engine = StateMachineBuilder.<Step, Map<String, Object>>create("entry", Step.class)
                .state(Step.A).initial().end()
                .state(Step.C).finalState().onEntry(ActionDefinition.fixed("fail")).end()
                .transition(Step.A, Step.C).event("go").end()
                .actionHandler(handler((a, c) -> ActionResult.fail("entry failed"))).build();
        engine.create("entry_1", new HashMap<>());
        assertThat(engine.fire("entry_1", "go", Map.of()).isCompleted()).isTrue();
    }

    @Test
    void duringFailureStillRoutesWhenConditionMatches() {
        var engine = StateMachineBuilder.<Step, Map<String, Object>>create("during", Step.class)
                .state(Step.A).initial().during(ActionDefinition.fixed("fail")).end()
                .state(Step.C).finalState().end()
                .transition(Step.A, Step.C).always().end()
                .actionHandler(handler((a, c) -> ActionResult.fail("during failed"))).build();
        engine.create("during_1", new HashMap<>());
        assertThat(engine.evaluate("during_1", Map.of()).isCompleted()).isTrue();
    }

    @Test
    void missingActionHandlerStillReportsCompletion() {
        var engine = builder("missing")
                .transition(Step.A, Step.C).event("go").action(ActionDefinition.fixed("unbound")).end().build();
        engine.create("missing_1", new HashMap<>());
        assertThat(engine.fire("missing_1", "go", Map.of()).isCompleted()).isTrue();
    }

    @Test
    void duplicateCreateOverwritesExistingInstance() {
        var engine = builder("duplicate").transition(Step.A, Step.B).event("go").end().build();
        engine.create("same", new HashMap<>(Map.of("value", "original")));
        engine.fire("same", "go", Map.of());
        engine.create("same", new HashMap<>(Map.of("value", "replacement")));
        assertThat(engine.getInstance("same").getCurrentState()).isEqualTo(Step.A);
        assertThat(engine.getInstance("same").getTransitionHistory()).isEmpty();
        assertThat(engine.getInstance("same").getContext()).containsEntry("value", "replacement");
    }

    @Test
    void creatingDirectlyInFinalStateLeavesRunningStatus() {
        var engine = builder("final").build();
        var instance = engine.createFrom("final_1", Step.C, new HashMap<>());
        assertThat(instance.getCurrentState()).isEqualTo(Step.C);
        assertThat(instance.getStatus()).isEqualTo(InstanceStatus.RUNNING);
    }

    @Test
    void jumpAcceptsUndefinedTargetAndDropsAuditReason() {
        var engine = builder("jump").build();
        engine.create("jump_1", new HashMap<>());
        var instance = engine.jumpTo("jump_1", Step.UNDEFINED, "review reason");
        assertThat(instance.getCurrentState()).isEqualTo(Step.UNDEFINED);
        assertThat(engine.getDefinition().getStateDefinition(Step.UNDEFINED)).isNull();
        assertThat(instance.getTransitionHistory().get(0).getReason()).isNull();
    }

    @Test
    void cancelRewritesAlreadyCompletedStatus() {
        var engine = builder("cancel").transition(Step.A, Step.C).event("go").end().build();
        engine.create("cancel_1", new HashMap<>());
        engine.fire("cancel_1", "go", Map.of());
        engine.cancel("cancel_1");
        assertThat(engine.getInstance("cancel_1").getStatus()).isEqualTo(InstanceStatus.CANCELLED);
    }

    @Test
    void jumpOutOfFinalStateKeepsCompletedStatus() {
        var engine = builder("completed").transition(Step.A, Step.C).event("go").end().build();
        engine.create("completed_1", new HashMap<>());
        engine.fire("completed_1", "go", Map.of());
        var instance = engine.jumpTo("completed_1", Step.B, "restart");
        assertThat(instance.getCurrentState()).isEqualTo(Step.B);
        assertThat(instance.getStatus()).isEqualTo(InstanceStatus.COMPLETED);
    }

    @Test
    void parenthesizedLogicalRuleOverflowsStack() {
        var evaluator = new RuleConditionEvaluator<Map<String, Object>>();
        assertThatThrownBy(() -> evaluator.evaluate(
                ConditionDefinition.rule("(a == 1 && b == 2)"), Map.of("a", 1, "b", 2)))
                .isInstanceOf(StackOverflowError.class);
    }

    @Test
    void quotedLogicalOperatorIsParsedAsSyntax() {
        var evaluator = new RuleConditionEvaluator<Map<String, Object>>();
        assertThat(evaluator.evaluate(ConditionDefinition.rule("mode == 'A||B'"),
                Map.of("mode", "A||B")).isSatisfied()).isFalse();
    }

    @Test
    void doubleConversionLosesLongComparisonPrecision() {
        var evaluator = new RuleConditionEvaluator<Map<String, Object>>();
        assertThat(evaluator.evaluate(ConditionDefinition.rule("value > 9007199254740992"),
                Map.of("value", 9007199254740993L)).isSatisfied()).isFalse();
    }

    @Test
    void emptyRuleIsUnconditionallySatisfied() {
        var evaluator = new RuleConditionEvaluator<Map<String, Object>>();
        assertThat(evaluator.evaluate(ConditionDefinition.rule(""), Map.of()).isSatisfied()).isTrue();
    }

    @Test
    void partialFailureDropsEarlierOutputsButKeepsContextMutation() {
        var executor = new ActionExecutor<Map<String, Object>>();
        executor.registerHandler(handler((a, c) -> "first".equals(a.getHandlerRef())
                ? ActionResult.builder().success(true).outputs(List.of("first output"))
                    .contextUpdates(Map.of("updated", true)).build()
                : ActionResult.fail("second failed")));
        var context = new HashMap<String, Object>();
        var result = executor.execute(List.of(ActionDefinition.fixed("first"), ActionDefinition.fixed("second")), context);
        assertThat(result.isSuccess()).isFalse();
        assertThat(result.getOutputs()).isEmpty();
        assertThat(context).containsEntry("updated", true);
    }

    @Test
    void exitOutputsAreDroppedAlthoughExitUpdatesAreApplied() {
        var engine = StateMachineBuilder.<Step, Map<String, Object>>create("exit", Step.class)
                .state(Step.A).initial().onExit(ActionDefinition.fixed("exit")).end()
                .state(Step.C).finalState().end()
                .transition(Step.A, Step.C).event("go").end()
                .actionHandler(handler((a, c) -> ActionResult.builder().success(true)
                        .outputs(List.of("exit output")).contextUpdates(Map.of("exited", true)).build())).build();
        engine.create("exit_1", new HashMap<>());
        var result = engine.fire("exit_1", "go", Map.of());
        assertThat(result.getOutputs()).doesNotContain("exit output");
        assertThat(engine.getInstance("exit_1").getContext()).containsEntry("exited", true);
        assertThat(result.getContextUpdates()).isEmpty();
    }

    @Test
    void conditionMetadataAndExtractedDataAreNotPropagated() {
        ConditionEvaluator<Map<String, Object>> evaluator = new ConditionEvaluator<>() {
            public ConditionType supportedType() { return ConditionType.LLM; }
            public ConditionResult evaluate(ConditionDefinition d, Map<String, Object> c) {
                return ConditionResult.withBranch("accepted", Map.of("extracted", "value"));
            }
        };
        var engine = builder("metadata").conditionEvaluator(evaluator)
                .transition(Step.A, Step.C).when(ConditionDefinition.llm("local", "accepted")).end().build();
        engine.create("metadata_1", new HashMap<>());
        var result = engine.evaluate("metadata_1", Map.of());
        assertThat(result.isCompleted()).isTrue();
        assertThat(result.getConditionResult()).isNull();
        assertThat(engine.getInstance("metadata_1").getContext()).doesNotContainKey("extracted");
    }

    static final class Context { int count; }

    @Test
    void pojoInputIsIgnored() {
        var engine = StateMachineBuilder.<Step, Context>create("pojo", Step.class)
                .state(Step.A).initial().end().build();
        var context = new Context();
        engine.create("pojo_1", context);
        engine.fire("pojo_1", "unknown", Map.of("count", 9));
        assertThat(context.count).isZero();
    }

    @Test
    void definitionsCanBeMutatedAfterEngineConstruction() {
        var engine = builder("mutable").transition(Step.A, Step.C).event("go").end().build();
        engine.create("mutable_1", new HashMap<>());
        engine.getDefinition().getTransitions().clear();
        assertThat(engine.fire("mutable_1", "go", Map.of()).isTransitioned()).isFalse();
    }

    @Test
    void sharedPersistenceAllowsOneEngineToOperateAnotherMachinesInstance() {
        var store = new InMemoryPersistence<Step, Map<String, Object>>();
        var first = builder("first").persistence(store).build();
        var second = builder("second").persistence(store)
                .transition(Step.A, Step.C).event("second-event").end().build();
        first.create("first_1", new HashMap<>());
        assertThat(second.fire("first_1", "second-event", Map.of()).isCompleted()).isTrue();
        assertThat(first.getInstance("first_1").getMachineId()).isEqualTo("first");
        assertThat(first.getInstance("first_1").getCurrentState()).isEqualTo(Step.C);
    }

    static final class SnapshotStore implements PersistenceProvider<Step, Map<String, Object>> {
        private volatile StateMachineInstance<Step, Map<String, Object>> stored;
        volatile CyclicBarrier barrier;
        final List<Boolean> savedWithOutputFrames = new CopyOnWriteArrayList<>();
        private static StateMachineInstance<Step, Map<String, Object>> copy(StateMachineInstance<Step, Map<String, Object>> s) {
            if (s == null) return null;
            var context = new HashMap<>(s.getContext());
            for (String key : List.of("outputFrames", "outputHistory")) {
                if (context.get(key) instanceof List<?> values) context.put(key, new ArrayList<>(values));
            }
            return StateMachineInstance.<Step, Map<String, Object>>builder()
                    .instanceId(s.getInstanceId()).machineId(s.getMachineId()).currentState(s.getCurrentState())
                    .context(context).status(s.getStatus()).createdAt(s.getCreatedAt())
                    .transitionHistory(new ArrayList<>(s.getTransitionHistory())).build();
        }
        public void save(StateMachineInstance<Step, Map<String, Object>> s) {
            Object frames = s.getContext().get("outputFrames");
            savedWithOutputFrames.add(frames instanceof List<?> values && !values.isEmpty());
            stored = copy(s);
        }
        public StateMachineInstance<Step, Map<String, Object>> load(String id) {
            var snapshot = copy(stored);
            var currentBarrier = barrier;
            if (currentBarrier != null) {
                try { currentBarrier.await(3, TimeUnit.SECONDS); }
                catch (Exception ex) { throw new IllegalStateException(ex); }
            }
            return snapshot;
        }
        public void delete(String id) { stored = null; }
        public boolean exists(String id) { return stored != null; }
        public List<StateMachineInstance<Step, Map<String, Object>>> findByMachineAndStatus(String id, InstanceStatus status) {
            return stored == null ? List.of() : List.of(copy(stored));
        }
    }

    @Test
    @Timeout(10)
    void concurrentSameInstanceEventsRepeatSideEffects() throws Exception {
        var store = new SnapshotStore();
        var count = new AtomicInteger();
        var engine = builder("concurrent").persistence(store)
                .transition(Step.A, Step.C).event("go").action(ActionDefinition.fixed("effect")).end()
                .actionHandler(handler((a, c) -> { count.incrementAndGet(); return ActionResult.success(); })).build();
        engine.create("concurrent_1", new HashMap<>());
        store.barrier = new CyclicBarrier(2);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var first = pool.submit(() -> engine.fire("concurrent_1", "go", Map.of()));
            var second = pool.submit(() -> engine.fire("concurrent_1", "go", Map.of()));
            assertThat(first.get(5, TimeUnit.SECONDS).isCompleted()).isTrue();
            assertThat(second.get(5, TimeUnit.SECONDS).isCompleted()).isTrue();
            assertThat(count.get()).isEqualTo(2);
        } finally { store.barrier = null; pool.shutdownNow(); }
    }

    @Test
    void outputFramesArePassedToPersistenceBeforeTheyAreConsumed() {
        var store = new SnapshotStore();
        var engine = StateMachineBuilder.<Step, Map<String, Object>>create("snapshot", Step.class)
                .state(Step.A).initial().end()
                .state(Step.C).finalState().onEntry(ActionDefinition.fixed("output")).end()
                .transition(Step.A, Step.C).event("go").end().persistence(store)
                .actionHandler(handler((a, c) -> ActionResult.success(List.of("output")))).build();
        engine.create("snapshot_1", new HashMap<>());
        var result = engine.fire("snapshot_1", "go", Map.of());
        assertThat(result.getOutputs()).containsExactly("output");
        assertThat(store.savedWithOutputFrames).contains(true);
    }

    @Test
    void buildAcceptsUndefinedTransitionTarget() {
        var engine = builder("invalid").transition(Step.A, Step.UNDEFINED).event("go").end().build();
        engine.create("invalid_1", new HashMap<>());
        assertThat(engine.fire("invalid_1", "go", Map.of()).getToState()).isEqualTo(Step.UNDEFINED);
    }

    @FSMDefinition(machineId = "malformed", stateEnum = Step.class)
    static class MalformedDefinition {
        @FSMState(value = "DOES_NOT_EXIST", type = StateType.INITIAL)
        void invalid() {}
    }

    @Test
    void malformedSpringDefinitionDoesNotFailApplicationStartup() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(FSMAutoConfiguration.class))
                .withBean("malformedDefinition", MalformedDefinition.class, MalformedDefinition::new)
                .run(context -> {
                    assertThat(context.getStartupFailure()).isNull();
                    assertThat(context.getBean(StateMachineRegistry.class).hasEngine("malformed")).isFalse();
                });
    }

    static class BaseDefinition {
        @FSMState(value = "A", type = StateType.INITIAL) void a() {}
    }
    @FSMDefinition(machineId = "inherited", stateEnum = Step.class)
    static class InheritedDefinition extends BaseDefinition {}

    @Test
    void inheritedStateMethodsAreNotScanned() {
        var scanner = new FSMAnnotationScanner();
        scanner.postProcessAfterInitialization(new InheritedDefinition(), "inherited");
        assertThat(scanner.getDefinition("inherited").getStates()).isEmpty();
    }

    @Test
    void handlersOfTheSameTypeSilentlyOverwriteEachOther() {
        var executor = new ActionExecutor<Map<String, Object>>();
        executor.registerHandler(handler((a, c) -> ActionResult.success(List.of("first"))));
        executor.registerHandler(handler((a, c) -> ActionResult.success(List.of("second"))));
        assertThat(executor.executeOne(ActionDefinition.fixed("first"), new HashMap<>()).getOutputs())
                .containsExactly("second");
    }

    @Test
    void autoTransitionIgnoresItsConfiguredEvent() {
        var auto = ConditionDefinition.builder().type(ConditionType.AUTO).build();
        var engine = builder("auto-event")
                .transition(Step.A, Step.C).event("must-be-sent").when(auto).end().build();
        assertThat(engine.create("auto-event_1", new HashMap<>()).getCurrentState()).isEqualTo(Step.C);
    }

    @Test
    void autoCycleOverflowsStack() {
        var auto = ConditionDefinition.builder().type(ConditionType.AUTO).build();
        var engine = builder("auto-cycle").transition(Step.A, Step.A).when(auto).end().build();
        assertThatThrownBy(() -> engine.create("auto-cycle_1", new HashMap<>()))
                .isInstanceOf(StackOverflowError.class);
    }

    @Test
    void actionFactoryIdsCollideWithinOneMillisecond() {
        var ids = new HashSet<String>();
        boolean duplicate = false;
        for (int i = 0; i < 20000; i++) {
            if (!ids.add(ActionDefinition.fixed("local").getActionId())) { duplicate = true; break; }
        }
        assertThat(duplicate).isTrue();
    }

    @Test
    void actionOnlyUpdatesDoNotNotifyContextCallback() {
        var calls = new AtomicInteger();
        var engine = StateMachineBuilder.<Step, Map<String, Object>>create("callback", Step.class)
                .state(Step.A).initial().onEntry(ActionDefinition.fixed("update")).end()
                .actionHandler(handler((a, c) -> ActionResult.successWithUpdates(Map.of("value", 1)))).build();
        engine.setContextUpdateCallback(c -> calls.incrementAndGet());
        engine.create("callback_1", new HashMap<>());
        assertThat(engine.getInstance("callback_1").getContext()).containsEntry("value", 1);
        assertThat(calls.get()).isZero();
    }

    @Test
    void immediateTimeoutDoesNotCheckDeadline() {
        var engine = StateMachineBuilder.<Step, Map<String, Object>>create("deadline", Step.class)
                .state(Step.A).initial().timeout(Duration.ofDays(30), Step.C).end()
                .state(Step.C).finalState().end().build();
        engine.create("deadline_1", new HashMap<>());
        assertThat(engine.handleTimeout("deadline_1").isCompleted()).isTrue();
    }
}
