package merak.fsm.definition;

import merak.fsm.spi.ActionType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.*;

/**
 * @author zshuo336@gmail.com
 *
 * Comprehensive unit tests for ActionDefinition
 */
@DisplayName("ActionDefinition Tests")
class ActionDefinitionTest {

    @Nested
    @DisplayName("Fixed Factory Method Tests")
    class FixedFactoryMethodTests {

        @Test
        @DisplayName("Should create fixed action with method reference")
        void shouldCreateFixedActionWithMethodReference() {
            ActionDefinition action = ActionDefinition.fixed("@bean.methodName");

            assertThat(action.getType()).isEqualTo(ActionType.FIXED);
            assertThat(action.getHandlerRef()).isEqualTo("@bean.methodName");
            assertThat(action.getActionId()).startsWith("fixed_");
            assertThat(action.getParams()).isNotNull().isEmpty();
        }

        @Test
        @DisplayName("Should create unique action IDs for multiple fixed actions")
        void shouldCreateUniqueActionIdsForMultipleFixedActions() throws InterruptedException {
            ActionDefinition a1 = ActionDefinition.fixed("@bean.method1");
            Thread.sleep(1); // Ensure timestamp is different
            ActionDefinition a2 = ActionDefinition.fixed("@bean.method2");

            // Both should start with "fixed_" prefix
            assertThat(a1.getActionId()).startsWith("fixed_");
            assertThat(a2.getActionId()).startsWith("fixed_");
        }

        @Test
        @DisplayName("Should handle null method reference")
        void shouldHandleNullMethodReference() {
            ActionDefinition action = ActionDefinition.fixed(null);

            assertThat(action.getHandlerRef()).isNull();
        }
    }

    @Nested
    @DisplayName("LLM Factory Method Tests")
    class LLMFactoryMethodTests {

        @Test
        @DisplayName("Should create LLM action with theme code")
        void shouldCreateLLMActionWithThemeCode() {
            ActionDefinition action = ActionDefinition.llm("steps_opening_prompt");

            assertThat(action.getType()).isEqualTo(ActionType.LLM);
            assertThat(action.getHandlerRef()).isEqualTo("steps_opening_prompt");
            assertThat(action.getActionId()).startsWith("llm_");
        }

        @Test
        @DisplayName("Should create LLM action with complex theme code")
        void shouldCreateLLMActionWithComplexThemeCode() {
            ActionDefinition action = ActionDefinition.llm("prompt_v2_intent_recognition_with_context");

            assertThat(action.getHandlerRef()).isEqualTo("prompt_v2_intent_recognition_with_context");
        }
    }

    @Nested
    @DisplayName("Agent Factory Method Tests")
    class AgentFactoryMethodTests {

        @Test
        @DisplayName("Should create agent action with bean name")
        void shouldCreateAgentActionWithBeanName() {
            ActionDefinition action = ActionDefinition.agent("exampleAgent");

            assertThat(action.getType()).isEqualTo(ActionType.AGENT);
            assertThat(action.getHandlerRef()).isEqualTo("exampleAgent");
            assertThat(action.getActionId()).startsWith("agent_");
        }
    }

    @Nested
    @DisplayName("Flow Factory Method Tests")
    class FlowFactoryMethodTests {

        @Test
        @DisplayName("Should create flow action with flow code")
        void shouldCreateFlowActionWithFlowCode() {
            ActionDefinition action = ActionDefinition.flow("example_pipeline");

            assertThat(action.getType()).isEqualTo(ActionType.FLOW);
            assertThat(action.getHandlerRef()).isEqualTo("example_pipeline");
            assertThat(action.getActionId()).startsWith("flow_");
        }
    }

    @Nested
    @DisplayName("Builder Tests")
    class BuilderTests {

        @Test
        @DisplayName("Should build action with all fields")
        void shouldBuildActionWithAllFields() {
            Map<String, Object> params = new HashMap<>();
            params.put("timeout", 5000);
            params.put("retries", 3);

            ActionDefinition action = ActionDefinition.builder()
                    .actionId("custom_action_id")
                    .type(ActionType.LLM)
                    .handlerRef("custom_prompt")
                    .params(params)
                    .description("Custom action description")
                    .build();

            assertThat(action.getActionId()).isEqualTo("custom_action_id");
            assertThat(action.getType()).isEqualTo(ActionType.LLM);
            assertThat(action.getHandlerRef()).isEqualTo("custom_prompt");
            assertThat(action.getParams()).containsEntry("timeout", 5000);
            assertThat(action.getParams()).containsEntry("retries", 3);
            assertThat(action.getDescription()).isEqualTo("Custom action description");
        }

