package merak.fsm.spring.registry;

import merak.fsm.definition.*;
import merak.fsm.spring.annotation.*;
import merak.fsm.spi.ActionType;
import merak.fsm.spi.ConditionType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;

import java.util.Map;

import static org.assertj.core.api.Assertions.*;

/**
 * @author zshuo336@gmail.com
 *
 * Comprehensive unit tests for FSMAnnotationScanner
 */
@DisplayName("FSMAnnotationScanner Tests")
class FSMAnnotationScannerTest {

    private FSMAnnotationScanner scanner;

    @BeforeEach
    void setUp() {
        scanner = new FSMAnnotationScanner();
    }

    // Test State Enum
    enum TestState {
        INITIAL, STEP_1, STEP_2, COMPLETED, CANCELLED
    }

    // Test FSM Definition Class
    @FSMDefinition(
            machineId = "test_machine",
            name = "Test Machine",
            description = "A test state machine",
            stateEnum = TestState.class
    )
    static class TestStateMachineDefinition {

        @FSMState(value = "INITIAL", type = StateType.INITIAL, description = "Initial state")
        @OnEntry(@Action(type = ActionType.FIXED, ref = "@bean.onInitialEntry", description = "Entry action"))
        void initialState() {}

        @FSMState(value = "STEP_1", type = StateType.NORMAL, timeoutMs = 30000, timeoutTarget = "CANCELLED")
        @OnEntry(@Action(type = ActionType.FIXED, ref = "@bean.onStep1Entry"))
        @OnExit(@Action(type = ActionType.FIXED, ref = "@bean.onStep1Exit"))
        @During(@Action(type = ActionType.LLM, ref = "prompt_code", description = "During action"))
        void step1State() {}

        @FSMState(value = "STEP_2", type = StateType.NORMAL)
        void step2State() {}

        @FSMState(value = "COMPLETED", type = StateType.FINAL)
        @OnEntry(@Action(type = ActionType.FIXED, ref = "@bean.onComplete"))
        void completedState() {}

        @FSMState(value = "CANCELLED", type = StateType.FINAL)
        void cancelledState() {}

        @FSMTransition(from = "INITIAL", to = "STEP_1", event = "start",
                condition = @Condition(type = ConditionType.ALWAYS),
                description = "Start transition")
        @OnTransition(@Action(type = ActionType.FIXED, ref = "@bean.onStartTransition"))
        void startTransition() {}

        @FSMTransition(from = "STEP_1", to = "STEP_2", event = "next",
                condition = @Condition(type = ConditionType.RULE, expr = "ready == 'true'"),
                priority = 10)
        void nextTransition() {}

        @FSMTransitions({
                @FSMTransition(from = "STEP_2", to = "COMPLETED",
                        condition = @Condition(type = ConditionType.RULE, expr = "decision == 'complete'")),
                @FSMTransition(from = "STEP_2", to = "CANCELLED",
                        condition = @Condition(type = ConditionType.RULE, expr = "decision == 'cancel'"))
        })
        void step2Transitions() {}
    }

    @Nested
    @DisplayName("PostProcessAfterInitialization Tests")
    class PostProcessAfterInitializationTests {

        @Test
        @DisplayName("Should scan FSM definition from bean")
        void shouldScanFSMDefinitionFromBean() {
            TestStateMachineDefinition bean = new TestStateMachineDefinition();

            scanner.postProcessAfterInitialization(bean, "testBean");

            Map<String, StateMachineDefinition<?>> definitions = scanner.getScannedDefinitions();
            assertThat(definitions).containsKey("test_machine");
        }

        @Test
        @DisplayName("Should return bean unchanged")
        void shouldReturnBeanUnchanged() {
            TestStateMachineDefinition bean = new TestStateMachineDefinition();

            Object result = scanner.postProcessAfterInitialization(bean, "testBean");

            assertThat(result).isSameAs(bean);
        }

