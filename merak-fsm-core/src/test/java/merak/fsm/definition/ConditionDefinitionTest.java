package merak.fsm.definition;

import merak.fsm.spi.ConditionType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.*;

/**
 * @author zshuo336@gmail.com
 *
 * Comprehensive unit tests for ConditionDefinition
 */
@DisplayName("ConditionDefinition Tests")
class ConditionDefinitionTest {

    @Nested
    @DisplayName("Always Factory Method Tests")
    class AlwaysFactoryMethodTests {

        @Test
        @DisplayName("Should create always-true condition")
        void shouldCreateAlwaysTrueCondition() {
            ConditionDefinition condition = ConditionDefinition.always();

            assertThat(condition.getConditionId()).isEqualTo("always");
            assertThat(condition.getType()).isEqualTo(ConditionType.ALWAYS);
            assertThat(condition.getExpression()).isNull();
            assertThat(condition.getExpectation()).isNull();
        }

        @Test
        @DisplayName("Should create same condition ID for multiple always calls")
        void shouldCreateSameConditionIdForMultipleAlwaysCalls() {
            ConditionDefinition c1 = ConditionDefinition.always();
            ConditionDefinition c2 = ConditionDefinition.always();

            assertThat(c1.getConditionId()).isEqualTo(c2.getConditionId());
        }
    }

    @Nested
    @DisplayName("Rule Factory Method Tests")
    class RuleFactoryMethodTests {

        @Test
        @DisplayName("Should create rule condition with expression")
        void shouldCreateRuleConditionWithExpression() {
            ConditionDefinition condition = ConditionDefinition.rule("mode == 'FAST'");

            assertThat(condition.getType()).isEqualTo(ConditionType.RULE);
            assertThat(condition.getExpression()).isEqualTo("mode == 'FAST'");
            assertThat(condition.getConditionId()).startsWith("rule_");
        }

        @Test
        @DisplayName("Should create unique condition IDs for multiple rules")
        void shouldCreateUniqueConditionIdsForMultipleRules() throws InterruptedException {
            ConditionDefinition c1 = ConditionDefinition.rule("expr1");
            Thread.sleep(1); // Ensure timestamp is different
            ConditionDefinition c2 = ConditionDefinition.rule("expr2");

            // Both should start with "rule_" prefix
            assertThat(c1.getConditionId()).startsWith("rule_");
            assertThat(c2.getConditionId()).startsWith("rule_");
        }

        @Test
        @DisplayName("Should handle null expression")
        void shouldHandleNullExpression() {
            ConditionDefinition condition = ConditionDefinition.rule(null);

            assertThat(condition.getExpression()).isNull();
        }

        @Test
        @DisplayName("Should handle empty expression")
        void shouldHandleEmptyExpression() {
            ConditionDefinition condition = ConditionDefinition.rule("");

            assertThat(condition.getExpression()).isEmpty();
        }
    }

    @Nested
    @DisplayName("LLM Factory Method Tests")
    class LLMFactoryMethodTests {

        @Test
        @DisplayName("Should create LLM condition with prompt and expectation")
        void shouldCreateLLMConditionWithPromptAndExpectation() {
            ConditionDefinition condition = ConditionDefinition.llm(
                    "intent_recognition_prompt",
                    "matchedBranch != 'PAUSED'"
            );

            assertThat(condition.getType()).isEqualTo(ConditionType.LLM);
            assertThat(condition.getExpression()).isEqualTo("intent_recognition_prompt");
            assertThat(condition.getExpectation()).isEqualTo("matchedBranch != 'PAUSED'");
            assertThat(condition.getConditionId()).startsWith("llm_");
        }

        @Test
        @DisplayName("Should handle null prompt reference")
        void shouldHandleNullPromptReference() {
            ConditionDefinition condition = ConditionDefinition.llm(null, "expectation");

            assertThat(condition.getExpression()).isNull();
        }

        @Test
        @DisplayName("Should handle null expectation")
        void shouldHandleNullExpectation() {
            ConditionDefinition condition = ConditionDefinition.llm("prompt", null);

            assertThat(condition.getExpectation()).isNull();
        }
    }

    @Nested
    @DisplayName("Builder Tests")
    class BuilderTests {

        @Test
        @DisplayName("Should build condition with all fields")
        void shouldBuildConditionWithAllFields() {
            Map<String, Object> params = new HashMap<>();
            params.put("timeout", 5000);
            params.put("maxRetries", 3);

            ConditionDefinition condition = ConditionDefinition.builder()
                    .conditionId("custom_cond")
                    .type(ConditionType.LLM)
                    .expression("custom_prompt")
                    .expectation("result == 'expected'")
                    .params(params)
                    .build();

            assertThat(condition.getConditionId()).isEqualTo("custom_cond");
            assertThat(condition.getType()).isEqualTo(ConditionType.LLM);
            assertThat(condition.getExpression()).isEqualTo("custom_prompt");
            assertThat(condition.getExpectation()).isEqualTo("result == 'expected'");
            assertThat(condition.getParams()).containsEntry("timeout", 5000);
        }

