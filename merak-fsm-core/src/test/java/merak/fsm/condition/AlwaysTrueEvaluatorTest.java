package merak.fsm.condition;

import merak.fsm.definition.ConditionDefinition;
import merak.fsm.spi.ConditionResult;
import merak.fsm.spi.ConditionType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.*;

/**
 * @author zshuo336@gmail.com
 *
 * Comprehensive unit tests for AlwaysTrueEvaluator
 */
@DisplayName("AlwaysTrueEvaluator Tests")
class AlwaysTrueEvaluatorTest {

    private AlwaysTrueEvaluator<Map<String, Object>> evaluator;

    @BeforeEach
    void setUp() {
        evaluator = new AlwaysTrueEvaluator<>();
    }

    @Nested
    @DisplayName("SupportedType Tests")
    class SupportedTypeTests {

        @Test
        @DisplayName("Should return ALWAYS type")
        void shouldReturnAlwaysType() {
            assertThat(evaluator.supportedType()).isEqualTo(ConditionType.ALWAYS);
        }
    }

    @Nested
    @DisplayName("Evaluate Tests")
    class EvaluateTests {

        @Test
        @DisplayName("Should always return satisfied")
        void shouldAlwaysReturnSatisfied() {
            Map<String, Object> context = Map.of("key", "value");
            ConditionDefinition condition = ConditionDefinition.always();

            ConditionResult result = evaluator.evaluate(condition, context);

            assertThat(result.isSatisfied()).isTrue();
            assertThat(result.getConfidence()).isEqualTo(1.0);
        }

        @Test
        @DisplayName("Should return satisfied with null context")
        void shouldReturnSatisfiedWithNullContext() {
            ConditionDefinition condition = ConditionDefinition.always();

            ConditionResult result = evaluator.evaluate(condition, null);

            assertThat(result.isSatisfied()).isTrue();
        }

        @Test
        @DisplayName("Should return satisfied with empty context")
        void shouldReturnSatisfiedWithEmptyContext() {
            ConditionDefinition condition = ConditionDefinition.always();

            ConditionResult result = evaluator.evaluate(condition, new HashMap<>());

            assertThat(result.isSatisfied()).isTrue();
        }

        @Test
        @DisplayName("Should return satisfied with null condition")
        void shouldReturnSatisfiedWithNullCondition() {
            Map<String, Object> context = Map.of("key", "value");

            ConditionResult result = evaluator.evaluate(null, context);

            assertThat(result.isSatisfied()).isTrue();
        }

        @Test
        @DisplayName("Should return satisfied with condition having expression")
        void shouldReturnSatisfiedWithConditionHavingExpression() {
            Map<String, Object> context = Map.of("key", "value");
            ConditionDefinition condition = ConditionDefinition.builder()
                    .type(ConditionType.ALWAYS)
                    .expression("some.expression")
                    .build();

            ConditionResult result = evaluator.evaluate(condition, context);

            assertThat(result.isSatisfied()).isTrue();
        }

        @Test
        @DisplayName("Should return satisfied regardless of context content")
        void shouldReturnSatisfiedRegardlessOfContextContent() {
            Map<String, Object> context = new HashMap<>();
            context.put("invalid", null);
            context.put("nested", Map.of("deep", "value"));
            context.put("number", 12345);
            context.put("boolean", false);

            ConditionDefinition condition = ConditionDefinition.always();

            ConditionResult result = evaluator.evaluate(condition, context);

            assertThat(result.isSatisfied()).isTrue();
        }
    }

    @Nested
    @DisplayName("Multiple Calls Tests")
    class MultipleCallsTests {

        @Test
        @DisplayName("Should consistently return satisfied on multiple calls")
        void shouldConsistentlyReturnSatisfiedOnMultipleCalls() {
            ConditionDefinition condition = ConditionDefinition.always();
            Map<String, Object> context = Map.of("key", "value");

            for (int i = 0; i < 1000; i++) {
                ConditionResult result = evaluator.evaluate(condition, context);
                assertThat(result.isSatisfied()).isTrue();
            }
        }

        @Test
        @DisplayName("Should return satisfied with varying contexts")
        void shouldReturnSatisfiedWithVaryingContexts() {
            ConditionDefinition condition = ConditionDefinition.always();

            for (int i = 0; i < 100; i++) {
                Map<String, Object> context = Map.of("iteration", i, "random", Math.random());
                ConditionResult result = evaluator.evaluate(condition, context);
                assertThat(result.isSatisfied()).isTrue();
            }
        }
    }

    @Nested
    @DisplayName("Edge Case Tests")
    class EdgeCaseTests {

        @Test
        @DisplayName("Should return satisfied with both null condition and context")
        void shouldReturnSatisfiedWithBothNullConditionAndContext() {
            ConditionResult result = evaluator.evaluate(null, null);

            assertThat(result.isSatisfied()).isTrue();
        }

        @Test
        @DisplayName("Should return satisfied with condition of different type")
        void shouldReturnSatisfiedWithConditionOfDifferentType() {
            // Even if condition type is not ALWAYS, this evaluator still returns satisfied
            ConditionDefinition condition = ConditionDefinition.rule("some.field == 'value'");

            ConditionResult result = evaluator.evaluate(condition, Map.of());

            assertThat(result.isSatisfied()).isTrue();
        }

        @Test
        @DisplayName("Should return satisfied with very large context")
        void shouldReturnSatisfiedWithVeryLargeContext() {
            Map<String, Object> largeContext = new HashMap<>();
            for (int i = 0; i < 10000; i++) {
                largeContext.put("key_" + i, "value_" + i);
            }

            ConditionDefinition condition = ConditionDefinition.always();

            ConditionResult result = evaluator.evaluate(condition, largeContext);

            assertThat(result.isSatisfied()).isTrue();
        }
    }
}
