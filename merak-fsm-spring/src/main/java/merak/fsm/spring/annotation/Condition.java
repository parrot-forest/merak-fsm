package merak.fsm.spring.annotation;

import java.lang.annotation.*;
import merak.fsm.spi.ConditionType;

/**
 * @author zshuo336@gmail.com
 *     <p>Defines a transition condition
 */
@Target({ElementType.ANNOTATION_TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface Condition {

  /** Condition type */
  ConditionType type() default ConditionType.ALWAYS;

  /**
   * Expression or reference - RULE: bounded comparison expression - LLM: prompt template reference
   */
  String expr() default "";

  /** Expected result for LLM conditions */
  String expectation() default "";
}
