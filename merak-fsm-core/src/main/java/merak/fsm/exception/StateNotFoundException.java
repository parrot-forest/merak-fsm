package merak.fsm.exception;

/**
 * @author zshuo336@gmail.com
 *
 * State Not Found Exception - Thrown when an invalid state is referenced
 */
public class StateNotFoundException extends FSMException {

    private final Object state;

    public StateNotFoundException(Object state) {
        super("State not found: " + state);
        this.state = state;
    }

    public StateNotFoundException(Object state, String machineId) {
        super("State not found: " + state + " in machine: " + machineId, null, machineId);
        this.state = state;
    }

    public Object getState() {
        return state;
    }
}