        @Test
        @DisplayName("Should ignore bean without FSMDefinition annotation")
        void shouldIgnoreBeanWithoutFSMDefinitionAnnotation() {
            Object regularBean = new Object();

            scanner.postProcessAfterInitialization(regularBean, "regularBean");

            assertThat(scanner.getScannedDefinitions()).isEmpty();
        }

        @Test
        @DisplayName("Should handle proxied beans")
        void shouldHandleProxiedBeans() {
            TestStateMachineDefinition target = new TestStateMachineDefinition();
            ProxyFactory factory = new ProxyFactory(target);
            Object proxy = factory.getProxy();

            scanner.postProcessAfterInitialization(proxy, "proxiedBean");

            assertThat(scanner.getScannedDefinitions()).containsKey("test_machine");
        }
    }

    @Nested
    @DisplayName("Definition Scanning Tests")
    class DefinitionScanningTests {

        @BeforeEach
        void scanDefinition() {
            scanner.postProcessAfterInitialization(new TestStateMachineDefinition(), "testBean");
        }

        @Test
        @DisplayName("Should extract machine metadata")
        void shouldExtractMachineMetadata() {
            StateMachineDefinition<TestState> def = scanner.getDefinition("test_machine");

            assertThat(def.getMachineId()).isEqualTo("test_machine");
            assertThat(def.getName()).isEqualTo("Test Machine");
            assertThat(def.getDescription()).isEqualTo("A test state machine");
            assertThat(def.getStateClass()).isEqualTo(TestState.class);
        }

        @Test
        @DisplayName("Should set initial state")
        void shouldSetInitialState() {
            StateMachineDefinition<TestState> def = scanner.getDefinition("test_machine");

            assertThat(def.getInitialState()).isEqualTo(TestState.INITIAL);
        }

        @Test
        @DisplayName("Should scan all states")
        void shouldScanAllStates() {
            StateMachineDefinition<TestState> def = scanner.getDefinition("test_machine");

            assertThat(def.getStates()).hasSize(5);
        }

        @Test
        @DisplayName("Should set state types correctly")
        void shouldSetStateTypesCorrectly() {
            StateMachineDefinition<TestState> def = scanner.getDefinition("test_machine");

            assertThat(def.getStateDefinition(TestState.INITIAL).getType()).isEqualTo(StateType.INITIAL);
            assertThat(def.getStateDefinition(TestState.STEP_1).getType()).isEqualTo(StateType.NORMAL);
            assertThat(def.getStateDefinition(TestState.COMPLETED).getType()).isEqualTo(StateType.FINAL);
        }

        @Test
        @DisplayName("Should scan state description")
        void shouldScanStateDescription() {
            StateMachineDefinition<TestState> def = scanner.getDefinition("test_machine");

            assertThat(def.getStateDefinition(TestState.INITIAL).getDescription()).isEqualTo("Initial state");
        }

        @Test
        @DisplayName("Should scan timeout configuration")
        void shouldScanTimeoutConfiguration() {
            StateMachineDefinition<TestState> def = scanner.getDefinition("test_machine");

            StateDefinition<TestState> step1 = def.getStateDefinition(TestState.STEP_1);
            assertThat(step1.getTimeout()).isNotNull();
            assertThat(step1.getTimeout().toMillis()).isEqualTo(30000);
            assertThat(step1.getTimeoutTarget()).isEqualTo(TestState.CANCELLED);
        }
    }

    @Nested
    @DisplayName("Entry/Exit/During Actions Tests")
    class ActionsTests {

        @BeforeEach
        void scanDefinition() {
            scanner.postProcessAfterInitialization(new TestStateMachineDefinition(), "testBean");
        }

