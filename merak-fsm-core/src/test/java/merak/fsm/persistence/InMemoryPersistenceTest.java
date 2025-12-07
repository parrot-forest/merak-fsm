package merak.fsm.persistence;

import merak.fsm.core.StateMachineInstance;
import merak.fsm.spi.InstanceStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.*;

/**
 * @author zshuo336@gmail.com
 *
 * Comprehensive unit tests for InMemoryPersistence
 */
@DisplayName("InMemoryPersistence Tests")
class InMemoryPersistenceTest {

    enum TestState {
        INITIAL, PROCESSING, COMPLETED
    }

    private InMemoryPersistence<TestState, String> persistence;

    @BeforeEach
    void setUp() {
        persistence = new InMemoryPersistence<>();
    }

    private StateMachineInstance<TestState, String> createInstance(String instanceId, TestState state, InstanceStatus status) {
        return StateMachineInstance.<TestState, String>builder()
                .instanceId(instanceId)
                .machineId("test_machine")
                .currentState(state)
                .context("test context")
                .status(status)
                .createdAt(Instant.now())
                .build();
    }

    @Nested
    @DisplayName("Save Tests")
    class SaveTests {

        @Test
        @DisplayName("Should save instance successfully")
        void shouldSaveInstanceSuccessfully() {
            StateMachineInstance<TestState, String> instance = createInstance("inst_1", TestState.INITIAL, InstanceStatus.RUNNING);

            persistence.save(instance);

            assertThat(persistence.exists("inst_1")).isTrue();
            assertThat(persistence.count()).isEqualTo(1);
        }

        @Test
        @DisplayName("Should update existing instance on save")
        void shouldUpdateExistingInstanceOnSave() {
            StateMachineInstance<TestState, String> instance = createInstance("inst_1", TestState.INITIAL, InstanceStatus.RUNNING);
            persistence.save(instance);

            instance.setCurrentState(TestState.PROCESSING);
            persistence.save(instance);

            StateMachineInstance<TestState, String> loaded = persistence.load("inst_1");
            assertThat(loaded.getCurrentState()).isEqualTo(TestState.PROCESSING);
            assertThat(persistence.count()).isEqualTo(1);
        }

        @Test
        @DisplayName("Should handle null instance")
        void shouldHandleNullInstance() {
            persistence.save(null);

            assertThat(persistence.count()).isZero();
        }

        @Test
        @DisplayName("Should handle instance with null instanceId")
        void shouldHandleInstanceWithNullInstanceId() {
            StateMachineInstance<TestState, String> instance = createInstance(null, TestState.INITIAL, InstanceStatus.RUNNING);

            persistence.save(instance);

            assertThat(persistence.count()).isZero();
        }

        @Test
        @DisplayName("Should save multiple instances")
        void shouldSaveMultipleInstances() {
            persistence.save(createInstance("inst_1", TestState.INITIAL, InstanceStatus.RUNNING));
            persistence.save(createInstance("inst_2", TestState.PROCESSING, InstanceStatus.RUNNING));
            persistence.save(createInstance("inst_3", TestState.COMPLETED, InstanceStatus.COMPLETED));

            assertThat(persistence.count()).isEqualTo(3);
        }
    }

    @Nested
    @DisplayName("Load Tests")
    class LoadTests {

        @Test
        @DisplayName("Should load existing instance")
        void shouldLoadExistingInstance() {
            StateMachineInstance<TestState, String> original = createInstance("inst_1", TestState.PROCESSING, InstanceStatus.RUNNING);
            persistence.save(original);

            StateMachineInstance<TestState, String> loaded = persistence.load("inst_1");

            assertThat(loaded).isNotNull();
            assertThat(loaded.getInstanceId()).isEqualTo("inst_1");
            assertThat(loaded.getCurrentState()).isEqualTo(TestState.PROCESSING);
            assertThat(loaded.getStatus()).isEqualTo(InstanceStatus.RUNNING);
        }

        @Test
        @DisplayName("Should return null for non-existent instance")
        void shouldReturnNullForNonExistentInstance() {
            StateMachineInstance<TestState, String> loaded = persistence.load("non_existent");

            assertThat(loaded).isNull();
        }

