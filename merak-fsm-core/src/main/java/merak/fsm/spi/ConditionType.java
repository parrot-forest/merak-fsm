package merak.fsm.spi;

/**
 * @author zshuo336@gmail.com
 *
 * Condition Type Enum
 */
public enum ConditionType {

    /**
     * Rule-based condition (SpEL expression, etc.)
     */
    RULE,

    /**
     * LLM-based condition (use LLM to evaluate)
     */
    LLM,

    /**
     * Composite condition (AND/OR of multiple conditions)
     */
    COMPOSITE,

    /**
     * Always true (unconditional transition)
     */
    ALWAYS,

    /**
     * Auto transition - triggers automatically after @OnEntry completes
     * Does not wait for user input or external events
     * Useful for intermediate states that should immediately proceed
     */
    AUTO
}
