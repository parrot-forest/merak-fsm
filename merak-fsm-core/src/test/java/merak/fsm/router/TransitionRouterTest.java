package merak.fsm.router;

import merak.fsm.condition.AlwaysTrueEvaluator;
import merak.fsm.condition.RuleConditionEvaluator;
import merak.fsm.definition.*;
import merak.fsm.spi.ConditionEvaluator;
import merak.fsm.spi.ConditionResult;
import merak.fsm.spi.ConditionType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.*;

/**
 * @author zshuo336@gmail.com
 *
 * Comprehensive unit tests for TransitionRouter
 */
@DisplayName("TransitionRouter Tests")
class TransitionRouterTest {

    enum TestState {
        INITIAL, PROCESSING, APPROVED, REJECTED, COMPLETED
    }

    private StateMachineDefinition<TestState> definition;
    private TransitionRouter<TestState, Map<String, Object>> router;

    @BeforeEach
    void setUp() {
        List<StateDefinition<TestState>> states = List.of(
                StateDefinition.<TestState>builder().state(TestState.INITIAL).type(StateType.INITIAL).build(),
                StateDefinition.<TestState>builder().state(TestState.PROCESSING).type(StateType.NORMAL).build(),
                StateDefinition.<TestState>builder().state(TestState.APPROVED).type(StateType.NORMAL).build(),
                StateDefinition.<TestState>builder().state(TestState.REJECTED).type(StateType.NORMAL).build(),
                StateDefinition.<TestState>builder().state(TestState.COMPLETED).type(StateType.FINAL).build()
        );

        List<TransitionDefinition<TestState>> transitions = new ArrayList<>();
        transitions.add(TransitionDefinition.<TestState>builder()
                .transitionId("init_to_processing")
                .source(TestState.INITIAL)
                .target(TestState.PROCESSING)
                .event("start")
                .condition(ConditionDefinition.always())
                .build());
        transitions.add(TransitionDefinition.<TestState>builder()
                .transitionId("processing_to_approved")
                .source(TestState.PROCESSING)
                .target(TestState.APPROVED)
                .event("review")
                .condition(ConditionDefinition.rule("score > 80"))
                .priority(10)
                .build());
        transitions.add(TransitionDefinition.<TestState>builder()
                .transitionId("processing_to_rejected")
                .source(TestState.PROCESSING)
                .target(TestState.REJECTED)
                .event("review")
                .condition(ConditionDefinition.rule("score <= 80"))
                .priority(5)
                .build());
        transitions.add(TransitionDefinition.<TestState>builder()
                .transitionId("auto_approve")
                .source(TestState.PROCESSING)
                .target(TestState.APPROVED)
                .condition(ConditionDefinition.rule("autoApprove == 'true'"))
                .build());
        transitions.add(TransitionDefinition.<TestState>builder()
                .transitionId("approved_to_completed")
                .source(TestState.APPROVED)
                .target(TestState.COMPLETED)
                .condition(ConditionDefinition.always())
                .build());

        definition = StateMachineDefinition.<TestState>builder()
                .machineId("test_machine")
                .stateClass(TestState.class)
                .initialState(TestState.INITIAL)
                .states(states)
                .transitions(transitions)
                .build();

        router = new TransitionRouter<>(definition);
        router.registerEvaluator(new AlwaysTrueEvaluator<>());
        router.registerEvaluator(new RuleConditionEvaluator<>());
    }

    @Nested
    @DisplayName("RegisterEvaluator Tests")
    class RegisterEvaluatorTests {

        @Test
        @DisplayName("Should register evaluator successfully")
        void shouldRegisterEvaluatorSuccessfully() {
            TransitionRouter<TestState, Map<String, Object>> newRouter = new TransitionRouter<>(definition);
            AlwaysTrueEvaluator<Map<String, Object>> evaluator = new AlwaysTrueEvaluator<>();

            assertThatNoException().isThrownBy(() -> newRouter.registerEvaluator(evaluator));
        }

        @Test
        @DisplayName("Should override existing evaluator of same type")
        void shouldOverrideExistingEvaluatorOfSameType() {
            TransitionRouter<TestState, Map<String, Object>> newRouter = new TransitionRouter<>(definition);
            newRouter.registerEvaluator(new AlwaysTrueEvaluator<>());
            newRouter.registerEvaluator(new AlwaysTrueEvaluator<>());

            // Should not throw - just registers
            RouteResult<TestState> result = newRouter.route(TestState.INITIAL, "start", Map.of());
            assertThat(result.isMatched()).isTrue();
        }
    }