        @Test
        @DisplayName("Should throw NPE for null instanceId")
        void shouldReturnNullForNullInstanceId() {
            // ConcurrentHashMap doesn't allow null keys
            assertThatThrownBy(() -> persistence.load(null))
                    .isInstanceOf(NullPointerException.class);
        }

        @Test
        @DisplayName("Should return same instance object")
        void shouldReturnSameInstanceObject() {
            StateMachineInstance<TestState, String> original = createInstance("inst_1", TestState.INITIAL, InstanceStatus.RUNNING);
            persistence.save(original);

            StateMachineInstance<TestState, String> loaded = persistence.load("inst_1");

            assertThat(loaded).isSameAs(original);
        }
    }

    @Nested
    @DisplayName("Delete Tests")
    class DeleteTests {

        @Test
        @DisplayName("Should delete existing instance")
        void shouldDeleteExistingInstance() {
            persistence.save(createInstance("inst_1", TestState.INITIAL, InstanceStatus.RUNNING));
            assertThat(persistence.exists("inst_1")).isTrue();

            persistence.delete("inst_1");

            assertThat(persistence.exists("inst_1")).isFalse();
            assertThat(persistence.count()).isZero();
        }

        @Test
        @DisplayName("Should handle deleting non-existent instance")
        void shouldHandleDeletingNonExistentInstance() {
            assertThatNoException().isThrownBy(() -> persistence.delete("non_existent"));
        }

        @Test
        @DisplayName("Should handle deleting with null instanceId")
        void shouldHandleDeletingWithNullInstanceId() {
            // ConcurrentHashMap doesn't allow null keys, so this will throw NPE
            // This is expected behavior for the InMemoryPersistence implementation
            assertThatThrownBy(() -> persistence.delete(null))
                    .isInstanceOf(NullPointerException.class);
        }

        @Test
        @DisplayName("Should not affect other instances when deleting")
        void shouldNotAffectOtherInstancesWhenDeleting() {
            persistence.save(createInstance("inst_1", TestState.INITIAL, InstanceStatus.RUNNING));
            persistence.save(createInstance("inst_2", TestState.PROCESSING, InstanceStatus.RUNNING));

            persistence.delete("inst_1");

            assertThat(persistence.exists("inst_1")).isFalse();
            assertThat(persistence.exists("inst_2")).isTrue();
            assertThat(persistence.count()).isEqualTo(1);
        }
    }

    @Nested
    @DisplayName("Exists Tests")
    class ExistsTests {

        @Test
        @DisplayName("Should return true for existing instance")
        void shouldReturnTrueForExistingInstance() {
            persistence.save(createInstance("inst_1", TestState.INITIAL, InstanceStatus.RUNNING));

            assertThat(persistence.exists("inst_1")).isTrue();
        }

        @Test
        @DisplayName("Should return false for non-existent instance")
        void shouldReturnFalseForNonExistentInstance() {
            assertThat(persistence.exists("non_existent")).isFalse();
        }

        @Test
        @DisplayName("Should throw NPE for null instanceId")
        void shouldReturnFalseForNullInstanceId() {
            // ConcurrentHashMap doesn't allow null keys
            assertThatThrownBy(() -> persistence.exists(null))
                    .isInstanceOf(NullPointerException.class);
        }

        @Test
        @DisplayName("Should return false after deletion")
        void shouldReturnFalseAfterDeletion() {
            persistence.save(createInstance("inst_1", TestState.INITIAL, InstanceStatus.RUNNING));
            persistence.delete("inst_1");

            assertThat(persistence.exists("inst_1")).isFalse();
        }
    }

    @Nested
    @DisplayName("FindByMachineAndStatus Tests")
    class FindByMachineAndStatusTests {

