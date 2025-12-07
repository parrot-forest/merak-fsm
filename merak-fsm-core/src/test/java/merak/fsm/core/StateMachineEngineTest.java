package merak.fsm.core;

import merak.fsm.action.ActionExecutor;
import merak.fsm.action.ActionResult;
import merak.fsm.condition.AlwaysTrueEvaluator;
import merak.fsm.condition.RuleConditionEvaluator;
import merak.fsm.definition.*;
import merak.fsm.persistence.InMemoryPersistence;
import merak.fsm.router.RouteResult;
import merak.fsm.router.TransitionRouter;
import merak.fsm.spi.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * @author zshuo336@gmail.com
 *
 * Comprehensive unit tests for StateMachineEngine
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("StateMachineEngine Tests")
@org.mockito.junit.jupiter.MockitoSettings(strictness = org.mockito.quality.Strictness.LENIENT)
class StateMachineEngineTest {

    enum TestState {
        INITIAL, STEP_1, STEP_2, APPROVED, REJECTED, COMPLETED, ERROR
    }

    private StateMachineDefinition<TestState> definition;
    private TransitionRouter<TestState, Map<String, Object>> router;
    private ActionExecutor<Map<String, Object>> actionExecutor;
    private InMemoryPersistence<TestState, Map<String, Object>> persistence;
    private StateMachineEngine<TestState, Map<String, Object>> engine;

    @Mock
    private ActionHandler<Map<String, Object>> mockActionHandler;

    @BeforeEach
    void setUp() {
        // Create definition
        List<StateDefinition<TestState>> states = List.of(
                StateDefinition.<TestState>builder()
                        .state(TestState.INITIAL)
                        .type(StateType.INITIAL)
                        .entryActions(List.of(ActionDefinition.fixed("@entry.initial")))
                        .build(),
                StateDefinition.<TestState>builder()
                        .state(TestState.STEP_1)
                        .type(StateType.NORMAL)
                        .entryActions(List.of(ActionDefinition.fixed("@entry.step1")))
                        .exitActions(List.of(ActionDefinition.fixed("@exit.step1")))
                        .duringActions(List.of(ActionDefinition.fixed("@during.step1")))
                        .timeout(Duration.ofSeconds(30))
                        .timeoutTarget(TestState.ERROR)
                        .build(),
                StateDefinition.<TestState>builder()
                        .state(TestState.STEP_2)
                        .type(StateType.NORMAL)
                        .build(),
                StateDefinition.<TestState>builder()
                        .state(TestState.APPROVED)
                        .type(StateType.NORMAL)
                        .build(),
                StateDefinition.<TestState>builder()
                        .state(TestState.REJECTED)
                        .type(StateType.NORMAL)
                        .build(),
                StateDefinition.<TestState>builder()
                        .state(TestState.COMPLETED)
                        .type(StateType.FINAL)
                        .entryActions(List.of(ActionDefinition.fixed("@entry.completed")))
                        .build(),
                StateDefinition.<TestState>builder()
                        .state(TestState.ERROR)
                        .type(StateType.FINAL)
                        .build()
        );

        List<TransitionDefinition<TestState>> transitions = List.of(
                TransitionDefinition.<TestState>builder()
                        .transitionId("init_to_step1")
                        .source(TestState.INITIAL)
                        .target(TestState.STEP_1)
                        .event("start")
                        .condition(ConditionDefinition.always())
                        .actions(List.of(ActionDefinition.fixed("@trans.init_to_step1")))
                        .build(),
                TransitionDefinition.<TestState>builder()
                        .transitionId("step1_to_step2")
                        .source(TestState.STEP_1)
                        .target(TestState.STEP_2)
                        .event("next")
                        .condition(ConditionDefinition.always())
                        .build(),
                TransitionDefinition.<TestState>builder()
                        .transitionId("step2_to_approved")
                        .source(TestState.STEP_2)
                        .target(TestState.APPROVED)
                        .condition(ConditionDefinition.rule("decision == 'approve'"))
                        .build(),
                TransitionDefinition.<TestState>builder()
                        .transitionId("step2_to_rejected")
                        .source(TestState.STEP_2)
                        .target(TestState.REJECTED)
                        .condition(ConditionDefinition.rule("decision == 'reject'"))
                        .build(),
                TransitionDefinition.<TestState>builder()
                        .transitionId("approved_to_completed")
                        .source(TestState.APPROVED)
                        .target(TestState.COMPLETED)
                        .event("finish")
                        .condition(ConditionDefinition.always())
                        .build()
        );

        definition = StateMachineDefinition.<TestState>builder()
                .machineId("test_machine")
                .name("Test Machine")
                .stateClass(TestState.class)
                .initialState(TestState.INITIAL)
                .states(states)
                .transitions(transitions)
                .build();

        // Create router with evaluators
        router = new TransitionRouter<>(definition);
        router.registerEvaluator(new AlwaysTrueEvaluator<>());
        router.registerEvaluator(new RuleConditionEvaluator<>());

        // Create action executor with mock handler
        actionExecutor = new ActionExecutor<>();
        when(mockActionHandler.supportedType()).thenReturn(ActionType.FIXED);
        when(mockActionHandler.execute(any(), any())).thenReturn(ActionResult.success(List.of("action_output")));
        actionExecutor.registerHandler(mockActionHandler);

        // Create persistence
        persistence = new InMemoryPersistence<>();

        // Create engine
        engine = new StateMachineEngine<>(definition, router, actionExecutor, persistence);
    }

