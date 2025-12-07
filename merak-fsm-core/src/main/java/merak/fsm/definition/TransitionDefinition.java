package merak.fsm.definition;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * @author zshuo336@gmail.com
 *
 * Transition Definition - Defines a state transition
 *
 * @param <S> State enum type
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TransitionDefinition<S> {

    /**
     * Unique transition ID
     */
    private String transitionId;

    /**
     * Source state
     */
    private S source;

    /**
     * Target state
     */
    private S target;

    /**
     * Event that triggers this transition (optional)
     * If null, transition is condition-based
     */
    private String event;

    /**
     * Condition for this transition
     */
    private ConditionDefinition condition;

    /**
     * Actions to execute during transition
     */
    @Builder.Default
    private List<ActionDefinition> actions = new ArrayList<>();

    /**
     * Priority (higher = evaluated first)
     * Used when multiple transitions are possible
     */
    @Builder.Default
    private int priority = 0;

    /**
     * Transition description
     */
    private String description;

    /**
     * Check if this is an event-triggered transition
     */
    public boolean isEventTriggered() {
        return event != null && !event.isEmpty();
    }

    /**
     * Check if this is a condition-based transition
     */
    public boolean isConditionBased() {
        return condition != null;
    }
}
