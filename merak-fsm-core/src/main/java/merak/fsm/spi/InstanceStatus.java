package merak.fsm.spi;

/**
 * @author zshuo336@gmail.com
 *
 * State Machine Instance Status
 */
public enum InstanceStatus {

    /**
     * Instance is running
     */
    RUNNING,

    /**
     * Instance is paused (e.g., user exited app)
     */
    PAUSED,

    /**
     * Instance completed successfully (reached final state)
     */
    COMPLETED,

    /**
     * Instance failed due to error
     */
    FAILED,

    /**
     * Instance was cancelled
     */
    CANCELLED
}
