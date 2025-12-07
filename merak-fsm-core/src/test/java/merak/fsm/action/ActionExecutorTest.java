package merak.fsm.action;

import merak.fsm.definition.ActionDefinition;
import merak.fsm.spi.ActionHandler;
import merak.fsm.spi.ActionType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * @author zshuo336@gmail.com
 *
 * Comprehensive unit tests for ActionExecutor
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ActionExecutor Tests")
class ActionExecutorTest {

    private ActionExecutor<Map<String, Object>> executor;

    @Mock
    private ActionHandler<Map<String, Object>> fixedHandler;

    @Mock
    private ActionHandler<Map<String, Object>> llmHandler;

    @BeforeEach
    void setUp() {
        executor = new ActionExecutor<>();
    }

    @Nested
    @DisplayName("RegisterHandler Tests")
    class RegisterHandlerTests {

        @Test
        @DisplayName("Should register handler successfully")
        void shouldRegisterHandlerSuccessfully() {
            when(fixedHandler.supportedType()).thenReturn(ActionType.FIXED);

            executor.registerHandler(fixedHandler);

            assertThat(executor.hasHandler(ActionType.FIXED)).isTrue();
        }

        @Test
        @DisplayName("Should register multiple handlers for different types")
        void shouldRegisterMultipleHandlersForDifferentTypes() {
            when(fixedHandler.supportedType()).thenReturn(ActionType.FIXED);
            when(llmHandler.supportedType()).thenReturn(ActionType.LLM);

            executor.registerHandler(fixedHandler);
            executor.registerHandler(llmHandler);

            assertThat(executor.hasHandler(ActionType.FIXED)).isTrue();
            assertThat(executor.hasHandler(ActionType.LLM)).isTrue();
        }

        @Test
        @DisplayName("Should override existing handler of same type")
        void shouldOverrideExistingHandlerOfSameType() {
            ActionHandler<Map<String, Object>> handler1 = mock(ActionHandler.class);
            ActionHandler<Map<String, Object>> handler2 = mock(ActionHandler.class);
            when(handler1.supportedType()).thenReturn(ActionType.FIXED);
            when(handler2.supportedType()).thenReturn(ActionType.FIXED);

            executor.registerHandler(handler1);
            executor.registerHandler(handler2);

            assertThat(executor.hasHandler(ActionType.FIXED)).isTrue();
        }
    }

    @Nested
    @DisplayName("HasHandler Tests")
    class HasHandlerTests {

        @Test
        @DisplayName("Should return false for unregistered type")
        void shouldReturnFalseForUnregisteredType() {
            assertThat(executor.hasHandler(ActionType.FIXED)).isFalse();
            assertThat(executor.hasHandler(ActionType.LLM)).isFalse();
            assertThat(executor.hasHandler(ActionType.AGENT)).isFalse();
            assertThat(executor.hasHandler(ActionType.FLOW)).isFalse();
        }

        @Test
        @DisplayName("Should return true for registered type")
        void shouldReturnTrueForRegisteredType() {
            when(fixedHandler.supportedType()).thenReturn(ActionType.FIXED);
            executor.registerHandler(fixedHandler);

            assertThat(executor.hasHandler(ActionType.FIXED)).isTrue();
        }

        @Test
        @DisplayName("Should return false for null type")
        void shouldReturnFalseForNullType() {
            assertThat(executor.hasHandler(null)).isFalse();
        }
    }

    @Nested
    @DisplayName("Execute Single Action Tests")
    class ExecuteSingleActionTests {

        @Test
        @DisplayName("Should execute single action successfully")
        void shouldExecuteSingleActionSuccessfully() {
            when(fixedHandler.supportedType()).thenReturn(ActionType.FIXED);
            when(fixedHandler.execute(any(), any())).thenReturn(ActionResult.success(List.of("output1")));
            executor.registerHandler(fixedHandler);

            ActionDefinition action = ActionDefinition.fixed("@bean.method");
            Map<String, Object> context = new HashMap<>();

            ActionResult result = executor.executeOne(action, context);

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.getOutputs()).containsExactly("output1");
            verify(fixedHandler).execute(action, context);
        }

        @Test
        @DisplayName("Should return failure when no handler registered")
        void shouldReturnFailureWhenNoHandlerRegistered() {
            ActionDefinition action = ActionDefinition.fixed("@bean.method");
            Map<String, Object> context = new HashMap<>();

            ActionResult result = executor.executeOne(action, context);

            assertThat(result.isSuccess()).isFalse();
            assertThat(result.getErrorMessage()).contains("No handler for action type");
        }

