package merak.fsm.spring.annotation;

import java.lang.annotation.*;

/**
 * @author zshuo336@gmail.com
 *
 * Defines a transition in the state machine
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Repeatable(FSMTransitions.class)
public @interface FSMTransition {

    /**
     * Source state name
     */
    String from();

    /**
     * Target state name
     */
    String to();

    /**
     * Event that triggers this transition (empty for condition-based)
     */
    String event() default "";

    /**
     * Condition for this transition
     */
    Condition condition() default @Condition;

    /**
     * Priority (higher = evaluated first)
     */
    int priority() default 0;

    /**
     * Transition description
     */
    String description() default "";
}
