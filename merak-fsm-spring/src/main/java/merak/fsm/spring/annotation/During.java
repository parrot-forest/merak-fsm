package merak.fsm.spring.annotation;

import java.lang.annotation.*;

/**
 * @author zshuo336@gmail.com
 *
 * Actions to execute while in a state (on each evaluation)
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface During {

    /**
     * Actions to execute
     */
    Action[] value();
}