    @Nested
    @DisplayName("Route By Event Tests")
    class RouteByEventTests {

        @Test
        @DisplayName("Should route when event and condition match")
        void shouldRouteWhenEventAndConditionMatch() {
            RouteResult<TestState> result = router.route(TestState.INITIAL, "start", Map.of());

            assertThat(result.isMatched()).isTrue();
            assertThat(result.getTargetState()).isEqualTo(TestState.PROCESSING);
            assertThat(result.getTransition().getTransitionId()).isEqualTo("init_to_processing");
        }

        @Test
        @DisplayName("Should not route when event doesn't match")
        void shouldNotRouteWhenEventDoesntMatch() {
            RouteResult<TestState> result = router.route(TestState.INITIAL, "unknown_event", Map.of());

            assertThat(result.isMatched()).isFalse();
            assertThat(result.getTargetState()).isNull();
        }

        @Test
        @DisplayName("Should not route when condition doesn't match")
        void shouldNotRouteWhenConditionDoesntMatch() {
            // For "review" event with score <= 80, we expect REJECTED not APPROVED
            RouteResult<TestState> result = router.route(TestState.PROCESSING, "review", Map.of("score", 70));

            assertThat(result.isMatched()).isTrue();
            // Higher priority (10) is checked first, but score > 80 fails
            // Lower priority (5) with score <= 80 matches
            assertThat(result.getTargetState()).isEqualTo(TestState.REJECTED);
        }

        @Test
        @DisplayName("Should select higher priority transition when multiple match")
        void shouldSelectHigherPriorityTransitionWhenMultipleMatch() {
            RouteResult<TestState> result = router.route(TestState.PROCESSING, "review", Map.of("score", 90));

            assertThat(result.isMatched()).isTrue();
            assertThat(result.getTargetState()).isEqualTo(TestState.APPROVED);
            assertThat(result.getTransition().getTransitionId()).isEqualTo("processing_to_approved");
        }

        @Test
        @DisplayName("Should not route from state with no outgoing transitions")
        void shouldNotRouteFromStateWithNoOutgoingTransitions() {
            RouteResult<TestState> result = router.route(TestState.COMPLETED, "any_event", Map.of());

            assertThat(result.isMatched()).isFalse();
        }
    }

    @Nested
    @DisplayName("Auto Route Tests")
    class AutoRouteTests {

        @Test
        @DisplayName("Should auto-route when condition matches")
        void shouldAutoRouteWhenConditionMatches() {
            RouteResult<TestState> result = router.autoRoute(TestState.PROCESSING, Map.of("autoApprove", "true"));

            assertThat(result.isMatched()).isTrue();
            assertThat(result.getTargetState()).isEqualTo(TestState.APPROVED);
            assertThat(result.getTransition().getTransitionId()).isEqualTo("auto_approve");
        }

        @Test
        @DisplayName("Should not auto-route when condition doesn't match")
        void shouldNotAutoRouteWhenConditionDoesntMatch() {
            RouteResult<TestState> result = router.autoRoute(TestState.PROCESSING, Map.of("autoApprove", "false"));

            assertThat(result.isMatched()).isFalse();
        }

        @Test
        @DisplayName("Should auto-route with ALWAYS condition")
        void shouldAutoRouteWithAlwaysCondition() {
            RouteResult<TestState> result = router.autoRoute(TestState.APPROVED, Map.of());

            assertThat(result.isMatched()).isTrue();
            assertThat(result.getTargetState()).isEqualTo(TestState.COMPLETED);
        }

        @Test
        @DisplayName("Should not auto-route event-triggered transitions")
        void shouldNotAutoRouteEventTriggeredTransitions() {
            // INITIAL state only has event-triggered transition
            RouteResult<TestState> result = router.autoRoute(TestState.INITIAL, Map.of());

            assertThat(result.isMatched()).isFalse();
        }
    }

    @Nested
    @DisplayName("Timeout Route Tests")
    class TimeoutRouteTests {

