package merak.fsm.exception;

/**
 * @author zshuo336@gmail.com
 *
 * Instance Not Found Exception - Thrown when an instance cannot be found
 */
public class InstanceNotFoundException extends FSMException {

    public InstanceNotFoundException(String instanceId) {
        super("Instance not found: " + instanceId, instanceId, null);
    }

    public InstanceNotFoundException(String instanceId, String machineId) {
        super("Instance not found: " + instanceId + " for machine: " + machineId, instanceId, machineId);
    }
}
