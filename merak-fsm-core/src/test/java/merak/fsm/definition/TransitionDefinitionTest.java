package merak.fsm.definition;

import merak.fsm.spi.ConditionType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.*;

/**
 * @author zshuo336@gmail.com
 *
 * Comprehensive unit tests for TransitionDefinition
 */
@DisplayName("TransitionDefinition Tests")
class TransitionDefinitionTest {

    enum TestState {
        INITIAL, PROCESSING, COMPLETED
    }

    @Nested
    @DisplayName("Builder Tests")
    class BuilderTests {

        @Test
        @DisplayName("Should build transition with all fields")
        void shouldBuildTransitionWithAllFields() {
            List<ActionDefinition> actions = List.of(
                    ActionDefinition.fixed("@bean.method1"),
                    ActionDefinition.fixed("@bean.method2")
            );
            ConditionDefinition condition = ConditionDefinition.rule("score > 80");

            TransitionDefinition<TestState> transition = TransitionDefinition.<TestState>builder()
                    .transitionId("custom_trans")
                    .source(TestState.INITIAL)
                    .target(TestState.PROCESSING)
                    .event("start")
                    .condition(condition)
                    .actions(actions)
                    .priority(10)
                    .description("Custom transition")
                    .build();

            assertThat(transition.getTransitionId()).isEqualTo("custom_trans");
            assertThat(transition.getSource()).isEqualTo(TestState.INITIAL);
            assertThat(transition.getTarget()).isEqualTo(TestState.PROCESSING);
            assertThat(transition.getEvent()).isEqualTo("start");
            assertThat(transition.getCondition()).isSameAs(condition);
            assertThat(transition.getActions()).hasSize(2);
            assertThat(transition.getPriority()).isEqualTo(10);
            assertThat(transition.getDescription()).isEqualTo("Custom transition");
        }

        @Test
        @DisplayName("Should have default values")
        void shouldHaveDefaultValues() {
            TransitionDefinition<TestState> transition = TransitionDefinition.<TestState>builder().build();

            assertThat(transition.getActions()).isNotNull().isEmpty();
            assertThat(transition.getPriority()).isEqualTo(0);
        }
    }

    @Nested
    @DisplayName("IsEventTriggered Tests")
    class IsEventTriggeredTests {

        @Test
        @DisplayName("Should return true when event is set")
        void shouldReturnTrueWhenEventIsSet() {
            TransitionDefinition<TestState> transition = TransitionDefinition.<TestState>builder()
                    .event("start")
                    .build();

            assertThat(transition.isEventTriggered()).isTrue();
        }

        @Test
        @DisplayName("Should return false when event is null")
        void shouldReturnFalseWhenEventIsNull() {
            TransitionDefinition<TestState> transition = TransitionDefinition.<TestState>builder()
                    .event(null)
                    .build();

            assertThat(transition.isEventTriggered()).isFalse();
        }

        @Test
        @DisplayName("Should return false when event is empty")
        void shouldReturnFalseWhenEventIsEmpty() {
            TransitionDefinition<TestState> transition = TransitionDefinition.<TestState>builder()
                    .event("")
                    .build();

            assertThat(transition.isEventTriggered()).isFalse();
        }

        @Test
        @DisplayName("Should return true when event has whitespace only content")
        void shouldReturnTrueWhenEventHasWhitespaceOnlyContent() {
            TransitionDefinition<TestState> transition = TransitionDefinition.<TestState>builder()
                    .event("   ")
                    .build();

            assertThat(transition.isEventTriggered()).isTrue();
        }
    }

    @Nested
    @DisplayName("IsConditionBased Tests")
    class IsConditionBasedTests {

        @Test
        @DisplayName("Should return true when condition is set")
        void shouldReturnTrueWhenConditionIsSet() {
            TransitionDefinition<TestState> transition = TransitionDefinition.<TestState>builder()
                    .condition(ConditionDefinition.always())
                    .build();

            assertThat(transition.isConditionBased()).isTrue();
        }

        @Test
        @DisplayName("Should return false when condition is null")
        void shouldReturnFalseWhenConditionIsNull() {
            TransitionDefinition<TestState> transition = TransitionDefinition.<TestState>builder()
                    .condition(null)
                    .build();

            assertThat(transition.isConditionBased()).isFalse();
        }
    }

    @Nested
    @DisplayName("No-Arg Constructor Tests")
    class NoArgConstructorTests {

        @Test
        @DisplayName("Should create instance with no-arg constructor")
        void shouldCreateInstanceWithNoArgConstructor() {
            TransitionDefinition<TestState> transition = new TransitionDefinition<>();

            // Lombok's @NoArgsConstructor creates instance with null/default fields
            assertThat(transition.getTransitionId()).isNull();
            assertThat(transition.getSource()).isNull();
            assertThat(transition.getTarget()).isNull();
            assertThat(transition.getEvent()).isNull();
            assertThat(transition.getCondition()).isNull();
            // Priority is primitive int, defaults to 0
            assertThat(transition.getPriority()).isEqualTo(0);
            assertThat(transition.getDescription()).isNull();
        }
    }

    @Nested
    @DisplayName("All-Arg Constructor Tests")
    class AllArgConstructorTests {