        @Test
        @DisplayName("Should return failure when handler returns failure")
        void shouldReturnFailureWhenHandlerReturnsFailure() {
            when(fixedHandler.supportedType()).thenReturn(ActionType.FIXED);
            when(fixedHandler.execute(any(), any())).thenReturn(ActionResult.fail("Handler error"));
            executor.registerHandler(fixedHandler);

            ActionDefinition action = ActionDefinition.fixed("@bean.method");
            Map<String, Object> context = new HashMap<>();

            ActionResult result = executor.executeOne(action, context);

            assertThat(result.isSuccess()).isFalse();
            assertThat(result.getErrorMessage()).isEqualTo("Handler error");
        }
    }

    @Nested
    @DisplayName("Execute Multiple Actions Tests")
    class ExecuteMultipleActionsTests {

        @Test
        @DisplayName("Should execute empty list successfully")
        void shouldExecuteEmptyListSuccessfully() {
            ActionResult result = executor.execute(new ArrayList<>(), new HashMap<>());

            assertThat(result.isSuccess()).isTrue();
        }

        @Test
        @DisplayName("Should execute null list successfully")
        void shouldExecuteNullListSuccessfully() {
            ActionResult result = executor.execute(null, new HashMap<>());

            assertThat(result.isSuccess()).isTrue();
        }

        @Test
        @DisplayName("Should execute multiple actions and collect outputs")
        void shouldExecuteMultipleActionsAndCollectOutputs() {
            when(fixedHandler.supportedType()).thenReturn(ActionType.FIXED);
            when(fixedHandler.execute(any(), any()))
                    .thenReturn(ActionResult.success(List.of("output1")))
                    .thenReturn(ActionResult.success(List.of("output2")));
            executor.registerHandler(fixedHandler);

            List<ActionDefinition> actions = List.of(
                    ActionDefinition.fixed("@bean.method1"),
                    ActionDefinition.fixed("@bean.method2")
            );

            ActionResult result = executor.execute(actions, new HashMap<>());

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.getOutputs()).containsExactly("output1", "output2");
        }

        @Test
        @DisplayName("Should collect context updates from all actions")
        void shouldCollectContextUpdatesFromAllActions() {
            when(fixedHandler.supportedType()).thenReturn(ActionType.FIXED);
            when(fixedHandler.execute(any(), any()))
                    .thenReturn(ActionResult.successWithUpdates(Map.of("key1", "value1")))
                    .thenReturn(ActionResult.successWithUpdates(Map.of("key2", "value2")));
            executor.registerHandler(fixedHandler);

            List<ActionDefinition> actions = List.of(
                    ActionDefinition.fixed("@bean.method1"),
                    ActionDefinition.fixed("@bean.method2")
            );

            ActionResult result = executor.execute(actions, new HashMap<>());

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.getContextUpdates())
                    .containsEntry("key1", "value1")
                    .containsEntry("key2", "value2");
        }

        @Test
        @DisplayName("Should stop on first failure")
        void shouldStopOnFirstFailure() {
            when(fixedHandler.supportedType()).thenReturn(ActionType.FIXED);
            when(fixedHandler.execute(any(), any()))
                    .thenReturn(ActionResult.success())
                    .thenReturn(ActionResult.fail("Second action failed"));
            executor.registerHandler(fixedHandler);

            List<ActionDefinition> actions = List.of(
                    ActionDefinition.fixed("@bean.method1"),
                    ActionDefinition.fixed("@bean.method2"),
                    ActionDefinition.fixed("@bean.method3")
            );

            ActionResult result = executor.execute(actions, new HashMap<>());

            assertThat(result.isSuccess()).isFalse();
            assertThat(result.getErrorMessage()).isEqualTo("Second action failed");
            verify(fixedHandler, times(2)).execute(any(), any());
        }

        @Test
        @DisplayName("Should skip remaining actions when requested")
        void shouldSkipRemainingActionsWhenRequested() {
            when(fixedHandler.supportedType()).thenReturn(ActionType.FIXED);
            when(fixedHandler.execute(any(), any()))
                    .thenReturn(ActionResult.skip("Skipping remaining"));
            executor.registerHandler(fixedHandler);

            List<ActionDefinition> actions = List.of(
                    ActionDefinition.fixed("@bean.method1"),
                    ActionDefinition.fixed("@bean.method2")
            );

            ActionResult result = executor.execute(actions, new HashMap<>());

            assertThat(result.isSuccess()).isTrue();
            verify(fixedHandler, times(1)).execute(any(), any());
        }

        @Test
        @DisplayName("Should handle exception during execution")
        void shouldHandleExceptionDuringExecution() {
            when(fixedHandler.supportedType()).thenReturn(ActionType.FIXED);
            when(fixedHandler.execute(any(), any())).thenThrow(new RuntimeException("Unexpected error"));
            executor.registerHandler(fixedHandler);

            List<ActionDefinition> actions = List.of(ActionDefinition.fixed("@bean.method"));

            ActionResult result = executor.execute(actions, new HashMap<>());

            assertThat(result.isSuccess()).isFalse();
            assertThat(result.getErrorMessage()).contains("Action execution error");
            assertThat(result.getException()).isInstanceOf(RuntimeException.class);
        }
    }

    @Nested
    @DisplayName("Mixed Action Types Tests")
    class MixedActionTypesTests {

        @Test
        @DisplayName("Should handle mixed action types")
        void shouldHandleMixedActionTypes() {
            when(fixedHandler.supportedType()).thenReturn(ActionType.FIXED);
            when(llmHandler.supportedType()).thenReturn(ActionType.LLM);
            when(fixedHandler.execute(any(), any())).thenReturn(ActionResult.success(List.of("fixed_out")));
            when(llmHandler.execute(any(), any())).thenReturn(ActionResult.success(List.of("llm_out")));
            executor.registerHandler(fixedHandler);
            executor.registerHandler(llmHandler);

            List<ActionDefinition> actions = List.of(
                    ActionDefinition.fixed("@bean.method"),
                    ActionDefinition.llm("themeCode")
            );

            ActionResult result = executor.execute(actions, new HashMap<>());

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.getOutputs()).containsExactly("fixed_out", "llm_out");
        }

        @Test
        @DisplayName("Should fail when one type has no handler")
        void shouldFailWhenOneTypeHasNoHandler() {
            when(fixedHandler.supportedType()).thenReturn(ActionType.FIXED);
            when(fixedHandler.execute(any(), any())).thenReturn(ActionResult.success());
            executor.registerHandler(fixedHandler);

            List<ActionDefinition> actions = List.of(
                    ActionDefinition.fixed("@bean.method"),
                    ActionDefinition.llm("themeCode")  // No handler registered
            );

            ActionResult result = executor.execute(actions, new HashMap<>());

            assertThat(result.isSuccess()).isFalse();
        }
    }

    @Nested
    @DisplayName("Null Handling Tests")
    class NullHandlingTests {

        @Test
        @DisplayName("Should handle null outputs from handler")
        void shouldHandleNullOutputsFromHandler() {
            when(fixedHandler.supportedType()).thenReturn(ActionType.FIXED);
            when(fixedHandler.execute(any(), any())).thenReturn(ActionResult.builder()
                    .success(true)
                    .outputs(null)
                    .build());
            executor.registerHandler(fixedHandler);

            List<ActionDefinition> actions = List.of(ActionDefinition.fixed("@bean.method"));

            ActionResult result = executor.execute(actions, new HashMap<>());

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.getOutputs()).isEmpty();
        }

        @Test
        @DisplayName("Should handle null context updates from handler")
        void shouldHandleNullContextUpdatesFromHandler() {
            when(fixedHandler.supportedType()).thenReturn(ActionType.FIXED);
            when(fixedHandler.execute(any(), any())).thenReturn(ActionResult.builder()
                    .success(true)
                    .contextUpdates(null)
                    .build());
            executor.registerHandler(fixedHandler);

            List<ActionDefinition> actions = List.of(ActionDefinition.fixed("@bean.method"));

            ActionResult result = executor.execute(actions, new HashMap<>());

            assertThat(result.isSuccess()).isTrue();
        }
    }

    @Nested
    @DisplayName("Edge Case Tests")
    class EdgeCaseTests {

        @Test
        @DisplayName("Should handle large number of actions")
        void shouldHandleLargeNumberOfActions() {
            when(fixedHandler.supportedType()).thenReturn(ActionType.FIXED);
            when(fixedHandler.execute(any(), any())).thenReturn(ActionResult.success(List.of("out")));
            executor.registerHandler(fixedHandler);

            List<ActionDefinition> actions = new ArrayList<>();
            for (int i = 0; i < 1000; i++) {
                actions.add(ActionDefinition.fixed("@bean.method" + i));
            }

            ActionResult result = executor.execute(actions, new HashMap<>());

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.getOutputs()).hasSize(1000);
        }

        @Test
        @DisplayName("Should pass correct context to handler")
        void shouldPassCorrectContextToHandler() {
            when(fixedHandler.supportedType()).thenReturn(ActionType.FIXED);
            when(fixedHandler.execute(any(), any())).thenReturn(ActionResult.success());
            executor.registerHandler(fixedHandler);

            Map<String, Object> context = new HashMap<>();
            context.put("sequenceId", 123L);
            context.put("action", "test");

            ActionDefinition action = ActionDefinition.fixed("@bean.method");
            executor.executeOne(action, context);

            verify(fixedHandler).execute(eq(action), eq(context));
        }
    }
}