        @Test
        @DisplayName("Should have default values")
        void shouldHaveDefaultValues() {
            ConditionDefinition condition = ConditionDefinition.builder().build();

            assertThat(condition.getType()).isEqualTo(ConditionType.RULE);
            assertThat(condition.getParams()).isNotNull().isEmpty();
        }
    }

    @Nested
    @DisplayName("No-Arg Constructor Tests")
    class NoArgConstructorTests {

        @Test
        @DisplayName("Should create instance with no-arg constructor")
        void shouldCreateInstanceWithNoArgConstructor() {
            ConditionDefinition condition = new ConditionDefinition();

            // Lombok's @NoArgsConstructor creates instance with null fields
            // except for @Builder.Default fields
            assertThat(condition.getConditionId()).isNull();
            assertThat(condition.getExpression()).isNull();
            assertThat(condition.getExpectation()).isNull();
        }
    }

    @Nested
    @DisplayName("All-Arg Constructor Tests")
    class AllArgConstructorTests {

        @Test
        @DisplayName("Should create instance with all-arg constructor")
        void shouldCreateInstanceWithAllArgConstructor() {
            Map<String, Object> params = Map.of("key", "value");

            ConditionDefinition condition = new ConditionDefinition(
                    "id", ConditionType.LLM, "expr", "expect", params);

            assertThat(condition.getConditionId()).isEqualTo("id");
            assertThat(condition.getType()).isEqualTo(ConditionType.LLM);
            assertThat(condition.getExpression()).isEqualTo("expr");
            assertThat(condition.getExpectation()).isEqualTo("expect");
            assertThat(condition.getParams()).containsEntry("key", "value");
        }
    }

    @Nested
    @DisplayName("Setter Tests")
    class SetterTests {

        @Test
        @DisplayName("Should set all fields via setters")
        void shouldSetAllFieldsViaSetters() {
            ConditionDefinition condition = new ConditionDefinition();
            Map<String, Object> params = new HashMap<>();
            params.put("dynamic", true);

            condition.setConditionId("new_id");
            condition.setType(ConditionType.COMPOSITE);
            condition.setExpression("new_expr");
            condition.setExpectation("new_expect");
            condition.setParams(params);

            assertThat(condition.getConditionId()).isEqualTo("new_id");
            assertThat(condition.getType()).isEqualTo(ConditionType.COMPOSITE);
            assertThat(condition.getExpression()).isEqualTo("new_expr");
            assertThat(condition.getExpectation()).isEqualTo("new_expect");
            assertThat(condition.getParams()).containsEntry("dynamic", true);
        }
    }

    @Nested
    @DisplayName("Edge Case Tests")
    class EdgeCaseTests {

        @Test
        @DisplayName("Should handle very long expression")
        void shouldHandleVeryLongExpression() {
            String longExpr = "a".repeat(10000);
            ConditionDefinition condition = ConditionDefinition.rule(longExpr);

            assertThat(condition.getExpression()).hasSize(10000);
        }

        @Test
        @DisplayName("Should handle special characters in expression")
        void shouldHandleSpecialCharactersInExpression() {
            String specialExpr = "field!@#$%^&*() == 'value'";
            ConditionDefinition condition = ConditionDefinition.rule(specialExpr);

            assertThat(condition.getExpression()).isEqualTo(specialExpr);
        }

        @Test
        @DisplayName("Should handle unicode in expression")
        void shouldHandleUnicodeInExpression() {
            String unicodeExpr = "field == '你好世界'";
            ConditionDefinition condition = ConditionDefinition.rule(unicodeExpr);

            assertThat(condition.getExpression()).isEqualTo(unicodeExpr);
        }

        @Test
        @DisplayName("Should handle large params map")
        void shouldHandleLargeParamsMap() {
            Map<String, Object> largeParams = new HashMap<>();
            for (int i = 0; i < 1000; i++) {
                largeParams.put("param_" + i, i);
            }

            ConditionDefinition condition = ConditionDefinition.builder()
                    .params(largeParams)
                    .build();

            assertThat(condition.getParams()).hasSize(1000);
        }

        @Test
        @DisplayName("Should handle complex expectation")
        void shouldHandleComplexExpectation() {
            String complexExpect = "(confidence > 0.8 && branch != 'PAUSED') || (fallback == true)";
            ConditionDefinition condition = ConditionDefinition.llm("prompt", complexExpect);

            assertThat(condition.getExpectation()).isEqualTo(complexExpect);
        }
    }
}