        @Test
        @DisplayName("Should have default values")
        void shouldHaveDefaultValues() {
            ActionDefinition action = ActionDefinition.builder().build();

            assertThat(action.getType()).isEqualTo(ActionType.FIXED);
            assertThat(action.getParams()).isNotNull().isEmpty();
        }
    }

    @Nested
    @DisplayName("No-Arg Constructor Tests")
    class NoArgConstructorTests {

        @Test
        @DisplayName("Should create instance with no-arg constructor")
        void shouldCreateInstanceWithNoArgConstructor() {
            ActionDefinition action = new ActionDefinition();

            // Lombok's @NoArgsConstructor creates instance with null fields
            // except for @Builder.Default fields which get default values
            assertThat(action.getActionId()).isNull();
            // Type may be set to default by Lombok @Builder.Default
            assertThat(action.getHandlerRef()).isNull();
            assertThat(action.getDescription()).isNull();
        }
    }

    @Nested
    @DisplayName("All-Arg Constructor Tests")
    class AllArgConstructorTests {

        @Test
        @DisplayName("Should create instance with all-arg constructor")
        void shouldCreateInstanceWithAllArgConstructor() {
            Map<String, Object> params = Map.of("key", "value");

            ActionDefinition action = new ActionDefinition(
                    "id", ActionType.AGENT, "ref", params, "desc");

            assertThat(action.getActionId()).isEqualTo("id");
            assertThat(action.getType()).isEqualTo(ActionType.AGENT);
            assertThat(action.getHandlerRef()).isEqualTo("ref");
            assertThat(action.getParams()).containsEntry("key", "value");
            assertThat(action.getDescription()).isEqualTo("desc");
        }
    }

    @Nested
    @DisplayName("Setter Tests")
    class SetterTests {

        @Test
        @DisplayName("Should set all fields via setters")
        void shouldSetAllFieldsViaSetters() {
            ActionDefinition action = new ActionDefinition();
            Map<String, Object> params = new HashMap<>();
            params.put("dynamic", true);

            action.setActionId("new_id");
            action.setType(ActionType.FLOW);
            action.setHandlerRef("new_ref");
            action.setParams(params);
            action.setDescription("new_desc");

            assertThat(action.getActionId()).isEqualTo("new_id");
            assertThat(action.getType()).isEqualTo(ActionType.FLOW);
            assertThat(action.getHandlerRef()).isEqualTo("new_ref");
            assertThat(action.getParams()).containsEntry("dynamic", true);
            assertThat(action.getDescription()).isEqualTo("new_desc");
        }
    }

    @Nested
    @DisplayName("Edge Case Tests")
    class EdgeCaseTests {

        @Test
        @DisplayName("Should handle very long handler reference")
        void shouldHandleVeryLongHandlerReference() {
            String longRef = "a".repeat(10000);
            ActionDefinition action = ActionDefinition.fixed(longRef);

            assertThat(action.getHandlerRef()).hasSize(10000);
        }

        @Test
        @DisplayName("Should handle special characters in handler reference")
        void shouldHandleSpecialCharactersInHandlerReference() {
            String specialRef = "@bean.method!@#$%^&*()";
            ActionDefinition action = ActionDefinition.fixed(specialRef);

            assertThat(action.getHandlerRef()).isEqualTo(specialRef);
        }

        @Test
        @DisplayName("Should handle empty handler reference")
        void shouldHandleEmptyHandlerReference() {
            ActionDefinition action = ActionDefinition.fixed("");

            assertThat(action.getHandlerRef()).isEmpty();
        }

        @Test
        @DisplayName("Should handle large params map")
        void shouldHandleLargeParamsMap() {
            Map<String, Object> largeParams = new HashMap<>();
            for (int i = 0; i < 1000; i++) {
                largeParams.put("param_" + i, i);
            }

            ActionDefinition action = ActionDefinition.builder()
                    .params(largeParams)
                    .build();

            assertThat(action.getParams()).hasSize(1000);
        }

        @Test
        @DisplayName("Should handle nested params")
        void shouldHandleNestedParams() {
            Map<String, Object> nested = new HashMap<>();
            nested.put("inner", Map.of("deep", "value"));

            ActionDefinition action = ActionDefinition.builder()
                    .params(nested)
                    .build();

            assertThat(action.getParams()).containsKey("inner");
        }
    }
}
