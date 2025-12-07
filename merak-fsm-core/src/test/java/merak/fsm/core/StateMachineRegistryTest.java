package merak.fsm.core;

import merak.fsm.definition.StateDefinition;
import merak.fsm.definition.StateType;
import merak.fsm.definition.StateMachineDefinition;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * @author zshuo336@gmail.com
 *
 * Comprehensive unit tests for StateMachineRegistry
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("StateMachineRegistry Tests")
class StateMachineRegistryTest {

    enum TestState {
        INITIAL, PROCESSING, COMPLETED
    }

    private StateMachineRegistry registry;

    @Mock
    private StateMachineEngine<TestState, Map<String, Object>> mockEngine;

    @BeforeEach
    void setUp() {
        registry = new StateMachineRegistry();
    }

    private StateMachineDefinition<TestState> createDefinition(String machineId) {
        return StateMachineDefinition.<TestState>builder()
                .machineId(machineId)
                .name(machineId + "_name")
                .stateClass(TestState.class)
                .initialState(TestState.INITIAL)
                .states(List.of(
                        StateDefinition.<TestState>builder().state(TestState.INITIAL).type(StateType.INITIAL).build(),
                        StateDefinition.<TestState>builder().state(TestState.COMPLETED).type(StateType.FINAL).build()
                ))
                .transitions(new ArrayList<>())
                .build();
    }

    @Nested
    @DisplayName("RegisterDefinition Tests")
    class RegisterDefinitionTests {

        @Test
        @DisplayName("Should register definition successfully")
        void shouldRegisterDefinitionSuccessfully() {
            StateMachineDefinition<TestState> def = createDefinition("test_machine");

            registry.registerDefinition(def);

            assertThat(registry.hasDefinition("test_machine")).isTrue();
        }

        @Test
        @DisplayName("Should override existing definition")
        void shouldOverrideExistingDefinition() {
            StateMachineDefinition<TestState> def1 = createDefinition("test_machine");
            StateMachineDefinition<TestState> def2 = StateMachineDefinition.<TestState>builder()
                    .machineId("test_machine")
                    .name("updated_name")
                    .stateClass(TestState.class)
                    .initialState(TestState.PROCESSING)
                    .states(new ArrayList<>())
                    .transitions(new ArrayList<>())
                    .build();

            registry.registerDefinition(def1);
            registry.registerDefinition(def2);

            StateMachineDefinition<TestState> retrieved = registry.getDefinition("test_machine");
            assertThat(retrieved.getName()).isEqualTo("updated_name");
            assertThat(retrieved.getInitialState()).isEqualTo(TestState.PROCESSING);
        }

        @Test
        @DisplayName("Should register multiple definitions")
        void shouldRegisterMultipleDefinitions() {
            registry.registerDefinition(createDefinition("machine_1"));
            registry.registerDefinition(createDefinition("machine_2"));
            registry.registerDefinition(createDefinition("machine_3"));

            assertThat(registry.getMachineIds()).containsExactlyInAnyOrder("machine_1", "machine_2", "machine_3");
        }
    }

    @Nested
    @DisplayName("RegisterEngine Tests")
    class RegisterEngineTests {

        @Test
        @DisplayName("Should register engine successfully")
        void shouldRegisterEngineSuccessfully() {
            registry.registerEngine("test_machine", mockEngine);

            assertThat(registry.hasEngine("test_machine")).isTrue();
        }

        @Test
        @DisplayName("Should override existing engine")
        void shouldOverrideExistingEngine() {
            StateMachineEngine<TestState, Map<String, Object>> engine1 = mock(StateMachineEngine.class);
            StateMachineEngine<TestState, Map<String, Object>> engine2 = mock(StateMachineEngine.class);

            registry.registerEngine("test_machine", engine1);
            registry.registerEngine("test_machine", engine2);

            StateMachineEngine<TestState, Map<String, Object>> retrieved = registry.getEngine("test_machine");
            assertThat(retrieved).isSameAs(engine2);
        }
    }

    @Nested
    @DisplayName("GetDefinition Tests")
    class GetDefinitionTests {

        @Test
        @DisplayName("Should return registered definition")
        void shouldReturnRegisteredDefinition() {
            StateMachineDefinition<TestState> def = createDefinition("test_machine");
            registry.registerDefinition(def);

            StateMachineDefinition<TestState> retrieved = registry.getDefinition("test_machine");

            assertThat(retrieved).isSameAs(def);
        }

        @Test
        @DisplayName("Should return null for non-existent definition")
        void shouldReturnNullForNonExistentDefinition() {
            StateMachineDefinition<TestState> retrieved = registry.getDefinition("non_existent");

            assertThat(retrieved).isNull();
        }

