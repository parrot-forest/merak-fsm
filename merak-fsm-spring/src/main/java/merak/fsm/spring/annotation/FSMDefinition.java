package merak.fsm.spring.annotation;

import org.springframework.stereotype.Component;

import java.lang.annotation.*;

/**
 * @author zshuo336@gmail.com
 *
 * Marks a class as a state machine definition
 * The class should contain methods annotated with @FSMState and @FSMTransition
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Component
public @interface FSMDefinition {

    /**
     * Unique machine ID
     */
    String machineId();

    /**
     * State enum class
     */
    Class<? extends Enum<?>> stateEnum();

    /**
     * Machine name for display
     */
    String name() default "";

    /**
     * Machine description
     */
    String description() default "";
}
