package merak.fsm.definition;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * @author zshuo336@gmail.com
 *
 * State Definition - Defines a single state in the state machine
 *
 * @param <S> State enum type
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StateDefinition<S> {

    /**
     * The state value
     */
    private S state;

    /**
     * State type (INITIAL, NORMAL, FINAL)
     */
    @Builder.Default
    private StateType type = StateType.NORMAL;

    /**
     * Actions to execute when entering this state
     */
    @Builder.Default
    private List<ActionDefinition> entryActions = new ArrayList<>();

    /**
     * Actions to execute when exiting this state
     */
    @Builder.Default
    private List<ActionDefinition> exitActions = new ArrayList<>();

    /**
     * Actions to execute while in this state (on each evaluation)
     */
    @Builder.Default
    private List<ActionDefinition> duringActions = new ArrayList<>();

    /**
     * Timeout duration for this state
     * If set, auto-transition to timeoutTarget when timeout occurs
     */
    private Duration timeout;

    /**
     * Target state when timeout occurs
     */
    private S timeoutTarget;

    /**
     * Delay duration to execute after entering FINAL state
     * and after all actions/persistence completed, before returning to caller.
     * Only effective for FINAL state type.
     */
    private Duration completionDelay;

    /**
     * State description
     */
    private String description;
}
