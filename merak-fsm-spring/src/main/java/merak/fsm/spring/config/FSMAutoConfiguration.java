package merak.fsm.spring.config;

import merak.fsm.core.StateMachineRegistry;
import merak.fsm.spring.registry.FSMAnnotationScanner;
import merak.fsm.spring.registry.FSMEngineFactory;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * @author zshuo336@gmail.com
 *
 * FSM Auto Configuration - Spring Boot Auto-configuration for FSM
 */
@Slf4j
@Configuration
@EnableConfigurationProperties(FSMProperties.class)
@ConditionalOnProperty(prefix = "fsm", name = "enabled", havingValue = "true", matchIfMissing = true)
public class FSMAutoConfiguration {

    public FSMAutoConfiguration() {
        log.info("FSM Auto-Configuration initialized");
    }

    /**
     * State machine registry bean
     */
    @Bean
    @ConditionalOnMissingBean
    public StateMachineRegistry stateMachineRegistry() {
        return new StateMachineRegistry();
    }

    /**
     * FSM annotation scanner bean
     */
    @Bean
    @ConditionalOnMissingBean
    public FSMAnnotationScanner fsmAnnotationScanner() {
        return new FSMAnnotationScanner();
    }

    /**
     * FSM engine factory bean
     */
    @Bean
    @ConditionalOnMissingBean
    public FSMEngineFactory fsmEngineFactory(StateMachineRegistry registry, FSMAnnotationScanner scanner) {
        return new FSMEngineFactory(registry, scanner);
    }
}
