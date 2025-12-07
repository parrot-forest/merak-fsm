package merak.fsm.spring.config;

import lombok.extern.slf4j.Slf4j;
import merak.fsm.core.StateMachineRegistry;
import merak.fsm.spring.registry.FSMAnnotationScanner;
import merak.fsm.spring.registry.FSMEngineFactory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/**
 * @author zshuo336@gmail.com
 *     <p>FSM Auto Configuration - Spring Boot Auto-configuration for FSM
 */
@Slf4j
@AutoConfiguration
@EnableConfigurationProperties(FSMProperties.class)
@ConditionalOnProperty(
    prefix = "fsm",
    name = "enabled",
    havingValue = "true",
    matchIfMissing = true)
public class FSMAutoConfiguration {

  public FSMAutoConfiguration() {
    log.info("FSM Auto-Configuration initialized");
  }

  /** State machine registry bean */
  @Bean
  @ConditionalOnMissingBean
  public StateMachineRegistry stateMachineRegistry() {
    return new StateMachineRegistry();
  }

  /** FSM annotation scanner bean */
  @Bean
  @ConditionalOnMissingBean
  public static FSMAnnotationScanner fsmAnnotationScanner() {
    return new FSMAnnotationScanner();
  }

  /** FSM engine factory bean */
  @Bean
  @ConditionalOnMissingBean
  public FSMEngineFactory fsmEngineFactory(
      StateMachineRegistry registry, FSMAnnotationScanner scanner) {
    return new FSMEngineFactory(registry, scanner);
  }
}