        @Test
        @DisplayName("Should route on timeout when configured")
        void shouldRouteOnTimeoutWhenConfigured() {
            // Create definition with timeout
            List<StateDefinition<TestState>> states = List.of(
                    StateDefinition.<TestState>builder()
                            .state(TestState.PROCESSING)
                            .type(StateType.NORMAL)
                            .timeout(Duration.ofSeconds(30))
                            .timeoutTarget(TestState.REJECTED)
                            .build(),
                    StateDefinition.<TestState>builder().state(TestState.REJECTED).type(StateType.NORMAL).build()
            );

            StateMachineDefinition<TestState> defWithTimeout = StateMachineDefinition.<TestState>builder()
                    .machineId("timeout_machine")
                    .stateClass(TestState.class)
                    .initialState(TestState.PROCESSING)
                    .states(states)
                    .transitions(new ArrayList<>())
                    .build();

            TransitionRouter<TestState, Map<String, Object>> timeoutRouter = new TransitionRouter<>(defWithTimeout);

            RouteResult<TestState> result = timeoutRouter.timeoutRoute(TestState.PROCESSING);

            assertThat(result.isMatched()).isTrue();
            assertThat(result.getTargetState()).isEqualTo(TestState.REJECTED);
            assertThat(result.getTransition().getTransitionId()).startsWith("timeout_");
        }

        @Test
        @DisplayName("Should not route on timeout when not configured")
        void shouldNotRouteOnTimeoutWhenNotConfigured() {
            RouteResult<TestState> result = router.timeoutRoute(TestState.INITIAL);

            assertThat(result.isMatched()).isFalse();
        }

        @Test
        @DisplayName("Should not route on timeout for non-existent state")
        void shouldNotRouteOnTimeoutForNonExistentState() {
            // COMPLETED state exists but has no timeout
            RouteResult<TestState> result = router.timeoutRoute(TestState.COMPLETED);

            assertThat(result.isMatched()).isFalse();
        }
    }

    @Nested
    @DisplayName("Missing Evaluator Tests")
    class MissingEvaluatorTests {

        @Test
        @DisplayName("Should return not matched when no evaluator for condition type")
        void shouldReturnNotMatchedWhenNoEvaluatorForConditionType() {
            // Create router without LLM evaluator
            TransitionRouter<TestState, Map<String, Object>> limitedRouter = new TransitionRouter<>(definition);
            limitedRouter.registerEvaluator(new AlwaysTrueEvaluator<>());
            // Not registering RuleConditionEvaluator

            // Try to use RULE condition
            RouteResult<TestState> result = limitedRouter.route(TestState.PROCESSING, "review", Map.of("score", 90));

            assertThat(result.isMatched()).isFalse();
        }
    }

    @Nested
    @DisplayName("Edge Case Tests")
    class EdgeCaseTests {

        @Test
        @DisplayName("Should handle null context")
        void shouldHandleNullContext() {
            // ALWAYS condition should still work
            RouteResult<TestState> result = router.route(TestState.INITIAL, "start", null);

            assertThat(result.isMatched()).isTrue();
        }

        @Test
        @DisplayName("Should handle empty transitions list")
        void shouldHandleEmptyTransitionsList() {
            StateMachineDefinition<TestState> emptyDef = StateMachineDefinition.<TestState>builder()
                    .machineId("empty_machine")
                    .stateClass(TestState.class)
                    .initialState(TestState.INITIAL)
                    .states(List.of(StateDefinition.<TestState>builder().state(TestState.INITIAL).build()))
                    .transitions(new ArrayList<>())
                    .build();

            TransitionRouter<TestState, Map<String, Object>> emptyRouter = new TransitionRouter<>(emptyDef);

            RouteResult<TestState> result = emptyRouter.route(TestState.INITIAL, "any", Map.of());

            assertThat(result.isMatched()).isFalse();
        }

        @Test
        @DisplayName("Should handle transition with null condition")
        void shouldHandleTransitionWithNullCondition() {
            List<TransitionDefinition<TestState>> transitions = List.of(
                    TransitionDefinition.<TestState>builder()
                            .transitionId("null_condition")
                            .source(TestState.INITIAL)
                            .target(TestState.PROCESSING)
                            .event("start")
                            .condition(null)  // null condition should be treated as ALWAYS
                            .build()
            );

            StateMachineDefinition<TestState> def = StateMachineDefinition.<TestState>builder()
                    .machineId("null_cond_machine")
                    .stateClass(TestState.class)
                    .initialState(TestState.INITIAL)
                    .states(List.of(StateDefinition.<TestState>builder().state(TestState.INITIAL).build()))
                    .transitions(transitions)
                    .build();

            TransitionRouter<TestState, Map<String, Object>> nullCondRouter = new TransitionRouter<>(def);
            nullCondRouter.registerEvaluator(new AlwaysTrueEvaluator<>());

            RouteResult<TestState> result = nullCondRouter.route(TestState.INITIAL, "start", Map.of());

            assertThat(result.isMatched()).isTrue();
        }
    }
}
