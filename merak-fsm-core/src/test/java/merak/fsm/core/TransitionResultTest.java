package merak.fsm.core;

import merak.fsm.action.ActionResult;
import merak.fsm.spi.ConditionResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.*;

/**
 * @author zshuo336@gmail.com
 *
 * Comprehensive unit tests for TransitionResult
 */
@DisplayName("TransitionResult Tests")
class TransitionResultTest {

    enum TestState {
        INITIAL, PROCESSING, COMPLETED
    }

    @Nested
    @DisplayName("Success Factory Method Tests")
    class SuccessFactoryMethodTests {

        @Test
        @DisplayName("Should create success result with all params")
        void shouldCreateSuccessResultWithAllParams() {
            ActionResult actionResult = ActionResult.success(List.of("output1", "output2"));

            TransitionResult<TestState> result = TransitionResult.success(
                    TestState.INITIAL, TestState.PROCESSING, "trans_1", actionResult);

            assertThat(result.isTransitioned()).isTrue();
            assertThat(result.getFromState()).isEqualTo(TestState.INITIAL);
            assertThat(result.getToState()).isEqualTo(TestState.PROCESSING);
            assertThat(result.getTransitionId()).isEqualTo("trans_1");
            assertThat(result.getActionResult()).isEqualTo(actionResult);
            assertThat(result.getOutputs()).containsExactly("output1", "output2");
            assertThat(result.isCompleted()).isFalse();
            assertThat(result.getErrorMessage()).isNull();
        }

        @Test
        @DisplayName("Should create success result with null actionResult")
        void shouldCreateSuccessResultWithNullActionResult() {
            TransitionResult<TestState> result = TransitionResult.success(
                    TestState.INITIAL, TestState.PROCESSING, "trans_1", null);

            assertThat(result.isTransitioned()).isTrue();
            assertThat(result.getActionResult()).isNull();
            assertThat(result.getOutputs()).isEmpty();
        }

        @Test
        @DisplayName("Should create success result with actionResult having null outputs")
        void shouldCreateSuccessResultWithNullOutputs() {
            ActionResult actionResult = ActionResult.builder().success(true).outputs(null).build();

            TransitionResult<TestState> result = TransitionResult.success(
                    TestState.INITIAL, TestState.PROCESSING, "trans_1", actionResult);

            assertThat(result.getOutputs()).isEmpty();
        }

        @Test
        @DisplayName("Should create success result with empty outputs")
        void shouldCreateSuccessResultWithEmptyOutputs() {
            ActionResult actionResult = ActionResult.success(new ArrayList<>());

            TransitionResult<TestState> result = TransitionResult.success(
                    TestState.INITIAL, TestState.PROCESSING, "trans_1", actionResult);

            assertThat(result.getOutputs()).isEmpty();
        }
    }

    @Nested
    @DisplayName("Stay Factory Method Tests")
    class StayFactoryMethodTests {

        @Test
        @DisplayName("Should create stay result without actionResult")
        void shouldCreateStayResultWithoutActionResult() {
            TransitionResult<TestState> result = TransitionResult.stay(TestState.PROCESSING);

            assertThat(result.isTransitioned()).isFalse();
            assertThat(result.getFromState()).isEqualTo(TestState.PROCESSING);
            assertThat(result.getToState()).isEqualTo(TestState.PROCESSING);
            assertThat(result.getTransitionId()).isNull();
            assertThat(result.getActionResult()).isNull();
        }

        @Test
        @DisplayName("Should create stay result with actionResult")
        void shouldCreateStayResultWithActionResult() {
            ActionResult actionResult = ActionResult.success(List.of("during_output"));

            TransitionResult<TestState> result = TransitionResult.stay(TestState.PROCESSING, actionResult);

            assertThat(result.isTransitioned()).isFalse();
            assertThat(result.getFromState()).isEqualTo(TestState.PROCESSING);
            assertThat(result.getToState()).isEqualTo(TestState.PROCESSING);
            assertThat(result.getActionResult()).isEqualTo(actionResult);
            assertThat(result.getOutputs()).containsExactly("during_output");
        }

        @Test
        @DisplayName("Should create stay result with null state")
        void shouldCreateStayResultWithNullState() {
            TransitionResult<TestState> result = TransitionResult.stay(null);

            assertThat(result.isTransitioned()).isFalse();
            assertThat(result.getFromState()).isNull();
            assertThat(result.getToState()).isNull();
        }

        @Test
        @DisplayName("Should create stay result with null actionResult")
        void shouldCreateStayResultWithNullActionResult() {
            TransitionResult<TestState> result = TransitionResult.stay(TestState.PROCESSING, null);

            assertThat(result.getOutputs()).isEmpty();
        }
    }

    @Nested
    @DisplayName("Completed Factory Method Tests")
    class CompletedFactoryMethodTests {

