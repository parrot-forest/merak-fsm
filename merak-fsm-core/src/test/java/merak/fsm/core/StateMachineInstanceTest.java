package merak.fsm.core;

import merak.fsm.spi.InstanceStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.*;

/**
 * @author zshuo336@gmail.com
 *
 * Comprehensive unit tests for StateMachineInstance
 */
@DisplayName("StateMachineInstance Tests")
class StateMachineInstanceTest {

    enum TestState {
        INITIAL, PROCESSING, COMPLETED, FAILED
    }

    private StateMachineInstance<TestState, String> instance;

    @BeforeEach
    void setUp() {
        instance = StateMachineInstance.<TestState, String>builder()
                .instanceId("test_instance_1")
                .machineId("test_machine")
                .currentState(TestState.INITIAL)
                .context("test context")
                .status(InstanceStatus.RUNNING)
                .createdAt(Instant.now())
                .build();
    }

    @Nested
    @DisplayName("Builder Tests")
    class BuilderTests {

        @Test
        @DisplayName("Should build instance with all fields")
        void shouldBuildWithAllFields() {
            Instant now = Instant.now();
            List<TestState> skipped = List.of(TestState.INITIAL);

            StateMachineInstance<TestState, String> built = StateMachineInstance.<TestState, String>builder()
                    .instanceId("id1")
                    .machineId("machine1")
                    .currentState(TestState.PROCESSING)
                    .previousState(TestState.INITIAL)
                    .context("ctx")
                    .status(InstanceStatus.RUNNING)
                    .createdAt(now)
                    .lastTransitionAt(now)
                    .pausedAt(now)
                    .resumedAt(now)
                    .lastInputAt(now)
                    .skippedStates(skipped)
                    .build();

            assertThat(built.getInstanceId()).isEqualTo("id1");
            assertThat(built.getMachineId()).isEqualTo("machine1");
            assertThat(built.getCurrentState()).isEqualTo(TestState.PROCESSING);
            assertThat(built.getPreviousState()).isEqualTo(TestState.INITIAL);
            assertThat(built.getContext()).isEqualTo("ctx");
            assertThat(built.getStatus()).isEqualTo(InstanceStatus.RUNNING);
            assertThat(built.getCreatedAt()).isEqualTo(now);
            assertThat(built.getLastTransitionAt()).isEqualTo(now);
            assertThat(built.getPausedAt()).isEqualTo(now);
            assertThat(built.getResumedAt()).isEqualTo(now);
            assertThat(built.getLastInputAt()).isEqualTo(now);
            assertThat(built.getSkippedStates()).containsExactly(TestState.INITIAL);
        }

        @Test
        @DisplayName("Should have default values")
        void shouldHaveDefaultValues() {
            StateMachineInstance<TestState, String> defaultInstance =
                    StateMachineInstance.<TestState, String>builder().build();

            assertThat(defaultInstance.getStatus()).isEqualTo(InstanceStatus.RUNNING);
            assertThat(defaultInstance.getSkippedStates()).isNotNull().isEmpty();
            assertThat(defaultInstance.getTransitionHistory()).isNotNull().isEmpty();
            assertThat(defaultInstance.isContextDirty()).isFalse();
        }

        @Test
        @DisplayName("Should build with minimal fields")
        void shouldBuildWithMinimalFields() {
            StateMachineInstance<TestState, String> minimal =
                    StateMachineInstance.<TestState, String>builder()
                            .instanceId("min1")
                            .currentState(TestState.INITIAL)
                            .build();

            assertThat(minimal.getInstanceId()).isEqualTo("min1");
            assertThat(minimal.getCurrentState()).isEqualTo(TestState.INITIAL);
            assertThat(minimal.getMachineId()).isNull();
            assertThat(minimal.getContext()).isNull();
        }

        @Test
        @DisplayName("Should build with null instanceId")
        void shouldBuildWithNullInstanceId() {
            StateMachineInstance<TestState, String> nullId =
                    StateMachineInstance.<TestState, String>builder()
                            .instanceId(null)
                            .build();

            assertThat(nullId.getInstanceId()).isNull();
        }

