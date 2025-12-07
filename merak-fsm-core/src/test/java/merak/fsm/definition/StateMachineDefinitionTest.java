package merak.fsm.definition;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.*;

/**
 * @author zshuo336@gmail.com
 *
 * Comprehensive unit tests for StateMachineDefinition
 */
@DisplayName("StateMachineDefinition Tests")
class StateMachineDefinitionTest {

    enum TestState {
        INITIAL, STEP_1, STEP_2, FINAL_1, FINAL_2
    }

    private StateMachineDefinition<TestState> definition;

    @BeforeEach
    void setUp() {
        List<StateDefinition<TestState>> states = List.of(
                StateDefinition.<TestState>builder().state(TestState.INITIAL).type(StateType.INITIAL).build(),
                StateDefinition.<TestState>builder().state(TestState.STEP_1).type(StateType.NORMAL).build(),
                StateDefinition.<TestState>builder().state(TestState.STEP_2).type(StateType.NORMAL).build(),
                StateDefinition.<TestState>builder().state(TestState.FINAL_1).type(StateType.FINAL).build(),
                StateDefinition.<TestState>builder().state(TestState.FINAL_2).type(StateType.FINAL).build()
        );

        List<TransitionDefinition<TestState>> transitions = List.of(
                TransitionDefinition.<TestState>builder()
                        .transitionId("init_to_step1")
                        .source(TestState.INITIAL)
                        .target(TestState.STEP_1)
                        .build(),
                TransitionDefinition.<TestState>builder()
                        .transitionId("step1_to_step2")
                        .source(TestState.STEP_1)
                        .target(TestState.STEP_2)
                        .build(),
                TransitionDefinition.<TestState>builder()
                        .transitionId("step1_to_final1")
                        .source(TestState.STEP_1)
                        .target(TestState.FINAL_1)
                        .build(),
                TransitionDefinition.<TestState>builder()
                        .transitionId("step2_to_final2")
                        .source(TestState.STEP_2)
                        .target(TestState.FINAL_2)
                        .build()
        );

        definition = StateMachineDefinition.<TestState>builder()
                .machineId("test_machine")
                .name("Test Machine")
                .description("Test description")
                .stateClass(TestState.class)
                .initialState(TestState.INITIAL)
                .states(states)
                .transitions(transitions)
                .build();
    }

    @Nested
    @DisplayName("Builder Tests")
    class BuilderTests {

        @Test
        @DisplayName("Should build definition with all fields")
        void shouldBuildDefinitionWithAllFields() {
            assertThat(definition.getMachineId()).isEqualTo("test_machine");
            assertThat(definition.getName()).isEqualTo("Test Machine");
            assertThat(definition.getDescription()).isEqualTo("Test description");
            assertThat(definition.getStateClass()).isEqualTo(TestState.class);
            assertThat(definition.getInitialState()).isEqualTo(TestState.INITIAL);
            assertThat(definition.getStates()).hasSize(5);
            assertThat(definition.getTransitions()).hasSize(4);
        }

        @Test
        @DisplayName("Should have default empty lists")
        void shouldHaveDefaultEmptyLists() {
            StateMachineDefinition<TestState> minimal = StateMachineDefinition.<TestState>builder()
                    .machineId("minimal")
                    .build();

            assertThat(minimal.getStates()).isNotNull().isEmpty();
            assertThat(minimal.getTransitions()).isNotNull().isEmpty();
        }
    }

    @Nested
    @DisplayName("GetStateDefinition Tests")
    class GetStateDefinitionTests {

        @Test
        @DisplayName("Should return state definition for existing state")
        void shouldReturnStateDefinitionForExistingState() {
            StateDefinition<TestState> stateDef = definition.getStateDefinition(TestState.INITIAL);

            assertThat(stateDef).isNotNull();
            assertThat(stateDef.getState()).isEqualTo(TestState.INITIAL);
            assertThat(stateDef.getType()).isEqualTo(StateType.INITIAL);
        }

        @Test
        @DisplayName("Should return null for non-existent state")
        void shouldReturnNullForNonExistentState() {
            // Create definition without STEP_1 state
            StateMachineDefinition<TestState> partialDef = StateMachineDefinition.<TestState>builder()
                    .machineId("partial")
                    .states(List.of(
                            StateDefinition.<TestState>builder().state(TestState.INITIAL).build()
                    ))
                    .build();

            StateDefinition<TestState> stateDef = partialDef.getStateDefinition(TestState.STEP_1);

            assertThat(stateDef).isNull();
        }

