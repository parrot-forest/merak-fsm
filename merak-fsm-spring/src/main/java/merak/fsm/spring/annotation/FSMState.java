package merak.fsm.spring.annotation;

import java.lang.annotation.*;
import merak.fsm.definition.StateType;

/**
 * @author zshuo336@gmail.com
 *     <p>Defines a state in the state machine
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface FSMState {

  /** State name (must match enum value) */
  String value();

  /** State type (INITIAL, NORMAL, FINAL) */
  StateType type() default StateType.NORMAL;

  /** Timeout in milliseconds (0 = no timeout) */
  long timeoutMs() default 0;

  /** Target state when timeout occurs */
  String timeoutTarget() default "";

  /**
   * Delivery availability hint in milliseconds after entering FINAL state returned as
   * outputAvailableAt; never blocks the execution thread. Only effective for FINAL state type.
   * Callers may schedule delivery using the returned timestamp.
   */
  long completionDelayMs() default 0;

  /** State description */
  String description() default "";
}
