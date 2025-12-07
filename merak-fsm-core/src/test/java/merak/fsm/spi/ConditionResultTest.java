package merak.fsm.spi;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.*;

/**
 * @author zshuo336@gmail.com
 *
 * Comprehensive unit tests for ConditionResult
 */
@DisplayName("ConditionResult Tests")
class ConditionResultTest {

    @Nested
    @DisplayName("Satisfied Factory Method Tests")
    class SatisfiedFactoryMethodTests {

        @Test
        @DisplayName("Should create satisfied result")
        void shouldCreateSatisfiedResult() {
            ConditionResult result = ConditionResult.satisfied();

            assertThat(result.isSatisfied()).isTrue();
            assertThat(result.getConfidence()).isEqualTo(1.0);
            assertThat(result.getMatchedBranch()).isNull();
            assertThat(result.getExtractedData()).isNull();
            assertThat(result.getReason()).isNull();
        }

        @Test
        @DisplayName("Should create multiple independent satisfied results")
        void shouldCreateMultipleIndependentSatisfiedResults() {
            ConditionResult r1 = ConditionResult.satisfied();
            ConditionResult r2 = ConditionResult.satisfied();

            assertThat(r1).isNotSameAs(r2);
            assertThat(r1.isSatisfied()).isTrue();
            assertThat(r2.isSatisfied()).isTrue();
        }
    }

    @Nested
    @DisplayName("NotSatisfied Factory Method Tests")
    class NotSatisfiedFactoryMethodTests {

        @Test
        @DisplayName("Should create not satisfied result with reason")
        void shouldCreateNotSatisfiedResultWithReason() {
            ConditionResult result = ConditionResult.notSatisfied("Condition not met");

            assertThat(result.isSatisfied()).isFalse();
            assertThat(result.getConfidence()).isEqualTo(0.0);
            assertThat(result.getReason()).isEqualTo("Condition not met");
        }

        @Test
        @DisplayName("Should create not satisfied result with null reason")
        void shouldCreateNotSatisfiedResultWithNullReason() {
            ConditionResult result = ConditionResult.notSatisfied(null);

            assertThat(result.isSatisfied()).isFalse();
            assertThat(result.getReason()).isNull();
        }

        @Test
        @DisplayName("Should create not satisfied result with empty reason")
        void shouldCreateNotSatisfiedResultWithEmptyReason() {
            ConditionResult result = ConditionResult.notSatisfied("");

            assertThat(result.isSatisfied()).isFalse();
            assertThat(result.getReason()).isEmpty();
        }
    }

    @Nested
    @DisplayName("WithBranch Factory Method Tests")
    class WithBranchFactoryMethodTests {

        @Test
        @DisplayName("Should create result with branch and data")
        void shouldCreateResultWithBranchAndData() {
            Map<String, Object> data = new HashMap<>();
            data.put("mode", "FAST");
            data.put("confidence", 0.95);

            ConditionResult result = ConditionResult.withBranch("mode_branch", data);

            assertThat(result.isSatisfied()).isTrue();
            assertThat(result.getConfidence()).isEqualTo(1.0);
            assertThat(result.getMatchedBranch()).isEqualTo("mode_branch");
            assertThat(result.getExtractedData()).containsEntry("mode", "FAST");
            assertThat(result.getExtractedData()).containsEntry("confidence", 0.95);
        }

        @Test
        @DisplayName("Should create result with null branch")
        void shouldCreateResultWithNullBranch() {
            ConditionResult result = ConditionResult.withBranch(null, Map.of("key", "value"));

            assertThat(result.isSatisfied()).isTrue();
            assertThat(result.getMatchedBranch()).isNull();
        }

        @Test
        @DisplayName("Should create result with null data")
        void shouldCreateResultWithNullData() {
            ConditionResult result = ConditionResult.withBranch("branch", null);

            assertThat(result.isSatisfied()).isTrue();
            assertThat(result.getMatchedBranch()).isEqualTo("branch");
            assertThat(result.getExtractedData()).isNull();
        }

        @Test
        @DisplayName("Should create result with empty data")
        void shouldCreateResultWithEmptyData() {
            ConditionResult result = ConditionResult.withBranch("branch", new HashMap<>());

            assertThat(result.getExtractedData()).isEmpty();
        }
    }

    @Nested
    @DisplayName("Builder Tests")
    class BuilderTests {

        @Test
        @DisplayName("Should build with all fields")
        void shouldBuildWithAllFields() {
            Map<String, Object> data = Map.of("key", "value");

            ConditionResult result = ConditionResult.builder()
                    .satisfied(true)
                    .confidence(0.85)
                    .matchedBranch("custom_branch")
                    .extractedData(data)
                    .reason("Custom reason")
                    .build();

            assertThat(result.isSatisfied()).isTrue();
            assertThat(result.getConfidence()).isEqualTo(0.85);
            assertThat(result.getMatchedBranch()).isEqualTo("custom_branch");
            assertThat(result.getExtractedData()).containsEntry("key", "value");
            assertThat(result.getReason()).isEqualTo("Custom reason");
        }