        @BeforeEach
        void setUpInstances() {
            StateMachineInstance<TestState, String> inst1 = StateMachineInstance.<TestState, String>builder()
                    .instanceId("inst_1")
                    .machineId("machine_a")
                    .currentState(TestState.INITIAL)
                    .status(InstanceStatus.RUNNING)
                    .build();
            StateMachineInstance<TestState, String> inst2 = StateMachineInstance.<TestState, String>builder()
                    .instanceId("inst_2")
                    .machineId("machine_a")
                    .currentState(TestState.PROCESSING)
                    .status(InstanceStatus.PAUSED)
                    .build();
            StateMachineInstance<TestState, String> inst3 = StateMachineInstance.<TestState, String>builder()
                    .instanceId("inst_3")
                    .machineId("machine_b")
                    .currentState(TestState.COMPLETED)
                    .status(InstanceStatus.RUNNING)
                    .build();
            StateMachineInstance<TestState, String> inst4 = StateMachineInstance.<TestState, String>builder()
                    .instanceId("inst_4")
                    .machineId("machine_a")
                    .currentState(TestState.COMPLETED)
                    .status(InstanceStatus.COMPLETED)
                    .build();

            persistence.save(inst1);
            persistence.save(inst2);
            persistence.save(inst3);
            persistence.save(inst4);
        }

        @Test
        @DisplayName("Should find instances by machine and status")
        void shouldFindInstancesByMachineAndStatus() {
            List<StateMachineInstance<TestState, String>> found =
                    persistence.findByMachineAndStatus("machine_a", InstanceStatus.RUNNING);

            assertThat(found).hasSize(1);
            assertThat(found.get(0).getInstanceId()).isEqualTo("inst_1");
        }

        @Test
        @DisplayName("Should find all instances of machine when status is null")
        void shouldFindAllInstancesOfMachineWhenStatusIsNull() {
            List<StateMachineInstance<TestState, String>> found =
                    persistence.findByMachineAndStatus("machine_a", null);

            assertThat(found).hasSize(3);
        }

        @Test
        @DisplayName("Should return empty list for non-existent machine")
        void shouldReturnEmptyListForNonExistentMachine() {
            List<StateMachineInstance<TestState, String>> found =
                    persistence.findByMachineAndStatus("non_existent", InstanceStatus.RUNNING);

            assertThat(found).isEmpty();
        }

        @Test
        @DisplayName("Should return empty list when no match")
        void shouldReturnEmptyListWhenNoMatch() {
            List<StateMachineInstance<TestState, String>> found =
                    persistence.findByMachineAndStatus("machine_b", InstanceStatus.PAUSED);

            assertThat(found).isEmpty();
        }
    }

    @Nested
    @DisplayName("GetAll Tests")
    class GetAllTests {

        @Test
        @DisplayName("Should return empty map when no instances")
        void shouldReturnEmptyMapWhenNoInstances() {
            Map<String, StateMachineInstance<TestState, String>> all = persistence.getAll();

            assertThat(all).isEmpty();
        }

        @Test
        @DisplayName("Should return all instances")
        void shouldReturnAllInstances() {
            persistence.save(createInstance("inst_1", TestState.INITIAL, InstanceStatus.RUNNING));
            persistence.save(createInstance("inst_2", TestState.PROCESSING, InstanceStatus.RUNNING));

            Map<String, StateMachineInstance<TestState, String>> all = persistence.getAll();

            assertThat(all).hasSize(2);
            assertThat(all).containsKeys("inst_1", "inst_2");
        }

        @Test
        @DisplayName("Should return copy of internal map")
        void shouldReturnCopyOfInternalMap() {
            persistence.save(createInstance("inst_1", TestState.INITIAL, InstanceStatus.RUNNING));

            Map<String, StateMachineInstance<TestState, String>> all = persistence.getAll();
            all.clear();

            assertThat(persistence.count()).isEqualTo(1);
        }
    }

    @Nested
    @DisplayName("Count Tests")
    class CountTests {

        @Test
        @DisplayName("Should return zero when empty")
        void shouldReturnZeroWhenEmpty() {
            assertThat(persistence.count()).isZero();
        }

        @Test
        @DisplayName("Should return correct count")
        void shouldReturnCorrectCount() {
            persistence.save(createInstance("inst_1", TestState.INITIAL, InstanceStatus.RUNNING));
            persistence.save(createInstance("inst_2", TestState.PROCESSING, InstanceStatus.RUNNING));
            persistence.save(createInstance("inst_3", TestState.COMPLETED, InstanceStatus.COMPLETED));

            assertThat(persistence.count()).isEqualTo(3);
        }

        @Test
        @DisplayName("Should update count after delete")
        void shouldUpdateCountAfterDelete() {
            persistence.save(createInstance("inst_1", TestState.INITIAL, InstanceStatus.RUNNING));
            persistence.save(createInstance("inst_2", TestState.PROCESSING, InstanceStatus.RUNNING));

            persistence.delete("inst_1");

            assertThat(persistence.count()).isEqualTo(1);
        }
    }