    @Nested
    @DisplayName("Create Tests")
    class CreateTests {

        @Test
        @DisplayName("Should create instance from initial state")
        void shouldCreateInstanceFromInitialState() {
            Map<String, Object> context = new HashMap<>();
            context.put("sequenceId", 123L);

            StateMachineInstance<TestState, Map<String, Object>> instance =
                    engine.create("test_1", context);

            assertThat(instance).isNotNull();
            assertThat(instance.getInstanceId()).isEqualTo("test_1");
            assertThat(instance.getMachineId()).isEqualTo("test_machine");
            assertThat(instance.getCurrentState()).isEqualTo(TestState.INITIAL);
            assertThat(instance.getStatus()).isEqualTo(InstanceStatus.RUNNING);
            assertThat(instance.getCreatedAt()).isNotNull();
            assertThat(instance.getSkippedStates()).isEmpty();
        }

        @Test
        @DisplayName("Should persist instance on creation")
        void shouldPersistInstanceOnCreation() {
            engine.create("test_1", new HashMap<>());

            assertThat(persistence.exists("test_1")).isTrue();
        }

        @Test
        @DisplayName("Should execute entry actions on creation")
        void shouldExecuteEntryActionsOnCreation() {
            engine.create("test_1", new HashMap<>());

            verify(mockActionHandler, atLeastOnce()).execute(any(), any());
        }
    }

    @Nested
    @DisplayName("CreateFrom Tests")
    class CreateFromTests {

        @Test
        @DisplayName("Should create instance from specific state")
        void shouldCreateInstanceFromSpecificState() {
            StateMachineInstance<TestState, Map<String, Object>> instance =
                    engine.createFrom("test_1", TestState.STEP_2, new HashMap<>());

            assertThat(instance.getCurrentState()).isEqualTo(TestState.STEP_2);
            assertThat(instance.getSkippedStates()).contains(TestState.INITIAL);
        }

        @Test
        @DisplayName("Should throw exception for invalid start state")
        void shouldThrowExceptionForInvalidStartState() {
            assertThatThrownBy(() -> engine.createFrom("test_1", null, new HashMap<>()))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("Should execute entry actions of start state")
        void shouldExecuteEntryActionsOfStartState() {
            engine.createFrom("test_1", TestState.STEP_1, new HashMap<>());

            verify(mockActionHandler, atLeastOnce()).execute(
                    argThat(action -> action.getHandlerRef().equals("@entry.step1")), any());
        }
    }

    @Nested
    @DisplayName("Restore Tests")
    class RestoreTests {

        @Test
        @DisplayName("Should restore existing instance")
        void shouldRestoreExistingInstance() {
            engine.create("test_1", new HashMap<>());

            StateMachineInstance<TestState, Map<String, Object>> restored = engine.restore("test_1");

            assertThat(restored).isNotNull();
            assertThat(restored.getInstanceId()).isEqualTo("test_1");
        }