        @Test
        @DisplayName("Should scan entry actions")
        void shouldScanEntryActions() {
            StateMachineDefinition<TestState> def = scanner.getDefinition("test_machine");

            StateDefinition<TestState> initial = def.getStateDefinition(TestState.INITIAL);
            assertThat(initial.getEntryActions()).hasSize(1);
            assertThat(initial.getEntryActions().get(0).getType()).isEqualTo(ActionType.FIXED);
            assertThat(initial.getEntryActions().get(0).getHandlerRef()).isEqualTo("@bean.onInitialEntry");
        }

        @Test
        @DisplayName("Should scan exit actions")
        void shouldScanExitActions() {
            StateMachineDefinition<TestState> def = scanner.getDefinition("test_machine");

            StateDefinition<TestState> step1 = def.getStateDefinition(TestState.STEP_1);
            assertThat(step1.getExitActions()).hasSize(1);
            assertThat(step1.getExitActions().get(0).getHandlerRef()).isEqualTo("@bean.onStep1Exit");
        }

        @Test
        @DisplayName("Should scan during actions")
        void shouldScanDuringActions() {
            StateMachineDefinition<TestState> def = scanner.getDefinition("test_machine");

            StateDefinition<TestState> step1 = def.getStateDefinition(TestState.STEP_1);
            assertThat(step1.getDuringActions()).hasSize(1);
            assertThat(step1.getDuringActions().get(0).getType()).isEqualTo(ActionType.LLM);
            assertThat(step1.getDuringActions().get(0).getHandlerRef()).isEqualTo("prompt_code");
        }

        @Test
        @DisplayName("Should scan action description")
        void shouldScanActionDescription() {
            StateMachineDefinition<TestState> def = scanner.getDefinition("test_machine");

            StateDefinition<TestState> initial = def.getStateDefinition(TestState.INITIAL);
            assertThat(initial.getEntryActions().get(0).getDescription()).isEqualTo("Entry action");
        }
    }

    @Nested
    @DisplayName("Transition Scanning Tests")
    class TransitionScanningTests {

        @BeforeEach
        void scanDefinition() {
            scanner.postProcessAfterInitialization(new TestStateMachineDefinition(), "testBean");
        }

        @Test
        @DisplayName("Should scan single transition")
        void shouldScanSingleTransition() {
            StateMachineDefinition<TestState> def = scanner.getDefinition("test_machine");

            var transitions = def.getTransitionsFrom(TestState.INITIAL);
            assertThat(transitions).hasSize(1);
            assertThat(transitions.get(0).getTarget()).isEqualTo(TestState.STEP_1);
            assertThat(transitions.get(0).getEvent()).isEqualTo("start");
        }

        @Test
        @DisplayName("Should scan multiple transitions from same state")
        void shouldScanMultipleTransitionsFromSameState() {
            StateMachineDefinition<TestState> def = scanner.getDefinition("test_machine");

            var transitions = def.getTransitionsFrom(TestState.STEP_2);
            assertThat(transitions).hasSize(2);
        }

        @Test
        @DisplayName("Should scan transition condition")
        void shouldScanTransitionCondition() {
            StateMachineDefinition<TestState> def = scanner.getDefinition("test_machine");

            var transitions = def.getTransitionsFrom(TestState.STEP_1);
            assertThat(transitions.get(0).getCondition().getType()).isEqualTo(ConditionType.RULE);
            assertThat(transitions.get(0).getCondition().getExpression()).isEqualTo("ready == 'true'");
        }

        @Test
        @DisplayName("Should scan transition priority")
        void shouldScanTransitionPriority() {
            StateMachineDefinition<TestState> def = scanner.getDefinition("test_machine");

            var transitions = def.getTransitionsFrom(TestState.STEP_1);
            assertThat(transitions.get(0).getPriority()).isEqualTo(10);
        }

        @Test
        @DisplayName("Should scan transition actions")
        void shouldScanTransitionActions() {
            StateMachineDefinition<TestState> def = scanner.getDefinition("test_machine");

            var transitions = def.getTransitionsFrom(TestState.INITIAL);
            assertThat(transitions.get(0).getActions()).hasSize(1);
            assertThat(transitions.get(0).getActions().get(0).getHandlerRef()).isEqualTo("@bean.onStartTransition");
        }