        @Test
        @DisplayName("Should create instance with all-arg constructor")
        void shouldCreateInstanceWithAllArgConstructor() {
            List<ActionDefinition> actions = new ArrayList<>();
            ConditionDefinition condition = ConditionDefinition.always();

            TransitionDefinition<TestState> transition = new TransitionDefinition<>(
                    "id", TestState.INITIAL, TestState.PROCESSING, "event",
                    condition, actions, 5, "desc");

            assertThat(transition.getTransitionId()).isEqualTo("id");
            assertThat(transition.getSource()).isEqualTo(TestState.INITIAL);
            assertThat(transition.getTarget()).isEqualTo(TestState.PROCESSING);
            assertThat(transition.getEvent()).isEqualTo("event");
            assertThat(transition.getCondition()).isSameAs(condition);
            assertThat(transition.getActions()).isSameAs(actions);
            assertThat(transition.getPriority()).isEqualTo(5);
            assertThat(transition.getDescription()).isEqualTo("desc");
        }
    }

    @Nested
    @DisplayName("Setter Tests")
    class SetterTests {

        @Test
        @DisplayName("Should set all fields via setters")
        void shouldSetAllFieldsViaSetters() {
            TransitionDefinition<TestState> transition = new TransitionDefinition<>();
            ConditionDefinition condition = ConditionDefinition.rule("expr");
            List<ActionDefinition> actions = new ArrayList<>();

            transition.setTransitionId("new_id");
            transition.setSource(TestState.PROCESSING);
            transition.setTarget(TestState.COMPLETED);
            transition.setEvent("new_event");
            transition.setCondition(condition);
            transition.setActions(actions);
            transition.setPriority(20);
            transition.setDescription("new_desc");

            assertThat(transition.getTransitionId()).isEqualTo("new_id");
            assertThat(transition.getSource()).isEqualTo(TestState.PROCESSING);
            assertThat(transition.getTarget()).isEqualTo(TestState.COMPLETED);
            assertThat(transition.getEvent()).isEqualTo("new_event");
            assertThat(transition.getCondition()).isSameAs(condition);
            assertThat(transition.getActions()).isSameAs(actions);
            assertThat(transition.getPriority()).isEqualTo(20);
            assertThat(transition.getDescription()).isEqualTo("new_desc");
        }
    }

    @Nested
    @DisplayName("Edge Case Tests")
    class EdgeCaseTests {

        @Test
        @DisplayName("Should handle very long transition ID")
        void shouldHandleVeryLongTransitionId() {
            String longId = "a".repeat(10000);
            TransitionDefinition<TestState> transition = TransitionDefinition.<TestState>builder()
                    .transitionId(longId)
                    .build();

            assertThat(transition.getTransitionId()).hasSize(10000);
        }

        @Test
        @DisplayName("Should handle very long event name")
        void shouldHandleVeryLongEventName() {
            String longEvent = "event_".repeat(1000);
            TransitionDefinition<TestState> transition = TransitionDefinition.<TestState>builder()
                    .event(longEvent)
                    .build();

            assertThat(transition.getEvent()).hasSize(6000);
            assertThat(transition.isEventTriggered()).isTrue();
        }

        @Test
        @DisplayName("Should handle special characters in event name")
        void shouldHandleSpecialCharactersInEventName() {
            String specialEvent = "event!@#$%^&*()";
            TransitionDefinition<TestState> transition = TransitionDefinition.<TestState>builder()
                    .event(specialEvent)
                    .build();

            assertThat(transition.getEvent()).isEqualTo(specialEvent);
        }

        @Test
        @DisplayName("Should handle negative priority")
        void shouldHandleNegativePriority() {
            TransitionDefinition<TestState> transition = TransitionDefinition.<TestState>builder()
                    .priority(-100)
                    .build();

            assertThat(transition.getPriority()).isEqualTo(-100);
        }

        @Test
        @DisplayName("Should handle very large priority")
        void shouldHandleVeryLargePriority() {
            TransitionDefinition<TestState> transition = TransitionDefinition.<TestState>builder()
                    .priority(Integer.MAX_VALUE)
                    .build();

            assertThat(transition.getPriority()).isEqualTo(Integer.MAX_VALUE);
        }

        @Test
        @DisplayName("Should handle large actions list")
        void shouldHandleLargeActionsList() {
            List<ActionDefinition> manyActions = new ArrayList<>();
            for (int i = 0; i < 1000; i++) {
                manyActions.add(ActionDefinition.fixed("@bean.method" + i));
            }

            TransitionDefinition<TestState> transition = TransitionDefinition.<TestState>builder()
                    .actions(manyActions)
                    .build();

            assertThat(transition.getActions()).hasSize(1000);
        }

        @Test
        @DisplayName("Should handle same source and target state (self-loop)")
        void shouldHandleSameSourceAndTargetState() {
            TransitionDefinition<TestState> transition = TransitionDefinition.<TestState>builder()
                    .source(TestState.PROCESSING)
                    .target(TestState.PROCESSING)
                    .event("retry")
                    .build();

            assertThat(transition.getSource()).isEqualTo(transition.getTarget());
        }
    }
}