        @Test
        @DisplayName("Should return null for non-existent instance")
        void shouldReturnNullForNonExistentInstance() {
            StateMachineInstance<TestState, Map<String, Object>> restored = engine.restore("non_existent");

            assertThat(restored).isNull();
        }

        @Test
        @DisplayName("Should resume paused instance")
        void shouldResumePausedInstance() {
            StateMachineInstance<TestState, Map<String, Object>> instance = engine.create("test_1", new HashMap<>());
            instance.setStatus(InstanceStatus.PAUSED);
            instance.setPausedAt(Instant.now());
            persistence.save(instance);

            StateMachineInstance<TestState, Map<String, Object>> restored = engine.restore("test_1");

            assertThat(restored.getStatus()).isEqualTo(InstanceStatus.RUNNING);
            assertThat(restored.getResumedAt()).isNotNull();
        }
    }

    @Nested
    @DisplayName("Fire Event Tests")
    class FireEventTests {

        @Test
        @DisplayName("Should transition on matching event")
        void shouldTransitionOnMatchingEvent() {
            engine.create("test_1", new HashMap<>());

            TransitionResult<TestState> result = engine.fire("test_1", "start", new HashMap<>());

            assertThat(result.isTransitioned()).isTrue();
            assertThat(result.getFromState()).isEqualTo(TestState.INITIAL);
            assertThat(result.getToState()).isEqualTo(TestState.STEP_1);
            assertThat(result.getTransitionId()).isEqualTo("init_to_step1");
        }

        @Test
        @DisplayName("Should return error for non-existent instance")
        void shouldReturnErrorForNonExistentInstance() {
            TransitionResult<TestState> result = engine.fire("non_existent", "start", new HashMap<>());

            assertThat(result.isTransitioned()).isFalse();
            assertThat(result.getErrorMessage()).contains("Instance not found");
        }

        @Test
        @DisplayName("Should return error for non-running instance")
        void shouldReturnErrorForNonRunningInstance() {
            StateMachineInstance<TestState, Map<String, Object>> instance = engine.create("test_1", new HashMap<>());
            instance.setStatus(InstanceStatus.COMPLETED);
            persistence.save(instance);

            TransitionResult<TestState> result = engine.fire("test_1", "start", new HashMap<>());

            assertThat(result.isTransitioned()).isFalse();
            assertThat(result.getErrorMessage()).contains("not running");
        }

        @Test
        @DisplayName("Should stay in state when event doesn't match")
        void shouldStayInStateWhenEventDoesntMatch() {
            engine.create("test_1", new HashMap<>());

            TransitionResult<TestState> result = engine.fire("test_1", "unknown_event", new HashMap<>());

            assertThat(result.isTransitioned()).isFalse();
            assertThat(result.getFromState()).isEqualTo(TestState.INITIAL);
            assertThat(result.getToState()).isEqualTo(TestState.INITIAL);
        }

        @Test
        @DisplayName("Should execute during actions when staying in state")
        void shouldExecuteDuringActionsWhenStayingInState() {
            engine.create("test_1", new HashMap<>());
            engine.fire("test_1", "start", new HashMap<>()); // Move to STEP_1

            reset(mockActionHandler);
            when(mockActionHandler.supportedType()).thenReturn(ActionType.FIXED);
            when(mockActionHandler.execute(any(), any())).thenReturn(ActionResult.success());

            engine.fire("test_1", "unknown", new HashMap<>()); // Stay in STEP_1

            verify(mockActionHandler).execute(
                    argThat(action -> action.getHandlerRef().equals("@during.step1")), any());
        }

        @Test
        @DisplayName("Should update lastInputAt on fire")
        void shouldUpdateLastInputAtOnFire() {
            engine.create("test_1", new HashMap<>());
            Instant before = Instant.now();

            engine.fire("test_1", "start", new HashMap<>());

            StateMachineInstance<TestState, Map<String, Object>> instance = persistence.load("test_1");
            assertThat(instance.getLastInputAt()).isAfterOrEqualTo(before);
        }