        @Test
        @DisplayName("Should scan transition description")
        void shouldScanTransitionDescription() {
            StateMachineDefinition<TestState> def = scanner.getDefinition("test_machine");

            var transitions = def.getTransitionsFrom(TestState.INITIAL);
            assertThat(transitions.get(0).getDescription()).isEqualTo("Start transition");
        }

        @Test
        @DisplayName("Should generate transition ID")
        void shouldGenerateTransitionId() {
            StateMachineDefinition<TestState> def = scanner.getDefinition("test_machine");

            var transitions = def.getTransitionsFrom(TestState.INITIAL);
            assertThat(transitions.get(0).getTransitionId()).isEqualTo("INITIAL_to_STEP_1");
        }
    }

    @Nested
    @DisplayName("GetScannedDefinitions Tests")
    class GetScannedDefinitionsTests {

        @Test
        @DisplayName("Should return empty map when nothing scanned")
        void shouldReturnEmptyMapWhenNothingScanned() {
            assertThat(scanner.getScannedDefinitions()).isEmpty();
        }

        @Test
        @DisplayName("Should return unmodifiable map")
        void shouldReturnUnmodifiableMap() {
            scanner.postProcessAfterInitialization(new TestStateMachineDefinition(), "testBean");

            Map<String, StateMachineDefinition<?>> definitions = scanner.getScannedDefinitions();

            assertThatThrownBy(() -> definitions.put("new", null))
                    .isInstanceOf(UnsupportedOperationException.class);
        }
    }

    @Nested
    @DisplayName("GetDefinition Tests")
    class GetDefinitionTests {

        @Test
        @DisplayName("Should return null for non-existent machine")
        void shouldReturnNullForNonExistentMachine() {
            StateMachineDefinition<TestState> def = scanner.getDefinition("non_existent");

            assertThat(def).isNull();
        }

        @Test
        @DisplayName("Should return scanned definition")
        void shouldReturnScannedDefinition() {
            scanner.postProcessAfterInitialization(new TestStateMachineDefinition(), "testBean");

            StateMachineDefinition<TestState> def = scanner.getDefinition("test_machine");

            assertThat(def).isNotNull();
            assertThat(def.getMachineId()).isEqualTo("test_machine");
        }
    }

    @Nested
    @DisplayName("Edge Case Tests")
    class EdgeCaseTests {

        @FSMDefinition(machineId = "minimal", stateEnum = TestState.class)
        static class MinimalDefinition {
            @FSMState(value = "INITIAL")
            void state() {}
        }

        @Test
        @DisplayName("Should handle minimal definition")
        void shouldHandleMinimalDefinition() {
            scanner.postProcessAfterInitialization(new MinimalDefinition(), "minimalBean");

            StateMachineDefinition<TestState> def = scanner.getDefinition("minimal");
            assertThat(def).isNotNull();
            assertThat(def.getName()).isEqualTo("minimal");  // Uses machineId when name is empty
        }

        @FSMDefinition(machineId = "no_transitions", stateEnum = TestState.class)
        static class NoTransitionsDefinition {
            @FSMState(value = "INITIAL", type = StateType.INITIAL)
            void state1() {}

            @FSMState(value = "COMPLETED", type = StateType.FINAL)
            void state2() {}
        }

        @Test
        @DisplayName("Should handle definition without transitions")
        void shouldHandleDefinitionWithoutTransitions() {
            scanner.postProcessAfterInitialization(new NoTransitionsDefinition(), "noTransBean");

            StateMachineDefinition<TestState> def = scanner.getDefinition("no_transitions");
            assertThat(def).isNotNull();
            assertThat(def.getTransitions()).isEmpty();
        }
    }
}
