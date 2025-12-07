package merak.fsm.action;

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
 * Comprehensive unit tests for ActionResult
 */
@DisplayName("ActionResult Tests")
class ActionResultTest {

    @Nested
    @DisplayName("Success Factory Method Tests")
    class SuccessFactoryMethodTests {

        @Test
        @DisplayName("Should create success result without outputs")
        void shouldCreateSuccessResultWithoutOutputs() {
            ActionResult result = ActionResult.success();

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.getOutputs()).isNotNull().isEmpty();
            assertThat(result.getContextUpdates()).isNotNull().isEmpty();
            assertThat(result.getErrorMessage()).isNull();
            assertThat(result.getException()).isNull();
            assertThat(result.isSkipRemaining()).isFalse();
        }

        @Test
        @DisplayName("Should create success result with outputs")
        void shouldCreateSuccessResultWithOutputs() {
            List<String> outputs = List.of("output1", "output2", "output3");

            ActionResult result = ActionResult.success(outputs);

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.getOutputs()).containsExactly("output1", "output2", "output3");
        }

        @Test
        @DisplayName("Should create success result with null outputs")
        void shouldCreateSuccessResultWithNullOutputs() {
            ActionResult result = ActionResult.success(null);

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.getOutputs()).isNotNull().isEmpty();
        }

        @Test
        @DisplayName("Should create success result with empty outputs")
        void shouldCreateSuccessResultWithEmptyOutputs() {
            ActionResult result = ActionResult.success(new ArrayList<>());

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.getOutputs()).isEmpty();
        }
    }

    @Nested
    @DisplayName("SuccessWithUpdates Factory Method Tests")
    class SuccessWithUpdatesFactoryMethodTests {

        @Test
        @DisplayName("Should create success result with context updates")
        void shouldCreateSuccessResultWithContextUpdates() {
            Map<String, Object> updates = new HashMap<>();
            updates.put("key1", "value1");
            updates.put("key2", 123);
            updates.put("key3", true);

            ActionResult result = ActionResult.successWithUpdates(updates);

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.getContextUpdates())
                    .containsEntry("key1", "value1")
                    .containsEntry("key2", 123)
                    .containsEntry("key3", true);
        }

        @Test
        @DisplayName("Should create success result with null updates")
        void shouldCreateSuccessResultWithNullUpdates() {
            ActionResult result = ActionResult.successWithUpdates(null);

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.getContextUpdates()).isNotNull().isEmpty();
        }

        @Test
        @DisplayName("Should create success result with empty updates")
        void shouldCreateSuccessResultWithEmptyUpdates() {
            ActionResult result = ActionResult.successWithUpdates(new HashMap<>());

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.getContextUpdates()).isEmpty();
        }
    }

    @Nested
    @DisplayName("Fail Factory Method Tests")
    class FailFactoryMethodTests {

        @Test
        @DisplayName("Should create fail result with message")
        void shouldCreateFailResultWithMessage() {
            ActionResult result = ActionResult.fail("Something went wrong");

            assertThat(result.isSuccess()).isFalse();
            assertThat(result.getErrorMessage()).isEqualTo("Something went wrong");
            assertThat(result.getException()).isNull();
        }

        @Test
        @DisplayName("Should create fail result with message and exception")
        void shouldCreateFailResultWithMessageAndException() {
            RuntimeException exception = new RuntimeException("Root cause");

            ActionResult result = ActionResult.fail("Operation failed", exception);

            assertThat(result.isSuccess()).isFalse();
            assertThat(result.getErrorMessage()).isEqualTo("Operation failed");
            assertThat(result.getException()).isEqualTo(exception);
        }

        @Test
        @DisplayName("Should create fail result with null message")
        void shouldCreateFailResultWithNullMessage() {
            ActionResult result = ActionResult.fail(null);

            assertThat(result.isSuccess()).isFalse();
            assertThat(result.getErrorMessage()).isNull();
        }

        @Test
        @DisplayName("Should create fail result with empty message")
        void shouldCreateFailResultWithEmptyMessage() {
            ActionResult result = ActionResult.fail("");

            assertThat(result.isSuccess()).isFalse();
            assertThat(result.getErrorMessage()).isEmpty();
        }

        @Test
        @DisplayName("Should create fail result with null exception")
        void shouldCreateFailResultWithNullException() {
            ActionResult result = ActionResult.fail("Error", null);

            assertThat(result.isSuccess()).isFalse();
            assertThat(result.getErrorMessage()).isEqualTo("Error");
            assertThat(result.getException()).isNull();
        }
    }

    @Nested
    @DisplayName("Skip Factory Method Tests")
    class SkipFactoryMethodTests {

        @Test
        @DisplayName("Should create skip result")
        void shouldCreateSkipResult() {
            ActionResult result = ActionResult.skip("Skipping due to condition");

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.isSkipRemaining()).isTrue();
            assertThat(result.getErrorMessage()).isEqualTo("Skipping due to condition");
        }

        @Test
        @DisplayName("Should create skip result with null reason")
        void shouldCreateSkipResultWithNullReason() {
            ActionResult result = ActionResult.skip(null);

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.isSkipRemaining()).isTrue();
            assertThat(result.getErrorMessage()).isNull();
        }

        @Test
        @DisplayName("Should create skip result with empty reason")
        void shouldCreateSkipResultWithEmptyReason() {
            ActionResult result = ActionResult.skip("");

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.isSkipRemaining()).isTrue();
            assertThat(result.getErrorMessage()).isEmpty();
        }
    }

    @Nested
    @DisplayName("Builder Tests")
    class BuilderTests {

        @Test
        @DisplayName("Should build with all fields")
        void shouldBuildWithAllFields() {
            List<String> outputs = List.of("out1", "out2");
            Map<String, Object> updates = Map.of("key", "value");
            RuntimeException exception = new RuntimeException("test");

            ActionResult result = ActionResult.builder()
                    .success(true)
                    .outputs(outputs)
                    .contextUpdates(updates)
                    .errorMessage("warning")
                    .exception(exception)
                    .skipRemaining(true)
                    .build();

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.getOutputs()).containsExactly("out1", "out2");
            assertThat(result.getContextUpdates()).containsEntry("key", "value");
            assertThat(result.getErrorMessage()).isEqualTo("warning");
            assertThat(result.getException()).isEqualTo(exception);
            assertThat(result.isSkipRemaining()).isTrue();
        }

        @Test
        @DisplayName("Should have default values")
        void shouldHaveDefaultValues() {
            ActionResult result = ActionResult.builder().build();

            assertThat(result.isSuccess()).isFalse();
            assertThat(result.getOutputs()).isNotNull();
            assertThat(result.getContextUpdates()).isNotNull();
            assertThat(result.isSkipRemaining()).isFalse();
        }
    }

    @Nested
    @DisplayName("No-Arg Constructor Tests")
    class NoArgConstructorTests {

        @Test
        @DisplayName("Should create instance with no-arg constructor")
        void shouldCreateInstanceWithNoArgConstructor() {
            ActionResult result = new ActionResult();

            // Lombok's @NoArgsConstructor creates instance with default/null fields
            // boolean defaults to false
            assertThat(result.isSuccess()).isFalse();
            assertThat(result.isSkipRemaining()).isFalse();
            assertThat(result.getErrorMessage()).isNull();
            assertThat(result.getException()).isNull();
        }
    }

    @Nested
    @DisplayName("All-Arg Constructor Tests")
    class AllArgConstructorTests {

        @Test
        @DisplayName("Should create instance with all-arg constructor")
        void shouldCreateInstanceWithAllArgConstructor() {
            List<String> outputs = new ArrayList<>();
            Map<String, Object> updates = new HashMap<>();
            RuntimeException exception = new RuntimeException();

            ActionResult result = new ActionResult(true, outputs, updates, "msg", exception, true);

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.getOutputs()).isSameAs(outputs);
            assertThat(result.getContextUpdates()).isSameAs(updates);
            assertThat(result.getErrorMessage()).isEqualTo("msg");
            assertThat(result.getException()).isSameAs(exception);
            assertThat(result.isSkipRemaining()).isTrue();
        }
    }

    @Nested
    @DisplayName("Setter Tests")
    class SetterTests {

        @Test
        @DisplayName("Should set all fields via setters")
        void shouldSetAllFieldsViaSetters() {
            ActionResult result = new ActionResult();
            List<String> outputs = List.of("out");
            Map<String, Object> updates = Map.of("k", "v");
            RuntimeException exception = new RuntimeException();

            result.setSuccess(true);
            result.setOutputs(new ArrayList<>(outputs));
            result.setContextUpdates(new HashMap<>(updates));
            result.setErrorMessage("error");
            result.setException(exception);
            result.setSkipRemaining(true);

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.getOutputs()).containsExactly("out");
            assertThat(result.getContextUpdates()).containsEntry("k", "v");
            assertThat(result.getErrorMessage()).isEqualTo("error");
            assertThat(result.getException()).isSameAs(exception);
            assertThat(result.isSkipRemaining()).isTrue();
        }
    }

    @Nested
    @DisplayName("Edge Case Tests")
    class EdgeCaseTests {

        @Test
        @DisplayName("Should handle very long error message")
        void shouldHandleVeryLongErrorMessage() {
            String longMessage = "e".repeat(100000);
            ActionResult result = ActionResult.fail(longMessage);

            assertThat(result.getErrorMessage()).hasSize(100000);
        }

        @Test
        @DisplayName("Should handle very long output")
        void shouldHandleVeryLongOutput() {
            String longOutput = "o".repeat(100000);
            ActionResult result = ActionResult.success(List.of(longOutput));

            assertThat(result.getOutputs().get(0)).hasSize(100000);
        }

        @Test
        @DisplayName("Should handle large number of outputs")
        void shouldHandleLargeNumberOfOutputs() {
            List<String> manyOutputs = new ArrayList<>();
            for (int i = 0; i < 10000; i++) {
                manyOutputs.add("output_" + i);
            }

            ActionResult result = ActionResult.success(manyOutputs);

            assertThat(result.getOutputs()).hasSize(10000);
        }

        @Test
        @DisplayName("Should handle large number of context updates")
        void shouldHandleLargeNumberOfContextUpdates() {
            Map<String, Object> manyUpdates = new HashMap<>();
            for (int i = 0; i < 10000; i++) {
                manyUpdates.put("key_" + i, "value_" + i);
            }

            ActionResult result = ActionResult.successWithUpdates(manyUpdates);

            assertThat(result.getContextUpdates()).hasSize(10000);
        }

        @Test
        @DisplayName("Should handle special characters in outputs")
        void shouldHandleSpecialCharactersInOutputs() {
            String specialOutput = "Test\n\t\r\0Special!@#$%^&*(){}[]|\\;':\"<>,.?/`~";
            ActionResult result = ActionResult.success(List.of(specialOutput));

            assertThat(result.getOutputs()).containsExactly(specialOutput);
        }

        @Test
        @DisplayName("Should handle unicode in outputs")
        void shouldHandleUnicodeInOutputs() {
            String unicodeOutput = "你好世界 🎉 مرحبا العالم 🌍 こんにちは";
            ActionResult result = ActionResult.success(List.of(unicodeOutput));

            assertThat(result.getOutputs()).containsExactly(unicodeOutput);
        }

        @Test
        @DisplayName("Should handle nested exception")
        void shouldHandleNestedException() {
            RuntimeException cause = new RuntimeException("Root cause");
            RuntimeException wrapper = new RuntimeException("Wrapper", cause);

            ActionResult result = ActionResult.fail("Error with nested cause", wrapper);

            assertThat(result.getException()).isEqualTo(wrapper);
            assertThat(result.getException().getCause()).isEqualTo(cause);
        }

        @Test
        @DisplayName("Should handle null values in outputs list")
        void shouldHandleNullValuesInOutputsList() {
            List<String> outputsWithNull = new ArrayList<>();
            outputsWithNull.add("out1");
            outputsWithNull.add(null);
            outputsWithNull.add("out2");

            ActionResult result = ActionResult.success(outputsWithNull);

            assertThat(result.getOutputs()).containsExactly("out1", null, "out2");
        }

        @Test
        @DisplayName("Should handle null values in context updates")
        void shouldHandleNullValuesInContextUpdates() {
            Map<String, Object> updatesWithNull = new HashMap<>();
            updatesWithNull.put("key1", "value1");
            updatesWithNull.put("key2", null);

            ActionResult result = ActionResult.successWithUpdates(updatesWithNull);

            assertThat(result.getContextUpdates())
                    .containsEntry("key1", "value1")
                    .containsEntry("key2", null);
        }
    }

    @Nested
    @DisplayName("Mutable Collections Tests")
    class MutableCollectionsTests {

        @Test
        @DisplayName("Should allow modification of outputs list")
        void shouldAllowModificationOfOutputsList() {
            List<String> mutableOutputs = new ArrayList<>();
            mutableOutputs.add("initial");

            ActionResult result = ActionResult.builder()
                    .success(true)
                    .outputs(mutableOutputs)
                    .build();

            mutableOutputs.add("added");

            assertThat(result.getOutputs()).containsExactly("initial", "added");
        }

        @Test
        @DisplayName("Should allow modification of context updates map")
        void shouldAllowModificationOfContextUpdatesMap() {
            Map<String, Object> mutableUpdates = new HashMap<>();
            mutableUpdates.put("initial", "value");

            ActionResult result = ActionResult.builder()
                    .success(true)
                    .contextUpdates(mutableUpdates)
                    .build();

            mutableUpdates.put("added", "newValue");

            assertThat(result.getContextUpdates())
                    .containsEntry("initial", "value")
                    .containsEntry("added", "newValue");
        }
    }
}