        @Test
        @DisplayName("Should build with empty string instanceId")
        void shouldBuildWithEmptyInstanceId() {
            StateMachineInstance<TestState, String> emptyId =
                    StateMachineInstance.<TestState, String>builder()
                            .instanceId("")
                            .build();

            assertThat(emptyId.getInstanceId()).isEmpty();
        }
    }

    @Nested
    @DisplayName("Transition Record Tests")
    class TransitionRecordTests {

        @Test
        @DisplayName("Should add transition record")
        void shouldAddTransitionRecord() {
            instance.addTransitionRecord(TestState.INITIAL, TestState.PROCESSING, "trans_1");

            assertThat(instance.getTransitionHistory()).hasSize(1);
            StateMachineInstance.TransitionRecord<TestState> record = instance.getTransitionHistory().get(0);
            assertThat(record.getFromState()).isEqualTo(TestState.INITIAL);
            assertThat(record.getToState()).isEqualTo(TestState.PROCESSING);
            assertThat(record.getTransitionId()).isEqualTo("trans_1");
            assertThat(record.getTimestamp()).isNotNull();
        }

        @Test
        @DisplayName("Should add multiple transition records")
        void shouldAddMultipleTransitionRecords() {
            instance.addTransitionRecord(TestState.INITIAL, TestState.PROCESSING, "trans_1");
            instance.addTransitionRecord(TestState.PROCESSING, TestState.COMPLETED, "trans_2");

            assertThat(instance.getTransitionHistory()).hasSize(2);
        }

        @Test
        @DisplayName("Should initialize history if null")
        void shouldInitializeHistoryIfNull() {
            StateMachineInstance<TestState, String> newInstance =
                    new StateMachineInstance<>();
            newInstance.setTransitionHistory(null);

            newInstance.addTransitionRecord(TestState.INITIAL, TestState.PROCESSING, "trans_1");

            assertThat(newInstance.getTransitionHistory()).isNotNull().hasSize(1);
        }

        @Test
        @DisplayName("Should handle null states in transition record")
        void shouldHandleNullStatesInTransitionRecord() {
            instance.addTransitionRecord(null, TestState.PROCESSING, "trans_1");

            StateMachineInstance.TransitionRecord<TestState> record = instance.getTransitionHistory().get(0);
            assertThat(record.getFromState()).isNull();
            assertThat(record.getToState()).isEqualTo(TestState.PROCESSING);
        }

        @Test
        @DisplayName("Should handle null transitionId")
        void shouldHandleNullTransitionId() {
            instance.addTransitionRecord(TestState.INITIAL, TestState.PROCESSING, null);

            StateMachineInstance.TransitionRecord<TestState> record = instance.getTransitionHistory().get(0);
            assertThat(record.getTransitionId()).isNull();
        }
    }

    @Nested
    @DisplayName("Context Dirty Flag Tests")
    class ContextDirtyFlagTests {

        @Test
        @DisplayName("Should mark context as dirty")
        void shouldMarkContextAsDirty() {
            assertThat(instance.isContextDirty()).isFalse();

            instance.markContextDirty();

            assertThat(instance.isContextDirty()).isTrue();
        }

        @Test
        @DisplayName("Should clear context dirty flag")
        void shouldClearContextDirtyFlag() {
            instance.markContextDirty();
            assertThat(instance.isContextDirty()).isTrue();

            instance.clearContextDirty();

            assertThat(instance.isContextDirty()).isFalse();
        }

        @Test
        @DisplayName("Should allow multiple mark operations")
        void shouldAllowMultipleMarkOperations() {
            instance.markContextDirty();
            instance.markContextDirty();

            assertThat(instance.isContextDirty()).isTrue();
        }

        @Test
        @DisplayName("Should allow multiple clear operations")
        void shouldAllowMultipleClearOperations() {
            instance.clearContextDirty();
            instance.clearContextDirty();

            assertThat(instance.isContextDirty()).isFalse();
        }
    }

    @Nested
    @DisplayName("Status Check Tests")
    class StatusCheckTests {

        @Test
        @DisplayName("Should return true for terminal states")
        void shouldReturnTrueForTerminalStates() {
            instance.setStatus(InstanceStatus.COMPLETED);
            assertThat(instance.isTerminal()).isTrue();

            instance.setStatus(InstanceStatus.FAILED);
            assertThat(instance.isTerminal()).isTrue();

            instance.setStatus(InstanceStatus.CANCELLED);
            assertThat(instance.isTerminal()).isTrue();
        }

