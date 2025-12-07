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
 * State Machine Definition - The blueprint of a state machine
 *
 * @param <S> State enum type
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StateMachineDefinition<S> {

    /**
     * Unique machine ID
     */
    private String machineId;

    /**
     * Machine name for display
     */
    private String name;

    /**
     * Machine description
     */
    private String description;

    /**
     * State enum class
     */
    private Class<S> stateClass;

    /**
     * Initial state
     */
    private S initialState;

    /**
     * All state definitions
     */
    @Builder.Default
    private List<StateDefinition<S>> states = new ArrayList<>();

    /**
     * All transition definitions
     */
    @Builder.Default
    private List<TransitionDefinition<S>> transitions = new ArrayList<>();

    /**
     * Get state definition by state
     *
     * @param state state to find
     * @return state definition or null
     */
    public StateDefinition<S> getStateDefinition(S state) {
        return states.stream()
                .filter(s -> s.getState().equals(state))
                .findFirst()
                .orElse(null);
    }

    /**
     * Get all transitions from a state
     *
     * @param fromState source state
     * @return list of transitions
     */
    public List<TransitionDefinition<S>> getTransitionsFrom(S fromState) {
        return transitions.stream()
                .filter(t -> t.getSource().equals(fromState))
                .toList();
    }

    /**
     * Check if a state is final
     *
     * @param state state to check
     * @return true if final state
     */
    public boolean isFinalState(S state) {
        StateDefinition<S> def = getStateDefinition(state);
        return def != null && def.getType() == StateType.FINAL;
    }
}