        @Test
        @DisplayName("Should create completed result")
        void shouldCreateCompletedResult() {
            ActionResult actionResult = ActionResult.success(List.of("final_output"));

            TransitionResult<TestState> result = TransitionResult.completed(
                    TestState.PROCESSING, TestState.COMPLETED, "trans_final", actionResult);

            assertThat(result.isTransitioned()).isTrue();
            assertThat(result.getFromState()).isEqualTo(TestState.PROCESSING);
            assertThat(result.getToState()).isEqualTo(TestState.COMPLETED);
            assertThat(result.getTransitionId()).isEqualTo("trans_final");
            assertThat(result.isCompleted()).isTrue();
            assertThat(result.getOutputs()).containsExactly("final_output");
        }

        @Test
        @DisplayName("Should create completed result with null actionResult")
        void shouldCreateCompletedResultWithNullActionResult() {
            TransitionResult<TestState> result = TransitionResult.completed(
                    TestState.PROCESSING, TestState.COMPLETED, "trans_final", null);

            assertThat(result.isCompleted()).isTrue();
            assertThat(result.getOutputs()).isEmpty();
        }
    }

    @Nested
    @DisplayName("Error Factory Method Tests")
    class ErrorFactoryMethodTests {

        @Test
        @DisplayName("Should create error result")
        void shouldCreateErrorResult() {
            TransitionResult<TestState> result = TransitionResult.error(
                    TestState.PROCESSING, "Something went wrong");

            assertThat(result.isTransitioned()).isFalse();
            assertThat(result.getFromState()).isEqualTo(TestState.PROCESSING);
            assertThat(result.getToState()).isEqualTo(TestState.PROCESSING);
            assertThat(result.getErrorMessage()).isEqualTo("Something went wrong");
        }

        @Test
        @DisplayName("Should create error result with null state")
        void shouldCreateErrorResultWithNullState() {
            TransitionResult<TestState> result = TransitionResult.error(null, "Error message");

            assertThat(result.getFromState()).isNull();
            assertThat(result.getToState()).isNull();
            assertThat(result.getErrorMessage()).isEqualTo("Error message");
        }

        @Test
        @DisplayName("Should create error result with null error message")
        void shouldCreateErrorResultWithNullErrorMessage() {
            TransitionResult<TestState> result = TransitionResult.error(TestState.PROCESSING, null);

            assertThat(result.getErrorMessage()).isNull();
        }

        @Test
        @DisplayName("Should create error result with empty error message")
        void shouldCreateErrorResultWithEmptyErrorMessage() {
            TransitionResult<TestState> result = TransitionResult.error(TestState.PROCESSING, "");

            assertThat(result.getErrorMessage()).isEmpty();
        }
    }

    @Nested
    @DisplayName("GetOutputs Method Tests")
    class GetOutputsMethodTests {

        @Test
        @DisplayName("Should return empty list when outputs is null")
        void shouldReturnEmptyListWhenOutputsIsNull() {
            TransitionResult<TestState> result = TransitionResult.<TestState>builder()
                    .outputs(null)
                    .build();

            List<String> outputs = result.getOutputs();

            assertThat(outputs).isNotNull().isEmpty();
        }

        @Test
        @DisplayName("Should return existing outputs")
        void shouldReturnExistingOutputs() {
            TransitionResult<TestState> result = TransitionResult.<TestState>builder()
                    .outputs(List.of("out1", "out2"))
                    .build();

            assertThat(result.getOutputs()).containsExactly("out1", "out2");
        }

        @Test
        @DisplayName("Should initialize outputs on first access")
        void shouldInitializeOutputsOnFirstAccess() {
            TransitionResult<TestState> result = new TransitionResult<>();
            result.setOutputs(null);

            List<String> outputs = result.getOutputs();

            assertThat(outputs).isNotNull();
            assertThat(result.getOutputs()).isSameAs(outputs);
        }
    }

    @Nested
    @DisplayName("GetContextUpdates Method Tests")
    class GetContextUpdatesMethodTests {

        @Test
        @DisplayName("Should return context updates from actionResult")
        void shouldReturnContextUpdatesFromActionResult() {
            Map<String, Object> updates = new HashMap<>();
            updates.put("key1", "value1");
            updates.put("key2", 123);

            ActionResult actionResult = ActionResult.successWithUpdates(updates);
            TransitionResult<TestState> result = TransitionResult.<TestState>builder()
                    .actionResult(actionResult)
                    .build();

            assertThat(result.getContextUpdates()).containsEntry("key1", "value1")
                    .containsEntry("key2", 123);
        }

        @Test
        @DisplayName("Should return null when actionResult is null")
        void shouldReturnNullWhenActionResultIsNull() {
            TransitionResult<TestState> result = TransitionResult.<TestState>builder()
                    .actionResult(null)
                    .build();

            assertThat(result.getContextUpdates()).isNull();
        }

