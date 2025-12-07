package merak.fsm.router;

import merak.fsm.definition.TransitionDefinition;
import merak.fsm.spi.ConditionResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.*;

/**
 * @author zshuo336@gmail.com
 *
 * Comprehensive unit tests for RouteResult
 */
@DisplayName("RouteResult Tests")
class RouteResultTest {

    enum TestState {
        INITIAL, PROCESSING, COMPLETED
    }

    @Nested
    @DisplayName("Matched Factory Method Tests")
    class MatchedFactoryMethodTests {

        @Test
        @DisplayName("Should create matched result with transition and condition")
        void shouldCreateMatchedResultWithTransitionAndCondition() {
            TransitionDefinition<TestState> transition = TransitionDefinition.<TestState>builder()
                    .transitionId("trans_1")
                    .source(TestState.INITIAL)
                    .target(TestState.PROCESSING)
                    .build();
            ConditionResult condResult = ConditionResult.satisfied();

            RouteResult<TestState> result = RouteResult.matched(transition, condResult);

            assertThat(result.isMatched()).isTrue();
            assertThat(result.getTransition()).isSameAs(transition);
            assertThat(result.getConditionResult()).isSameAs(condResult);
            assertThat(result.getTargetState()).isEqualTo(TestState.PROCESSING);
        }

        @Test
        @DisplayName("Should create matched result with null condition result")
        void shouldCreateMatchedResultWithNullConditionResult() {
            TransitionDefinition<TestState> transition = TransitionDefinition.<TestState>builder()
                    .target(TestState.PROCESSING)
                    .build();

            RouteResult<TestState> result = RouteResult.matched(transition, null);

            assertThat(result.isMatched()).isTrue();
            assertThat(result.getConditionResult()).isNull();
        }

        @Test
        @DisplayName("Should create matched result with null transition")
        void shouldCreateMatchedResultWithNullTransition() {
            RouteResult<TestState> result = RouteResult.matched(null, ConditionResult.satisfied());

            assertThat(result.isMatched()).isTrue();
            assertThat(result.getTransition()).isNull();
            assertThat(result.getTargetState()).isNull();
        }
    }

    @Nested
    @DisplayName("NotMatched Factory Method Tests")
    class NotMatchedFactoryMethodTests {

        @Test
        @DisplayName("Should create not matched result")
        void shouldCreateNotMatchedResult() {
            RouteResult<TestState> result = RouteResult.notMatched();

            assertThat(result.isMatched()).isFalse();
            assertThat(result.getTransition()).isNull();
            assertThat(result.getConditionResult()).isNull();
            assertThat(result.getTargetState()).isNull();
        }

        @Test
        @DisplayName("Should create multiple independent not matched results")
        void shouldCreateMultipleIndependentNotMatchedResults() {
            RouteResult<TestState> r1 = RouteResult.notMatched();
            RouteResult<TestState> r2 = RouteResult.notMatched();

            assertThat(r1).isNotSameAs(r2);
        }
    }

    @Nested
    @DisplayName("GetTargetState Tests")
    class GetTargetStateTests {

        @Test
        @DisplayName("Should return target state from transition")
        void shouldReturnTargetStateFromTransition() {
            TransitionDefinition<TestState> transition = TransitionDefinition.<TestState>builder()
                    .target(TestState.COMPLETED)
                    .build();

            RouteResult<TestState> result = RouteResult.matched(transition, ConditionResult.satisfied());

            assertThat(result.getTargetState()).isEqualTo(TestState.COMPLETED);
        }

        @Test
        @DisplayName("Should return null when transition is null")
        void shouldReturnNullWhenTransitionIsNull() {
            RouteResult<TestState> result = RouteResult.<TestState>builder()
                    .matched(true)
                    .transition(null)
                    .build();

            assertThat(result.getTargetState()).isNull();
        }
    }

    @Nested
    @DisplayName("Builder Tests")
    class BuilderTests {

        @Test
        @DisplayName("Should build result with all fields")
        void shouldBuildResultWithAllFields() {
            TransitionDefinition<TestState> transition = TransitionDefinition.<TestState>builder()
                    .transitionId("custom")
                    .target(TestState.PROCESSING)
                    .build();
            ConditionResult condResult = ConditionResult.withBranch("branch", null);

            RouteResult<TestState> result = RouteResult.<TestState>builder()
                    .matched(true)
                    .transition(transition)
                    .conditionResult(condResult)
                    .build();

            assertThat(result.isMatched()).isTrue();
            assertThat(result.getTransition()).isSameAs(transition);
            assertThat(result.getConditionResult()).isSameAs(condResult);
        }

        @Test
        @DisplayName("Should have default values")
        void shouldHaveDefaultValues() {
            RouteResult<TestState> result = RouteResult.<TestState>builder().build();

            assertThat(result.isMatched()).isFalse();
            assertThat(result.getTransition()).isNull();
            assertThat(result.getConditionResult()).isNull();
        }
    }

    @Nested
    @DisplayName("No-Arg Constructor Tests")
    class NoArgConstructorTests {

        @Test
        @DisplayName("Should create instance with no-arg constructor")
        void shouldCreateInstanceWithNoArgConstructor() {
            RouteResult<TestState> result = new RouteResult<>();

            assertThat(result.isMatched()).isFalse();
            assertThat(result.getTransition()).isNull();
            assertThat(result.getConditionResult()).isNull();
        }
    }

    @Nested
    @DisplayName("All-Arg Constructor Tests")
    class AllArgConstructorTests {

        @Test
        @DisplayName("Should create instance with all-arg constructor")
        void shouldCreateInstanceWithAllArgConstructor() {
            TransitionDefinition<TestState> trans = TransitionDefinition.<TestState>builder()
                    .target(TestState.PROCESSING)
                    .build();
            ConditionResult cond = ConditionResult.satisfied();

            RouteResult<TestState> result = new RouteResult<>(true, trans, cond);

            assertThat(result.isMatched()).isTrue();
            assertThat(result.getTransition()).isSameAs(trans);
            assertThat(result.getConditionResult()).isSameAs(cond);
        }
    }

    @Nested
    @DisplayName("Setter Tests")
    class SetterTests {

        @Test
        @DisplayName("Should set all fields via setters")
        void shouldSetAllFieldsViaSetters() {
            RouteResult<TestState> result = new RouteResult<>();
            TransitionDefinition<TestState> trans = TransitionDefinition.<TestState>builder()
                    .target(TestState.COMPLETED)
                    .build();
            ConditionResult cond = ConditionResult.satisfied();

            result.setMatched(true);
            result.setTransition(trans);
            result.setConditionResult(cond);

            assertThat(result.isMatched()).isTrue();
            assertThat(result.getTransition()).isSameAs(trans);
            assertThat(result.getConditionResult()).isSameAs(cond);
        }
    }
}
