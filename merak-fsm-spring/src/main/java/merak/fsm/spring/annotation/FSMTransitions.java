package merak.fsm.spring.annotation;

import java.lang.annotation.*;

/**
 * @author zshuo336@gmail.com
 *     <p>Container for repeatable FSMTransition annotations
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface FSMTransitions {
  FSMTransition[] value();
}