        @Test
        @DisplayName("Should update context with input")
        void shouldUpdateContextWithInput() {
            Map<String, Object> initialContext = new HashMap<>();
            initialContext.put("existing", "value");
            engine.create("test_1", initialContext);

            Map<String, Object> input = new HashMap<>();
            input.put("newKey", "newValue");
            engine.fire("test_1", "start", input);

            StateMachineInstance<TestState, Map<String, Object>> instance = persistence.load("test_1");
            assertThat(instance.getContext()).containsEntry("existing", "value");
            assertThat(instance.getContext()).containsEntry("newKey", "newValue");
        }
    }

    @Nested
    @DisplayName("Evaluate Tests")
    class EvaluateTests {

        @Test
        @DisplayName("Should auto-transition based on condition")
        void shouldAutoTransitionBasedOnCondition() {
            engine.createFrom("test_1", TestState.STEP_2, new HashMap<>());

            Map<String, Object> input = new HashMap<>();
            input.put("decision", "approve");
            TransitionResult<TestState> result = engine.evaluate("test_1", input);

            assertThat(result.isTransitioned()).isTrue();
            assertThat(result.getToState()).isEqualTo(TestState.APPROVED);
        }

        @Test
        @DisplayName("Should stay in state when condition doesn't match")
        void shouldStayInStateWhenConditionDoesntMatch() {
            engine.createFrom("test_1", TestState.STEP_2, new HashMap<>());

            Map<String, Object> input = new HashMap<>();
            input.put("decision", "unknown");
            TransitionResult<TestState> result = engine.evaluate("test_1", input);

            assertThat(result.isTransitioned()).isFalse();
            assertThat(result.getFromState()).isEqualTo(TestState.STEP_2);
        }

        @Test
        @DisplayName("Should execute during actions before evaluating")
        void shouldExecuteDuringActionsBeforeEvaluating() {
            engine.createFrom("test_1", TestState.STEP_1, new HashMap<>());

            reset(mockActionHandler);
            when(mockActionHandler.supportedType()).thenReturn(ActionType.FIXED);
            when(mockActionHandler.execute(any(), any())).thenReturn(ActionResult.success(List.of("during_output")));

            Map<String, Object> input = new HashMap<>();
            engine.evaluate("test_1", input);

            verify(mockActionHandler).execute(
                    argThat(action -> action.getHandlerRef().equals("@during.step1")), any());
        }
    }

    @Nested
    @DisplayName("HandleTimeout Tests")
    class HandleTimeoutTests {

        @Test
        @DisplayName("Should transition on timeout when configured")
        void shouldTransitionOnTimeoutWhenConfigured() {
            engine.createFrom("test_1", TestState.STEP_1, new HashMap<>());

            TransitionResult<TestState> result = engine.handleTimeout("test_1");

            assertThat(result.isTransitioned()).isTrue();
            assertThat(result.getToState()).isEqualTo(TestState.ERROR);
        }

        @Test
        @DisplayName("Should stay in state when no timeout configured")
        void shouldStayInStateWhenNoTimeoutConfigured() {
            engine.createFrom("test_1", TestState.STEP_2, new HashMap<>());

            TransitionResult<TestState> result = engine.handleTimeout("test_1");

            assertThat(result.isTransitioned()).isFalse();
        }

        @Test
        @DisplayName("Should return error for non-existent instance")
        void shouldReturnErrorForNonExistentInstance() {
            TransitionResult<TestState> result = engine.handleTimeout("non_existent");

            assertThat(result.isTransitioned()).isFalse();
            assertThat(result.getErrorMessage()).contains("not found or not running");
        }
    }

    @Nested
    @DisplayName("JumpTo Tests")
    class JumpToTests {

        @Test
        @DisplayName("Should jump to target state")
        void shouldJumpToTargetState() {
            engine.create("test_1", new HashMap<>());

            StateMachineInstance<TestState, Map<String, Object>> result =
                    engine.jumpTo("test_1", TestState.APPROVED, "Manual approval");

            assertThat(result.getCurrentState()).isEqualTo(TestState.APPROVED);
            assertThat(result.getPreviousState()).isEqualTo(TestState.INITIAL);
        }

