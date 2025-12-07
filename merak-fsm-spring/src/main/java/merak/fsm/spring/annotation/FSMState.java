package merak.fsm.spring.annotation;

import merak.fsm.definition.StateType;

import java.lang.annotation.*;

/**
 * @author zshuo336@gmail.com
 *
 * Defines a state in the state machine
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface FSMState {

    /**
     * State name (must match enum value)
     */
    String value();

    /**
     * State type (INITIAL, NORMAL, FINAL)
     */
    StateType type() default StateType.NORMAL;

    /**
     * Timeout in milliseconds (0 = no timeout)
     */
    long timeoutMs() default 0;

    /**
     * Target state when timeout occurs
     */
    String timeoutTarget() default "";

    /**
     * Delay in milliseconds to execute after entering FINAL state
     * and after all actions/persistence completed, before returning to caller.
     * Only effective for FINAL state type.
     * Useful for cleanup tasks, rate limiting, etc.
     */
    long completionDelayMs() default 0;

    /**
     * State description
     */
    String description() default "";
}
