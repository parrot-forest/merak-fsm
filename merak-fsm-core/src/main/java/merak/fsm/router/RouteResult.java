package merak.fsm.router;

import merak.fsm.definition.TransitionDefinition;
import merak.fsm.spi.ConditionResult;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * @author zshuo336@gmail.com
 *
 * Route Result - Result of routing decision
 *
 * @param <S> State enum type
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RouteResult<S> {

    /**
     * Whether a transition was matched
     */
    private boolean matched;

    /**
     * The matched transition definition
     */
    private TransitionDefinition<S> transition;

    /**
     * Condition evaluation result
     */
    private ConditionResult conditionResult;

    /**
     * Create a matched result
     */
    public static <S> RouteResult<S> matched(TransitionDefinition<S> transition, ConditionResult condResult) {
        return RouteResult.<S>builder()
                .matched(true)
                .transition(transition)
                .conditionResult(condResult)
                .build();
    }

    /**
     * Create a not-matched result
     */
    public static <S> RouteResult<S> notMatched() {
        return RouteResult.<S>builder()
                .matched(false)
                .build();
    }

    /**
     * Get target state from transition
     */
    public S getTargetState() {
        return transition != null ? transition.getTarget() : null;
    }
}