        @Test
        @DisplayName("Should have default values")
        void shouldHaveDefaultValues() {
            ConditionResult result = ConditionResult.builder().build();

            assertThat(result.isSatisfied()).isFalse();
            assertThat(result.getConfidence()).isEqualTo(0.0);
        }
    }

    @Nested
    @DisplayName("No-Arg Constructor Tests")
    class NoArgConstructorTests {

        @Test
        @DisplayName("Should create instance with no-arg constructor")
        void shouldCreateInstanceWithNoArgConstructor() {
            ConditionResult result = new ConditionResult();

            assertThat(result.isSatisfied()).isFalse();
            assertThat(result.getConfidence()).isEqualTo(0.0);
            assertThat(result.getMatchedBranch()).isNull();
        }
    }

    @Nested
    @DisplayName("All-Arg Constructor Tests")
    class AllArgConstructorTests {

        @Test
        @DisplayName("Should create instance with all-arg constructor")
        void shouldCreateInstanceWithAllArgConstructor() {
            Map<String, Object> data = Map.of("test", true);

            ConditionResult result = new ConditionResult(true, 0.99, "branch", data, "reason");

            assertThat(result.isSatisfied()).isTrue();
            assertThat(result.getConfidence()).isEqualTo(0.99);
            assertThat(result.getMatchedBranch()).isEqualTo("branch");
            assertThat(result.getExtractedData()).containsEntry("test", true);
            assertThat(result.getReason()).isEqualTo("reason");
        }
    }

    @Nested
    @DisplayName("Setter Tests")
    class SetterTests {

        @Test
        @DisplayName("Should set all fields via setters")
        void shouldSetAllFieldsViaSetters() {
            ConditionResult result = new ConditionResult();
            Map<String, Object> data = new HashMap<>();
            data.put("dynamic", "value");

            result.setSatisfied(true);
            result.setConfidence(0.75);
            result.setMatchedBranch("dynamic_branch");
            result.setExtractedData(data);
            result.setReason("Dynamic reason");

            assertThat(result.isSatisfied()).isTrue();
            assertThat(result.getConfidence()).isEqualTo(0.75);
            assertThat(result.getMatchedBranch()).isEqualTo("dynamic_branch");
            assertThat(result.getExtractedData()).containsEntry("dynamic", "value");
            assertThat(result.getReason()).isEqualTo("Dynamic reason");
        }
    }

    @Nested
    @DisplayName("Edge Case Tests")
    class EdgeCaseTests {

        @Test
        @DisplayName("Should handle confidence below 0")
        void shouldHandleConfidenceBelowZero() {
            ConditionResult result = ConditionResult.builder()
                    .confidence(-0.5)
                    .build();

            assertThat(result.getConfidence()).isEqualTo(-0.5);
        }

        @Test
        @DisplayName("Should handle confidence above 1")
        void shouldHandleConfidenceAboveOne() {
            ConditionResult result = ConditionResult.builder()
                    .confidence(1.5)
                    .build();

            assertThat(result.getConfidence()).isEqualTo(1.5);
        }

        @Test
        @DisplayName("Should handle very long branch name")
        void shouldHandleVeryLongBranchName() {
            String longBranch = "branch_".repeat(1000);

            ConditionResult result = ConditionResult.withBranch(longBranch, null);

            assertThat(result.getMatchedBranch()).hasSize(7000);
        }

        @Test
        @DisplayName("Should handle very long reason")
        void shouldHandleVeryLongReason() {
            String longReason = "r".repeat(10000);

            ConditionResult result = ConditionResult.notSatisfied(longReason);

            assertThat(result.getReason()).hasSize(10000);
        }

        @Test
        @DisplayName("Should handle large extracted data map")
        void shouldHandleLargeExtractedDataMap() {
            Map<String, Object> largeData = new HashMap<>();
            for (int i = 0; i < 1000; i++) {
                largeData.put("key_" + i, "value_" + i);
            }

            ConditionResult result = ConditionResult.withBranch("branch", largeData);

            assertThat(result.getExtractedData()).hasSize(1000);
        }

        @Test
        @DisplayName("Should handle special characters in branch name")
        void shouldHandleSpecialCharactersInBranchName() {
            String specialBranch = "branch!@#$%^&*()_+-=[]{}|;':\",./<>?";

            ConditionResult result = ConditionResult.withBranch(specialBranch, null);

            assertThat(result.getMatchedBranch()).isEqualTo(specialBranch);
        }
    }
}