        @Test
        @DisplayName("Should return false for non-terminal states")
        void shouldReturnFalseForNonTerminalStates() {
            instance.setStatus(InstanceStatus.RUNNING);
            assertThat(instance.isTerminal()).isFalse();

            instance.setStatus(InstanceStatus.PAUSED);
            assertThat(instance.isTerminal()).isFalse();
        }

        @Test
        @DisplayName("Should return true only when running")
        void shouldReturnTrueOnlyWhenRunning() {
            instance.setStatus(InstanceStatus.RUNNING);
            assertThat(instance.isRunning()).isTrue();
        }

        @Test
        @DisplayName("Should return false when not running")
        void shouldReturnFalseWhenNotRunning() {
            instance.setStatus(InstanceStatus.PAUSED);
            assertThat(instance.isRunning()).isFalse();

            instance.setStatus(InstanceStatus.COMPLETED);
            assertThat(instance.isRunning()).isFalse();

            instance.setStatus(InstanceStatus.FAILED);
            assertThat(instance.isRunning()).isFalse();

            instance.setStatus(InstanceStatus.CANCELLED);
            assertThat(instance.isRunning()).isFalse();
        }

        @Test
        @DisplayName("Should handle null status")
        void shouldHandleNullStatus() {
            instance.setStatus(null);
            assertThat(instance.isRunning()).isFalse();
            assertThat(instance.isTerminal()).isFalse();
        }
    }

    @Nested
    @DisplayName("TransitionRecord Inner Class Tests")
    class TransitionRecordInnerClassTests {

        @Test
        @DisplayName("Should build TransitionRecord with all fields")
        void shouldBuildTransitionRecordWithAllFields() {
            Instant now = Instant.now();
            StateMachineInstance.TransitionRecord<TestState> record =
                    StateMachineInstance.TransitionRecord.<TestState>builder()
                            .fromState(TestState.INITIAL)
                            .toState(TestState.PROCESSING)
                            .transitionId("trans_1")
                            .timestamp(now)
                            .reason("test reason")
                            .build();

            assertThat(record.getFromState()).isEqualTo(TestState.INITIAL);
            assertThat(record.getToState()).isEqualTo(TestState.PROCESSING);
            assertThat(record.getTransitionId()).isEqualTo("trans_1");
            assertThat(record.getTimestamp()).isEqualTo(now);
            assertThat(record.getReason()).isEqualTo("test reason");
        }

        @Test
        @DisplayName("Should create TransitionRecord with no-arg constructor")
        void shouldCreateTransitionRecordWithNoArgConstructor() {
            StateMachineInstance.TransitionRecord<TestState> record =
                    new StateMachineInstance.TransitionRecord<>();

            assertThat(record.getFromState()).isNull();
            assertThat(record.getToState()).isNull();
            assertThat(record.getTransitionId()).isNull();
        }

        @Test
        @DisplayName("Should create TransitionRecord with all-arg constructor")
        void shouldCreateTransitionRecordWithAllArgConstructor() {
            Instant now = Instant.now();
            StateMachineInstance.TransitionRecord<TestState> record =
                    new StateMachineInstance.TransitionRecord<>(
                            TestState.INITIAL, TestState.PROCESSING, "trans_1", now, "reason");

            assertThat(record.getFromState()).isEqualTo(TestState.INITIAL);
            assertThat(record.getToState()).isEqualTo(TestState.PROCESSING);
            assertThat(record.getTransitionId()).isEqualTo("trans_1");
            assertThat(record.getTimestamp()).isEqualTo(now);
            assertThat(record.getReason()).isEqualTo("reason");
        }
    }

    @Nested
    @DisplayName("No-Arg Constructor Tests")
    class NoArgConstructorTests {

        @Test
        @DisplayName("Should create instance with no-arg constructor")
        void shouldCreateInstanceWithNoArgConstructor() {
            StateMachineInstance<TestState, String> newInstance = new StateMachineInstance<>();

            assertThat(newInstance.getInstanceId()).isNull();
            assertThat(newInstance.getMachineId()).isNull();
            assertThat(newInstance.getCurrentState()).isNull();
            assertThat(newInstance.getContext()).isNull();
        }
    }

