package merak.fsm.spring.annotation;

import merak.fsm.spi.ConditionType;

import java.lang.annotation.*;

/**
 * @author zshuo336@gmail.com
 *
 * Defines a transition condition
 */
@Target({ElementType.ANNOTATION_TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface Condition {

    /**
     * Condition type
     */
    ConditionType type() default ConditionType.ALWAYS;

    /**
     * Expression or reference
     * - RULE: SpEL expression
     * - LLM: prompt template reference
     */
    String expr() default "";

    /**
     * Expected result for LLM conditions
     */
    String expectation() default "";
}
