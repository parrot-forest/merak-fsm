package merak.fsm.spring.config;

import merak.fsm.core.StateMachineRegistry;
import merak.fsm.spring.registry.FSMAnnotationScanner;
import merak.fsm.spring.registry.FSMEngineFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.*;

/**
 * @author zshuo336@gmail.com
 *
 * Comprehensive unit tests for FSMAutoConfiguration
 */
@DisplayName("FSMAutoConfiguration Tests")
class FSMAutoConfigurationTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(FSMAutoConfiguration.class));

    @Nested
    @DisplayName("Default Configuration Tests")
    class DefaultConfigurationTests {

        @Test
        @DisplayName("Should create StateMachineRegistry bean")
        void shouldCreateStateMachineRegistryBean() {
            contextRunner.run(context -> {
                assertThat(context).hasSingleBean(StateMachineRegistry.class);
            });
        }

        @Test
        @DisplayName("Should create FSMAnnotationScanner bean")
        void shouldCreateFSMAnnotationScannerBean() {
            contextRunner.run(context -> {
                assertThat(context).hasSingleBean(FSMAnnotationScanner.class);
            });
        }

        @Test
        @DisplayName("Should create FSMEngineFactory bean")
        void shouldCreateFSMEngineFactoryBean() {
            contextRunner.run(context -> {
                assertThat(context).hasSingleBean(FSMEngineFactory.class);
            });
        }

        @Test
        @DisplayName("Should enable configuration properties")
        void shouldEnableConfigurationProperties() {
            contextRunner.run(context -> {
                assertThat(context).hasSingleBean(FSMProperties.class);
            });
        }
    }

    @Nested
    @DisplayName("Conditional Configuration Tests")
    class ConditionalConfigurationTests {

        @Test
        @DisplayName("Should be enabled by default")
        void shouldBeEnabledByDefault() {
            contextRunner.run(context -> {
                assertThat(context).hasBean("stateMachineRegistry");
            });
        }

        @Test
        @DisplayName("Should be disabled when fsm.enabled is false")
        void shouldBeDisabledWhenPropertyIsFalse() {
            contextRunner
                    .withPropertyValues("fsm.enabled=false")
                    .run(context -> {
                        assertThat(context).doesNotHaveBean(StateMachineRegistry.class);
                    });
        }

        @Test
        @DisplayName("Should be enabled when fsm.enabled is true")
        void shouldBeEnabledWhenPropertyIsTrue() {
            contextRunner
                    .withPropertyValues("fsm.enabled=true")
                    .run(context -> {
                        assertThat(context).hasSingleBean(StateMachineRegistry.class);
                    });
        }
    }

    @Nested
    @DisplayName("ConditionalOnMissingBean Tests")
    class ConditionalOnMissingBeanTests {

        @Test
        @DisplayName("Should not override existing StateMachineRegistry bean")
        void shouldNotOverrideExistingStateMachineRegistryBean() {
            contextRunner
                    .withBean("customRegistry", StateMachineRegistry.class, StateMachineRegistry::new)
                    .run(context -> {
                        assertThat(context).hasSingleBean(StateMachineRegistry.class);
                        assertThat(context).hasBean("customRegistry");
                        assertThat(context).doesNotHaveBean("stateMachineRegistry");
                    });
        }

        @Test
        @DisplayName("Should not override existing FSMAnnotationScanner bean")
        void shouldNotOverrideExistingFSMAnnotationScannerBean() {
            contextRunner
                    .withBean("customScanner", FSMAnnotationScanner.class, FSMAnnotationScanner::new)
                    .run(context -> {
                        assertThat(context).hasSingleBean(FSMAnnotationScanner.class);
                        assertThat(context).hasBean("customScanner");
                    });
        }
    }

    @Nested
    @DisplayName("FSMProperties Tests")
    class FSMPropertiesTests {

        @Test
        @DisplayName("Should load default properties")
        void shouldLoadDefaultProperties() {
            contextRunner.run(context -> {
                FSMProperties props = context.getBean(FSMProperties.class);
                assertThat(props).isNotNull();
                assertThat(props.isEnabled()).isTrue();
            });
        }

        @Test
        @DisplayName("Should load custom properties")
        void shouldLoadCustomProperties() {
            contextRunner
                    .withPropertyValues(
                            "fsm.enabled=true",
                            "fsm.persistence.type=redis",
                            "fsm.persistence.redis-ttl-hours=48"
                    )
                    .run(context -> {
                        FSMProperties props = context.getBean(FSMProperties.class);
                        assertThat(props.isEnabled()).isTrue();
                        assertThat(props.getPersistence().getType()).isEqualTo("redis");
                        assertThat(props.getPersistence().getRedisTtlHours()).isEqualTo(48);
                    });
        }
    }

    @Nested
    @DisplayName("Bean Wiring Tests")
    class BeanWiringTests {

        @Test
        @DisplayName("Should wire FSMEngineFactory with dependencies")
        void shouldWireFSMEngineFactoryWithDependencies() {
            contextRunner.run(context -> {
                FSMEngineFactory factory = context.getBean(FSMEngineFactory.class);
                assertThat(factory).isNotNull();

                // Verify it can be used
                StateMachineRegistry registry = context.getBean(StateMachineRegistry.class);
                assertThat(registry).isNotNull();
            });
        }
    }
}