    @Nested
    @DisplayName("All-Arg Constructor Tests")
    class AllArgConstructorTests {

        @Test
        @DisplayName("Should create instance with all-arg constructor")
        void shouldCreateInstanceWithAllArgConstructor() {
            Instant now = Instant.now();
            List<TestState> skipped = new ArrayList<>();
            List<StateMachineInstance.TransitionRecord<TestState>> history = new ArrayList<>();

            StateMachineInstance<TestState, String> newInstance = new StateMachineInstance<>(
                    "id1", "machine1", TestState.PROCESSING, TestState.INITIAL, "ctx",
                    InstanceStatus.RUNNING, now, now, now, now, now, skipped, history, false);

            assertThat(newInstance.getInstanceId()).isEqualTo("id1");
            assertThat(newInstance.getMachineId()).isEqualTo("machine1");
            assertThat(newInstance.getCurrentState()).isEqualTo(TestState.PROCESSING);
            assertThat(newInstance.getPreviousState()).isEqualTo(TestState.INITIAL);
            assertThat(newInstance.getContext()).isEqualTo("ctx");
            assertThat(newInstance.getStatus()).isEqualTo(InstanceStatus.RUNNING);
        }
    }

    @Nested
    @DisplayName("Setter Tests")
    class SetterTests {

        @Test
        @DisplayName("Should set all fields via setters")
        void shouldSetAllFieldsViaSetters() {
            Instant now = Instant.now();

            instance.setInstanceId("new_id");
            instance.setMachineId("new_machine");
            instance.setCurrentState(TestState.COMPLETED);
            instance.setPreviousState(TestState.PROCESSING);
            instance.setContext("new context");
            instance.setStatus(InstanceStatus.COMPLETED);
            instance.setCreatedAt(now);
            instance.setLastTransitionAt(now);
            instance.setPausedAt(now);
            instance.setResumedAt(now);
            instance.setLastInputAt(now);

            assertThat(instance.getInstanceId()).isEqualTo("new_id");
            assertThat(instance.getMachineId()).isEqualTo("new_machine");
            assertThat(instance.getCurrentState()).isEqualTo(TestState.COMPLETED);
            assertThat(instance.getPreviousState()).isEqualTo(TestState.PROCESSING);
            assertThat(instance.getContext()).isEqualTo("new context");
            assertThat(instance.getStatus()).isEqualTo(InstanceStatus.COMPLETED);
            assertThat(instance.getCreatedAt()).isEqualTo(now);
            assertThat(instance.getLastTransitionAt()).isEqualTo(now);
            assertThat(instance.getPausedAt()).isEqualTo(now);
            assertThat(instance.getResumedAt()).isEqualTo(now);
            assertThat(instance.getLastInputAt()).isEqualTo(now);
        }
    }

    @Nested
    @DisplayName("Edge Case Tests")
    class EdgeCaseTests {

        @Test
        @DisplayName("Should handle very long instanceId")
        void shouldHandleVeryLongInstanceId() {
            String longId = "a".repeat(10000);
            instance.setInstanceId(longId);
            assertThat(instance.getInstanceId()).hasSize(10000);
        }

        @Test
        @DisplayName("Should handle special characters in instanceId")
        void shouldHandleSpecialCharactersInInstanceId() {
            String specialId = "test_123!@#$%^&*()_+-=[]{}|;':\",./<>?";
            instance.setInstanceId(specialId);
            assertThat(instance.getInstanceId()).isEqualTo(specialId);
        }

        @Test
        @DisplayName("Should handle empty context")
        void shouldHandleEmptyContext() {
            instance.setContext("");
            assertThat(instance.getContext()).isEmpty();
        }

        @Test
        @DisplayName("Should handle null skippedStates list modification")
        void shouldHandleSkippedStatesModification() {
            List<TestState> skipped = new ArrayList<>();
            skipped.add(TestState.INITIAL);
            instance.setSkippedStates(skipped);

            assertThat(instance.getSkippedStates()).containsExactly(TestState.INITIAL);

            skipped.add(TestState.PROCESSING);
            assertThat(instance.getSkippedStates()).hasSize(2);
        }
    }
}
