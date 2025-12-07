package merak.fsm.spring.annotation;

import java.lang.annotation.*;

/**
 * @author zshuo336@gmail.com
 *
 * Actions to execute when exiting a state
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface OnExit {

    /**
     * Actions to execute
     */
    Action[] value();
}
