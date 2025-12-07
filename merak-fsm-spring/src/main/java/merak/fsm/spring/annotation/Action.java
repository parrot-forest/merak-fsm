package merak.fsm.spring.annotation;

import merak.fsm.spi.ActionType;

import java.lang.annotation.*;

/**
 * @author zshuo336@gmail.com
 *
 * Defines an action to execute
 */
@Target({ElementType.ANNOTATION_TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Repeatable(Actions.class)
public @interface Action {

    /**
     * Action type (LLM, AGENT, FLOW, FIXED)
     */
    ActionType type();

    /**
     * Handler reference
     * - LLM: themeCode
     * - AGENT: agent bean name
     * - FLOW: flow code
     * - FIXED: method reference (e.g., @beanName.methodName)
     */
    String ref();

    /**
     * Action description
     */
    String description() default "";
}