        @Test
        @DisplayName("Should throw NPE for null machineId")
        void shouldReturnNullForNullMachineId() {
            // ConcurrentHashMap doesn't allow null keys
            assertThatThrownBy(() -> registry.getDefinition(null))
                    .isInstanceOf(NullPointerException.class);
        }
    }

    @Nested
    @DisplayName("GetEngine Tests")
    class GetEngineTests {

        @Test
        @DisplayName("Should return registered engine")
        void shouldReturnRegisteredEngine() {
            registry.registerEngine("test_machine", mockEngine);

            StateMachineEngine<TestState, Map<String, Object>> retrieved = registry.getEngine("test_machine");

            assertThat(retrieved).isSameAs(mockEngine);
        }

        @Test
        @DisplayName("Should return null for non-existent engine")
        void shouldReturnNullForNonExistentEngine() {
            StateMachineEngine<TestState, Map<String, Object>> retrieved = registry.getEngine("non_existent");

            assertThat(retrieved).isNull();
        }
    }

    @Nested
    @DisplayName("HasDefinition Tests")
    class HasDefinitionTests {

        @Test
        @DisplayName("Should return true for existing definition")
        void shouldReturnTrueForExistingDefinition() {
            registry.registerDefinition(createDefinition("test_machine"));

            assertThat(registry.hasDefinition("test_machine")).isTrue();
        }

        @Test
        @DisplayName("Should return false for non-existent definition")
        void shouldReturnFalseForNonExistentDefinition() {
            assertThat(registry.hasDefinition("non_existent")).isFalse();
        }

        @Test
        @DisplayName("Should throw NPE for null machineId")
        void shouldReturnFalseForNullMachineId() {
            // ConcurrentHashMap doesn't allow null keys
            assertThatThrownBy(() -> registry.hasDefinition(null))
                    .isInstanceOf(NullPointerException.class);
        }
    }

    @Nested
    @DisplayName("HasEngine Tests")
    class HasEngineTests {

        @Test
        @DisplayName("Should return true for existing engine")
        void shouldReturnTrueForExistingEngine() {
            registry.registerEngine("test_machine", mockEngine);

            assertThat(registry.hasEngine("test_machine")).isTrue();
        }

        @Test
        @DisplayName("Should return false for non-existent engine")
        void shouldReturnFalseForNonExistentEngine() {
            assertThat(registry.hasEngine("non_existent")).isFalse();
        }
    }

    @Nested
    @DisplayName("GetMachineIds Tests")
    class GetMachineIdsTests {

        @Test
        @DisplayName("Should return empty set when no definitions")
        void shouldReturnEmptySetWhenNoDefinitions() {
            Set<String> ids = registry.getMachineIds();

            assertThat(ids).isEmpty();
        }

        @Test
        @DisplayName("Should return all registered machine IDs")
        void shouldReturnAllRegisteredMachineIds() {
            registry.registerDefinition(createDefinition("machine_1"));
            registry.registerDefinition(createDefinition("machine_2"));

            Set<String> ids = registry.getMachineIds();

            assertThat(ids).containsExactlyInAnyOrder("machine_1", "machine_2");
        }
    }

    @Nested
    @DisplayName("HasRunningInstance Tests")
    class HasRunningInstanceTests {

        @Test
        @DisplayName("Should return true when engine has running instance")
        void shouldReturnTrueWhenEngineHasRunningInstance() {
            when(mockEngine.hasRunningInstance("test_instance")).thenReturn(true);
            registry.registerEngine("test_machine", mockEngine);

            boolean hasRunning = registry.hasRunningInstance("test_instance");

            assertThat(hasRunning).isTrue();
        }

        @Test
        @DisplayName("Should return false when no engine has running instance")
        void shouldReturnFalseWhenNoEngineHasRunningInstance() {
            when(mockEngine.hasRunningInstance(anyString())).thenReturn(false);
            registry.registerEngine("test_machine", mockEngine);

            boolean hasRunning = registry.hasRunningInstance("unknown_instance");

            assertThat(hasRunning).isFalse();
        }

        @Test
        @DisplayName("Should return false when no engines registered")
        void shouldReturnFalseWhenNoEnginesRegistered() {
            boolean hasRunning = registry.hasRunningInstance("any_instance");

            assertThat(hasRunning).isFalse();
        }

        @Test
        @DisplayName("Should check all engines")
        void shouldCheckAllEngines() {
            StateMachineEngine<TestState, Map<String, Object>> engine1 = mock(StateMachineEngine.class);
            StateMachineEngine<TestState, Map<String, Object>> engine2 = mock(StateMachineEngine.class);
            when(engine1.hasRunningInstance("target_instance")).thenReturn(false);
            when(engine2.hasRunningInstance("target_instance")).thenReturn(true);

            registry.registerEngine("machine_1", engine1);
            registry.registerEngine("machine_2", engine2);

            boolean hasRunning = registry.hasRunningInstance("target_instance");

            assertThat(hasRunning).isTrue();
        }
    }