        @Test
        @DisplayName("Should handle null state")
        void shouldHandleNullState() {
            StateDefinition<TestState> stateDef = definition.getStateDefinition(null);

            assertThat(stateDef).isNull();
        }
    }

    @Nested
    @DisplayName("GetTransitionsFrom Tests")
    class GetTransitionsFromTests {

        @Test
        @DisplayName("Should return transitions from state")
        void shouldReturnTransitionsFromState() {
            List<TransitionDefinition<TestState>> transitions = definition.getTransitionsFrom(TestState.STEP_1);

            assertThat(transitions).hasSize(2);
            assertThat(transitions).extracting(TransitionDefinition::getTarget)
                    .containsExactlyInAnyOrder(TestState.STEP_2, TestState.FINAL_1);
        }

        @Test
        @DisplayName("Should return empty list when no transitions from state")
        void shouldReturnEmptyListWhenNoTransitionsFromState() {
            List<TransitionDefinition<TestState>> transitions = definition.getTransitionsFrom(TestState.FINAL_1);

            assertThat(transitions).isEmpty();
        }

        @Test
        @DisplayName("Should return single transition")
        void shouldReturnSingleTransition() {
            List<TransitionDefinition<TestState>> transitions = definition.getTransitionsFrom(TestState.STEP_2);

            assertThat(transitions).hasSize(1);
            assertThat(transitions.get(0).getTarget()).isEqualTo(TestState.FINAL_2);
        }
    }

    @Nested
    @DisplayName("IsFinalState Tests")
    class IsFinalStateTests {

        @Test
        @DisplayName("Should return true for final state")
        void shouldReturnTrueForFinalState() {
            assertThat(definition.isFinalState(TestState.FINAL_1)).isTrue();
            assertThat(definition.isFinalState(TestState.FINAL_2)).isTrue();
        }

        @Test
        @DisplayName("Should return false for non-final state")
        void shouldReturnFalseForNonFinalState() {
            assertThat(definition.isFinalState(TestState.INITIAL)).isFalse();
            assertThat(definition.isFinalState(TestState.STEP_1)).isFalse();
            assertThat(definition.isFinalState(TestState.STEP_2)).isFalse();
        }

        @Test
        @DisplayName("Should return false for undefined state")
        void shouldReturnFalseForUndefinedState() {
            StateMachineDefinition<TestState> partialDef = StateMachineDefinition.<TestState>builder()
                    .machineId("partial")
                    .states(new ArrayList<>())
                    .build();

            assertThat(partialDef.isFinalState(TestState.FINAL_1)).isFalse();
        }
    }

    @Nested
    @DisplayName("No-Arg Constructor Tests")
    class NoArgConstructorTests {

        @Test
        @DisplayName("Should create empty definition with no-arg constructor")
        void shouldCreateEmptyDefinitionWithNoArgConstructor() {
            StateMachineDefinition<TestState> empty = new StateMachineDefinition<>();

            // Lombok's @NoArgsConstructor creates instance with null fields
            // @Builder.Default fields may be populated with defaults
            assertThat(empty.getMachineId()).isNull();
            assertThat(empty.getName()).isNull();
            assertThat(empty.getInitialState()).isNull();
        }
    }

    @Nested
    @DisplayName("Setter Tests")
    class SetterTests {

        @Test
        @DisplayName("Should set all fields via setters")
        void shouldSetAllFieldsViaSetters() {
            StateMachineDefinition<TestState> def = new StateMachineDefinition<>();

            def.setMachineId("new_id");
            def.setName("New Name");
            def.setDescription("New Description");
            def.setStateClass(TestState.class);
            def.setInitialState(TestState.STEP_1);
            def.setStates(new ArrayList<>());
            def.setTransitions(new ArrayList<>());

            assertThat(def.getMachineId()).isEqualTo("new_id");
            assertThat(def.getName()).isEqualTo("New Name");
            assertThat(def.getDescription()).isEqualTo("New Description");
            assertThat(def.getStateClass()).isEqualTo(TestState.class);
            assertThat(def.getInitialState()).isEqualTo(TestState.STEP_1);
        }
    }
}