        @Test
        @DisplayName("Should execute exit and entry actions on jump")
        void shouldExecuteExitAndEntryActionsOnJump() {
            engine.createFrom("test_1", TestState.STEP_1, new HashMap<>());
            reset(mockActionHandler);
            when(mockActionHandler.supportedType()).thenReturn(ActionType.FIXED);
            when(mockActionHandler.execute(any(), any())).thenReturn(ActionResult.success());

            engine.jumpTo("test_1", TestState.COMPLETED, "Force complete");

            verify(mockActionHandler).execute(
                    argThat(action -> action.getHandlerRef().equals("@exit.step1")), any());
            verify(mockActionHandler).execute(
                    argThat(action -> action.getHandlerRef().equals("@entry.completed")), any());
        }

        @Test
        @DisplayName("Should mark as completed when jumping to final state")
        void shouldMarkAsCompletedWhenJumpingToFinalState() {
            engine.create("test_1", new HashMap<>());

            StateMachineInstance<TestState, Map<String, Object>> result =
                    engine.jumpTo("test_1", TestState.COMPLETED, "Force complete");

            assertThat(result.getStatus()).isEqualTo(InstanceStatus.COMPLETED);
        }

        @Test
        @DisplayName("Should add transition record on jump")
        void shouldAddTransitionRecordOnJump() {
            engine.create("test_1", new HashMap<>());

            engine.jumpTo("test_1", TestState.APPROVED, "Manual approval");

            StateMachineInstance<TestState, Map<String, Object>> instance = persistence.load("test_1");
            assertThat(instance.getTransitionHistory()).hasSize(1);
            assertThat(instance.getTransitionHistory().get(0).getTransitionId()).isEqualTo("MANUAL_JUMP");
        }