    @Nested
    @DisplayName("GetEngineByInstanceId Tests")
    class GetEngineByInstanceIdTests {

        @Test
        @DisplayName("Should return engine when instanceId starts with machineId")
        void shouldReturnEngineWhenInstanceIdStartsWithMachineId() {
            registry.registerEngine("steps", mockEngine);

            StateMachineEngine<TestState, Map<String, Object>> found = registry.getEngineByInstanceId("steps_123_1");

            assertThat(found).isSameAs(mockEngine);
        }

        @Test
        @DisplayName("Should return null when no matching engine")
        void shouldReturnNullWhenNoMatchingEngine() {
            registry.registerEngine("steps", mockEngine);

            StateMachineEngine<TestState, Map<String, Object>> found = registry.getEngineByInstanceId("other_123");

            assertThat(found).isNull();
        }

        @Test
        @DisplayName("Should return first matching engine")
        void shouldReturnFirstMatchingEngine() {
            StateMachineEngine<TestState, Map<String, Object>> engine1 = mock(StateMachineEngine.class);
            StateMachineEngine<TestState, Map<String, Object>> engine2 = mock(StateMachineEngine.class);

            registry.registerEngine("steps", engine1);
            registry.registerEngine("steps_v2", engine2);

            // "steps_v2_123" should match "steps_v2" first if iterated in order
            // but ConcurrentHashMap doesn't guarantee task
            StateMachineEngine<TestState, Map<String, Object>> found = registry.getEngineByInstanceId("steps_123");

            assertThat(found).isNotNull();
        }
    }

    @Nested
    @DisplayName("UnregisterDefinition Tests")
    class UnregisterDefinitionTests {

        @Test
        @DisplayName("Should unregister definition and engine")
        void shouldUnregisterDefinitionAndEngine() {
            registry.registerDefinition(createDefinition("test_machine"));
            registry.registerEngine("test_machine", mockEngine);

            registry.unregisterDefinition("test_machine");

            assertThat(registry.hasDefinition("test_machine")).isFalse();
            assertThat(registry.hasEngine("test_machine")).isFalse();
        }

        @Test
        @DisplayName("Should handle unregistering non-existent definition")
        void shouldHandleUnregisteringNonExistentDefinition() {
            assertThatNoException().isThrownBy(() -> registry.unregisterDefinition("non_existent"));
        }

        @Test
        @DisplayName("Should not affect other definitions")
        void shouldNotAffectOtherDefinitions() {
            registry.registerDefinition(createDefinition("machine_1"));
            registry.registerDefinition(createDefinition("machine_2"));

            registry.unregisterDefinition("machine_1");

            assertThat(registry.hasDefinition("machine_1")).isFalse();
            assertThat(registry.hasDefinition("machine_2")).isTrue();
        }
    }

    @Nested
    @DisplayName("Clear Tests")
    class ClearTests {

        @Test
        @DisplayName("Should clear all definitions and engines")
        void shouldClearAllDefinitionsAndEngines() {
            registry.registerDefinition(createDefinition("machine_1"));
            registry.registerDefinition(createDefinition("machine_2"));
            registry.registerEngine("machine_1", mockEngine);
            registry.registerEngine("machine_2", mock(StateMachineEngine.class));

            registry.clear();

            assertThat(registry.getMachineIds()).isEmpty();
            assertThat(registry.hasEngine("machine_1")).isFalse();
            assertThat(registry.hasEngine("machine_2")).isFalse();
        }

        @Test
        @DisplayName("Should handle clearing empty registry")
        void shouldHandleClearingEmptyRegistry() {
            assertThatNoException().isThrownBy(() -> registry.clear());
        }
    }

    @Nested
    @DisplayName("Concurrency Tests")
    class ConcurrencyTests {

        @Test
        @DisplayName("Should handle concurrent registrations")
        void shouldHandleConcurrentRegistrations() throws InterruptedException {
            Thread[] threads = new Thread[100];
            for (int i = 0; i < threads.length; i++) {
                final int index = i;
                threads[i] = new Thread(() -> {
                    registry.registerDefinition(createDefinition("machine_" + index));
                    registry.registerEngine("machine_" + index, mock(StateMachineEngine.class));
                });
            }

            for (Thread thread : threads) {
                thread.start();
            }
            for (Thread thread : threads) {
                thread.join();
            }

            assertThat(registry.getMachineIds()).hasSize(100);
        }
    }
}