    @Nested
    @DisplayName("Clear Tests")
    class ClearTests {

        @Test
        @DisplayName("Should clear all instances")
        void shouldClearAllInstances() {
            persistence.save(createInstance("inst_1", TestState.INITIAL, InstanceStatus.RUNNING));
            persistence.save(createInstance("inst_2", TestState.PROCESSING, InstanceStatus.RUNNING));
            assertThat(persistence.count()).isEqualTo(2);

            persistence.clear();

            assertThat(persistence.count()).isZero();
            assertThat(persistence.exists("inst_1")).isFalse();
            assertThat(persistence.exists("inst_2")).isFalse();
        }

        @Test
        @DisplayName("Should handle clear on empty storage")
        void shouldHandleClearOnEmptyStorage() {
            assertThatNoException().isThrownBy(() -> persistence.clear());
            assertThat(persistence.count()).isZero();
        }
    }

    @Nested
    @DisplayName("Concurrency Tests")
    class ConcurrencyTests {

        @Test
        @DisplayName("Should handle concurrent saves")
        void shouldHandleConcurrentSaves() throws InterruptedException {
            Thread[] threads = new Thread[100];
            for (int i = 0; i < threads.length; i++) {
                final int index = i;
                threads[i] = new Thread(() -> {
                    persistence.save(createInstance("inst_" + index, TestState.INITIAL, InstanceStatus.RUNNING));
                });
            }

            for (Thread thread : threads) {
                thread.start();
            }
            for (Thread thread : threads) {
                thread.join();
            }

            assertThat(persistence.count()).isEqualTo(100);
        }

        @Test
        @DisplayName("Should handle concurrent reads and writes")
        void shouldHandleConcurrentReadsAndWrites() throws InterruptedException {
            for (int i = 0; i < 50; i++) {
                persistence.save(createInstance("inst_" + i, TestState.INITIAL, InstanceStatus.RUNNING));
            }

            Thread[] readers = new Thread[50];
            Thread[] writers = new Thread[50];

            for (int i = 0; i < 50; i++) {
                final int index = i;
                readers[i] = new Thread(() -> {
                    persistence.load("inst_" + index);
                    persistence.exists("inst_" + index);
                });
                writers[i] = new Thread(() -> {
                    persistence.save(createInstance("new_inst_" + index, TestState.PROCESSING, InstanceStatus.RUNNING));
                });
            }

            for (int i = 0; i < 50; i++) {
                readers[i].start();
                writers[i].start();
            }
            for (int i = 0; i < 50; i++) {
                readers[i].join();
                writers[i].join();
            }

            assertThat(persistence.count()).isEqualTo(100);
        }
    }

    @Nested
    @DisplayName("Edge Case Tests")
    class EdgeCaseTests {

        @Test
        @DisplayName("Should handle instance with empty string instanceId")
        void shouldHandleInstanceWithEmptyStringInstanceId() {
            StateMachineInstance<TestState, String> instance = createInstance("", TestState.INITIAL, InstanceStatus.RUNNING);

            persistence.save(instance);

            assertThat(persistence.exists("")).isTrue();
            assertThat(persistence.load("")).isNotNull();
        }

        @Test
        @DisplayName("Should handle instance with special characters in instanceId")
        void shouldHandleInstanceWithSpecialCharactersInInstanceId() {
            String specialId = "test_!@#$%^&*()_+{}|:<>?";
            StateMachineInstance<TestState, String> instance = createInstance(specialId, TestState.INITIAL, InstanceStatus.RUNNING);

            persistence.save(instance);

            assertThat(persistence.exists(specialId)).isTrue();
            assertThat(persistence.load(specialId)).isNotNull();
        }

        @Test
        @DisplayName("Should handle very long instanceId")
        void shouldHandleVeryLongInstanceId() {
            String longId = "a".repeat(10000);
            StateMachineInstance<TestState, String> instance = createInstance(longId, TestState.INITIAL, InstanceStatus.RUNNING);

            persistence.save(instance);

            assertThat(persistence.exists(longId)).isTrue();
        }
    }
}