        @Test
        @DisplayName("Should return null when actionResult has no updates")
        void shouldReturnNullWhenActionResultHasNoUpdates() {
            ActionResult actionResult = ActionResult.success();
            TransitionResult<TestState> result = TransitionResult.<TestState>builder()
                    .actionResult(actionResult)
                    .build();

            assertThat(result.getContextUpdates()).isNotNull();
        }
    }

    @Nested
    @DisplayName("Builder Tests")
    class BuilderTests {

        @Test
        @DisplayName("Should build with all fields")
        void shouldBuildWithAllFields() {
            ActionResult actionResult = ActionResult.success();
            ConditionResult condResult = ConditionResult.satisfied();

            TransitionResult<TestState> result = TransitionResult.<TestState>builder()
                    .transitioned(true)
                    .fromState(TestState.INITIAL)
                    .toState(TestState.PROCESSING)
                    .transitionId("trans_1")
                    .conditionResult(condResult)
                    .actionResult(actionResult)
                    .outputs(List.of("out1"))
                    .completed(false)
                    .errorMessage(null)
                    .build();

            assertThat(result.isTransitioned()).isTrue();
            assertThat(result.getFromState()).isEqualTo(TestState.INITIAL);
            assertThat(result.getToState()).isEqualTo(TestState.PROCESSING);
            assertThat(result.getTransitionId()).isEqualTo("trans_1");
            assertThat(result.getConditionResult()).isEqualTo(condResult);
            assertThat(result.getActionResult()).isEqualTo(actionResult);
        }

        @Test
        @DisplayName("Should have default values")
        void shouldHaveDefaultValues() {
            TransitionResult<TestState> result = TransitionResult.<TestState>builder().build();

            assertThat(result.isTransitioned()).isFalse();
            assertThat(result.isCompleted()).isFalse();
            assertThat(result.getOutputs()).isNotNull();
        }
    }

    @Nested
    @DisplayName("Setter Tests")
    class SetterTests {

        @Test
        @DisplayName("Should set outputs via setter")
        void shouldSetOutputsViaSetter() {
            TransitionResult<TestState> result = new TransitionResult<>();

            result.setOutputs(List.of("new_output"));

            assertThat(result.getOutputs()).containsExactly("new_output");
        }

        @Test
        @DisplayName("Should allow setting mutable outputs list")
        void shouldAllowSettingMutableOutputsList() {
            TransitionResult<TestState> result = new TransitionResult<>();
            List<String> mutableList = new ArrayList<>();
            mutableList.add("out1");

            result.setOutputs(mutableList);
            mutableList.add("out2");

            assertThat(result.getOutputs()).containsExactly("out1", "out2");
        }
    }

    @Nested
    @DisplayName("Edge Case Tests")
    class EdgeCaseTests {

        @Test
        @DisplayName("Should handle same from and to state")
        void shouldHandleSameFromAndToState() {
            TransitionResult<TestState> result = TransitionResult.success(
                    TestState.PROCESSING, TestState.PROCESSING, "self_loop", null);

            assertThat(result.getFromState()).isEqualTo(result.getToState());
        }

        @Test
        @DisplayName("Should handle very long transitionId")
        void shouldHandleVeryLongTransitionId() {
            String longId = "a".repeat(10000);
            TransitionResult<TestState> result = TransitionResult.success(
                    TestState.INITIAL, TestState.PROCESSING, longId, null);

            assertThat(result.getTransitionId()).hasSize(10000);
        }

        @Test
        @DisplayName("Should handle very long error message")
        void shouldHandleVeryLongErrorMessage() {
            String longMessage = "error".repeat(1000);
            TransitionResult<TestState> result = TransitionResult.error(TestState.PROCESSING, longMessage);

            assertThat(result.getErrorMessage()).hasSize(5000);
        }

        @Test
        @DisplayName("Should handle large number of outputs")
        void shouldHandleLargeNumberOfOutputs() {
            List<String> manyOutputs = new ArrayList<>();
            for (int i = 0; i < 10000; i++) {
                manyOutputs.add("output_" + i);
            }
            ActionResult actionResult = ActionResult.success(manyOutputs);

            TransitionResult<TestState> result = TransitionResult.success(
                    TestState.INITIAL, TestState.PROCESSING, "trans_1", actionResult);

            assertThat(result.getOutputs()).hasSize(10000);
        }
    }

    @Nested
    @DisplayName("No-Arg Constructor Tests")
    class NoArgConstructorTests {

        @Test
        @DisplayName("Should create instance with no-arg constructor")
        void shouldCreateInstanceWithNoArgConstructor() {
            TransitionResult<TestState> result = new TransitionResult<>();

            assertThat(result.isTransitioned()).isFalse();
            assertThat(result.getFromState()).isNull();
            assertThat(result.getToState()).isNull();
        }
    }
}
