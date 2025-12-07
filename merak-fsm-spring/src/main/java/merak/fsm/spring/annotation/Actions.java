package merak.fsm.spring.annotation;

import java.lang.annotation.*;

/**
 * @author zshuo336@gmail.com
 *     <p>Container for repeatable Action annotations
 */
@Target({ElementType.ANNOTATION_TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface Actions {
  Action[] value();
}
