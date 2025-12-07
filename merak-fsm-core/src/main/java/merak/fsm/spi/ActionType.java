package merak.fsm.spi;

/**
 * @author zshuo336@gmail.com
 *
 * Action Type Enum
 */
public enum ActionType {

    /**
     * Direct LLM call
     */
    LLM,

    /**
     * Invoke an application-provided agent
     */
    AGENT,

    /**
     * Execute an application-provided workflow
     */
    FLOW,

    /**
     * Fixed Java method call
     */
    FIXED,

    /**
     * Composite action (sequence of multiple actions)
     */
    COMPOSITE,

    /**
     * No-op action
     */
    NOOP
}