        @Test
        @DisplayName("Should throw exception for non-existent instance")
        void shouldThrowExceptionForNonExistentInstance() {
            assertThatThrownBy(() -> engine.jumpTo("non_existent", TestState.APPROVED, "reason"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Instance not found");
        }
    }

    @Nested
    @DisplayName("Pause Tests")
    class PauseTests {

        @Test
        @DisplayName("Should pause running instance")
        void shouldPauseRunningInstance() {
            engine.create("test_1", new HashMap<>());

            engine.pause("test_1");

            StateMachineInstance<TestState, Map<String, Object>> instance = persistence.load("test_1");
            assertThat(instance.getStatus()).isEqualTo(InstanceStatus.PAUSED);
            assertThat(instance.getPausedAt()).isNotNull();
        }

        @Test
        @DisplayName("Should not pause non-running instance")
        void shouldNotPauseNonRunningInstance() {
            StateMachineInstance<TestState, Map<String, Object>> instance = engine.create("test_1", new HashMap<>());
            instance.setStatus(InstanceStatus.COMPLETED);
            persistence.save(instance);

            engine.pause("test_1");

            StateMachineInstance<TestState, Map<String, Object>> loaded = persistence.load("test_1");
            assertThat(loaded.getStatus()).isEqualTo(InstanceStatus.COMPLETED);
        }

        @Test
        @DisplayName("Should handle pausing non-existent instance")
        void shouldHandlePausingNonExistentInstance() {
            assertThatNoException().isThrownBy(() -> engine.pause("non_existent"));
        }
    }

    @Nested
    @DisplayName("Cancel Tests")
    class CancelTests {

        @Test
        @DisplayName("Should cancel instance")
        void shouldCancelInstance() {
            engine.create("test_1", new HashMap<>());

            engine.cancel("test_1");

            StateMachineInstance<TestState, Map<String, Object>> instance = persistence.load("test_1");
            assertThat(instance.getStatus()).isEqualTo(InstanceStatus.CANCELLED);
        }

        @Test
        @DisplayName("Should handle cancelling non-existent instance")
        void shouldHandleCancellingNonExistentInstance() {
            assertThatNoException().isThrownBy(() -> engine.cancel("non_existent"));
        }
    }

    @Nested
    @DisplayName("HasRunningInstance Tests")
    class HasRunningInstanceTests {

        @Test
        @DisplayName("Should return true for running instance")
        void shouldReturnTrueForRunningInstance() {
            engine.create("test_1", new HashMap<>());

            assertThat(engine.hasRunningInstance("test_1")).isTrue();
        }

        @Test
        @DisplayName("Should return false for completed instance")
        void shouldReturnFalseForCompletedInstance() {
            StateMachineInstance<TestState, Map<String, Object>> instance = engine.create("test_1", new HashMap<>());
            instance.setStatus(InstanceStatus.COMPLETED);
            persistence.save(instance);

            assertThat(engine.hasRunningInstance("test_1")).isFalse();
        }

        @Test
        @DisplayName("Should return false for non-existent instance")
        void shouldReturnFalseForNonExistentInstance() {
            assertThat(engine.hasRunningInstance("non_existent")).isFalse();
        }
    }

    @Nested
    @DisplayName("Transition Flow Tests")
    class TransitionFlowTests {

        @Test
        @DisplayName("Should complete full flow from initial to final state")
        void shouldCompleteFullFlowFromInitialToFinalState() {
            // Create and start
            engine.create("test_1", new HashMap<>());

            // INITIAL -> STEP_1
            TransitionResult<TestState> r1 = engine.fire("test_1", "start", new HashMap<>());
            assertThat(r1.isTransitioned()).isTrue();
            assertThat(r1.getToState()).isEqualTo(TestState.STEP_1);

            // STEP_1 -> STEP_2
            TransitionResult<TestState> r2 = engine.fire("test_1", "next", new HashMap<>());
            assertThat(r2.isTransitioned()).isTrue();
            assertThat(r2.getToState()).isEqualTo(TestState.STEP_2);

            // STEP_2 -> APPROVED (auto-transition)
            Map<String, Object> input = new HashMap<>();
            input.put("decision", "approve");
            TransitionResult<TestState> r3 = engine.evaluate("test_1", input);
            assertThat(r3.isTransitioned()).isTrue();
            assertThat(r3.getToState()).isEqualTo(TestState.APPROVED);

            // APPROVED -> COMPLETED
            TransitionResult<TestState> r4 = engine.fire("test_1", "finish", new HashMap<>());
            assertThat(r4.isTransitioned()).isTrue();
            assertThat(r4.isCompleted()).isTrue();
            assertThat(r4.getToState()).isEqualTo(TestState.COMPLETED);

            // Verify final state
            StateMachineInstance<TestState, Map<String, Object>> instance = persistence.load("test_1");
            assertThat(instance.getStatus()).isEqualTo(InstanceStatus.COMPLETED);
            assertThat(instance.getTransitionHistory()).hasSize(4);
        }

        @Test
        @DisplayName("Should track transition history correctly")
        void shouldTrackTransitionHistoryCorrectly() {
            engine.create("test_1", new HashMap<>());
            engine.fire("test_1", "start", new HashMap<>());
            engine.fire("test_1", "next", new HashMap<>());

            StateMachineInstance<TestState, Map<String, Object>> instance = persistence.load("test_1");
            assertThat(instance.getTransitionHistory()).hasSize(2);
            assertThat(instance.getTransitionHistory().get(0).getFromState()).isEqualTo(TestState.INITIAL);
            assertThat(instance.getTransitionHistory().get(0).getToState()).isEqualTo(TestState.STEP_1);
            assertThat(instance.getTransitionHistory().get(1).getFromState()).isEqualTo(TestState.STEP_1);
            assertThat(instance.getTransitionHistory().get(1).getToState()).isEqualTo(TestState.STEP_2);
        }
    }

    @Nested
    @DisplayName("Context Update Callback Tests")
    class ContextUpdateCallbackTests {

        @Test
        @DisplayName("Should call callback on context update")
        void shouldCallCallbackOnContextUpdate() {
            AtomicInteger callCount = new AtomicInteger(0);
            engine.setContextUpdateCallback(ctx -> callCount.incrementAndGet());

            Map<String, Object> context = new HashMap<>();
            context.put("initial", "value");
            engine.create("test_1", context);

            Map<String, Object> input = new HashMap<>();
            input.put("new", "data");
            engine.fire("test_1", "start", input);

            assertThat(callCount.get()).isGreaterThan(0);
        }
    }

    @Nested
    @DisplayName("GetDefinition Tests")
    class GetDefinitionTests {

        @Test
        @DisplayName("Should return definition")
        void shouldReturnDefinition() {
            StateMachineDefinition<TestState> def = engine.getDefinition();

            assertThat(def).isSameAs(definition);
            assertThat(def.getMachineId()).isEqualTo("test_machine");
        }
    }

    @Nested
    @DisplayName("ActionResult Context Integration Tests")
    class ActionResultContextIntegrationTests {

        @Test
        @DisplayName("Should apply ActionResult outputs to context outputFrames on create")
        void shouldApplyOutputsToContextOnCreate() {
            reset(mockActionHandler);
            when(mockActionHandler.supportedType()).thenReturn(ActionType.FIXED);
            when(mockActionHandler.execute(any(), any())).thenReturn(
                    ActionResult.builder()
                            .success(true)
                            .outputs(List.of("Sequence ready.", "Provide input."))
                            .build()
            );

            Map<String, Object> context = new HashMap<>();
            context.put("outputFrames", new ArrayList<String>());
            StateMachineInstance<TestState, Map<String, Object>> instance = engine.create("test_outputs", context);

            @SuppressWarnings("unchecked")
            List<String> outputFrames = (List<String>) instance.getContext().get("outputFrames");
            assertThat(outputFrames).isNotNull();
            assertThat(outputFrames).contains("Sequence ready.", "Provide input.");
        }

        @Test
        @DisplayName("Should apply ActionResult contextUpdates to context on create")
        void shouldApplyContextUpdatesToContextOnCreate() {
            reset(mockActionHandler);
            when(mockActionHandler.supportedType()).thenReturn(ActionType.FIXED);
            Map<String, Object> updates = new HashMap<>();
            updates.put("stepsPhase", "OPENING");
            updates.put("startTime", 12345L);
            when(mockActionHandler.execute(any(), any())).thenReturn(
                    ActionResult.builder()
                            .success(true)
                            .outputs(List.of())
                            .contextUpdates(updates)
                            .build()
            );

            Map<String, Object> context = new HashMap<>();
            context.put("sequenceId", 123L);
            StateMachineInstance<TestState, Map<String, Object>> instance = engine.create("test_updates", context);

            assertThat(instance.getContext()).containsEntry("stepsPhase", "OPENING");
            assertThat(instance.getContext()).containsEntry("startTime", 12345L);
            assertThat(instance.getContext()).containsEntry("sequenceId", 123L);
        }

        @Test
        @DisplayName("Should apply ActionResult outputs to context outputFrames on jumpTo")
        void shouldApplyOutputsToContextOnJumpTo() {
            // Create instance first
            Map<String, Object> context = new HashMap<>();
            context.put("outputFrames", new ArrayList<String>());
            engine.create("test_jump_outputs", context);

            // Setup mock for entry action of target state
            reset(mockActionHandler);
            when(mockActionHandler.supportedType()).thenReturn(ActionType.FIXED);
            when(mockActionHandler.execute(any(), any())).thenReturn(
                    ActionResult.builder()
                            .success(true)
                            .outputs(List.of("Jumped to new state!", "Please continue..."))
                            .build()
            );

            // Jump to STEP_1 which has entry actions
            StateMachineInstance<TestState, Map<String, Object>> instance =
                    engine.jumpTo("test_jump_outputs", TestState.STEP_1, "Test jump");

            @SuppressWarnings("unchecked")
            List<String> outputFrames = (List<String>) instance.getContext().get("outputFrames");
            assertThat(outputFrames).isNotNull();
            assertThat(outputFrames).contains("Jumped to new state!", "Please continue...");
        }

        @Test
        @DisplayName("Should apply ActionResult outputs on transition")
        void shouldApplyOutputsOnTransition() {
            // Setup mock to return outputs
            reset(mockActionHandler);
            when(mockActionHandler.supportedType()).thenReturn(ActionType.FIXED);
            when(mockActionHandler.execute(any(), any())).thenReturn(
                    ActionResult.builder()
                            .success(true)
                            .outputs(List.of("Transition output", "Entry output"))
                            .build()
            );

            Map<String, Object> context = new HashMap<>();
            context.put("outputFrames", new ArrayList<String>());
            engine.create("test_trans_outputs", context);

            // Fire event to trigger transition
            TransitionResult<TestState> result = engine.fire("test_trans_outputs", "start", new HashMap<>());

            assertThat(result.isTransitioned()).isTrue();
            assertThat(result.getOutputs()).isNotEmpty();

            // Check outputs in context
            StateMachineInstance<TestState, Map<String, Object>> instance = persistence.load("test_trans_outputs");
            @SuppressWarnings("unchecked")
            List<String> outputFrames = (List<String>) instance.getContext().get("outputFrames");
            assertThat(outputFrames).isEmpty();
        }

        @Test
        @DisplayName("Should apply ActionResult outputs on evaluate with during actions")
        void shouldApplyOutputsOnEvaluateWithDuringActions() {
            // Create and move to STEP_1 which has during actions
            Map<String, Object> context = new HashMap<>();
            context.put("outputFrames", new ArrayList<String>());
            engine.create("test_during_outputs", context);
            engine.fire("test_during_outputs", "start", new HashMap<>());

            // Setup mock for during action output
            reset(mockActionHandler);
            when(mockActionHandler.supportedType()).thenReturn(ActionType.FIXED);
            when(mockActionHandler.execute(any(), any())).thenReturn(
                    ActionResult.builder()
                            .success(true)
                            .outputs(List.of("During action output"))
                            .contextUpdates(Map.of("processed", true))
                            .build()
            );

            // Evaluate - this triggers during actions
            var result = engine.evaluate("test_during_outputs", new HashMap<>());

            // Check outputs in context
            StateMachineInstance<TestState, Map<String, Object>> instance = persistence.load("test_during_outputs");
            @SuppressWarnings("unchecked")
            List<String> outputFrames = (List<String>) instance.getContext().get("outputFrames");
            assertThat(result.getOutputs()).contains("During action output");
            assertThat(outputFrames).isEmpty();
            assertThat(instance.getContext()).containsEntry("processed", true);
        }

        @Test
        @DisplayName("Should accumulate outputs across multiple actions")
        void shouldAccumulateOutputsAcrossMultipleActions() {
            // Setup mock to return different outputs for each call
            reset(mockActionHandler);
            when(mockActionHandler.supportedType()).thenReturn(ActionType.FIXED);
            when(mockActionHandler.execute(any(), any()))
                    .thenReturn(ActionResult.builder().success(true).outputs(List.of("Output 1")).build())
                    .thenReturn(ActionResult.builder().success(true).outputs(List.of("Output 2")).build())
                    .thenReturn(ActionResult.builder().success(true).outputs(List.of("Output 3")).build());

            Map<String, Object> context = new HashMap<>();
            context.put("outputFrames", new ArrayList<String>());
            engine.create("test_accumulate", context);
            var result = engine.fire("test_accumulate", "start", new HashMap<>());

            StateMachineInstance<TestState, Map<String, Object>> instance = persistence.load("test_accumulate");
            @SuppressWarnings("unchecked")
            List<String> outputFrames = (List<String>) instance.getContext().get("outputFrames");

            // Public results carry outputs; transient frames are consumed.
            assertThat(result.getOutputs()).contains("Output 1", "Output 2");
            assertThat(outputFrames).isEmpty();
        }

        @Test
        @DisplayName("Should handle null outputFrames in context gracefully")
        void shouldHandleNullOutputFramesGracefully() {
            reset(mockActionHandler);
            when(mockActionHandler.supportedType()).thenReturn(ActionType.FIXED);
            when(mockActionHandler.execute(any(), any())).thenReturn(
                    ActionResult.builder()
                            .success(true)
                            .outputs(List.of("New output"))
                            .build()
            );

            // Context without outputFrames
            Map<String, Object> context = new HashMap<>();
            StateMachineInstance<TestState, Map<String, Object>> instance = engine.create("test_null_frames", context);

            // Should create outputFrames list and add outputs
            @SuppressWarnings("unchecked")
            List<String> outputFrames = (List<String>) instance.getContext().get("outputFrames");
            assertThat(outputFrames).isNotNull();
            assertThat(outputFrames).contains("New output");
        }
    }
}
