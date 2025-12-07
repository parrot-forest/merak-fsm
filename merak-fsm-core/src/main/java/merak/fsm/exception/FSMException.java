package merak.fsm.exception;

/**
 * @author zshuo336@gmail.com
 *
 * FSM Exception - Base exception for FSM operations
 */
public class FSMException extends RuntimeException {

    private final String instanceId;
    private final String machineId;

    public FSMException(String message) {
        super(message);
        this.instanceId = null;
        this.machineId = null;
    }

    public FSMException(String message, Throwable cause) {
        super(message, cause);
        this.instanceId = null;
        this.machineId = null;
    }

    public FSMException(String message, String instanceId, String machineId) {
        super(message);
        this.instanceId = instanceId;
        this.machineId = machineId;
    }

    public FSMException(String message, String instanceId, String machineId, Throwable cause) {
        super(message, cause);
        this.instanceId = instanceId;
        this.machineId = machineId;
    }

    public String getInstanceId() {
        return instanceId;
    }

    public String getMachineId() {
        return machineId;
    }
}
