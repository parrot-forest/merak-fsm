package merak.fsm.spring.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @author zshuo336@gmail.com
 *
 * FSM Configuration Properties
 */
@Data
@ConfigurationProperties(prefix = "fsm")
public class FSMProperties {

    /**
     * Whether to enable FSM auto-configuration
     */
    private boolean enabled = true;

    /**
     * Persistence configuration
     */
    private Persistence persistence = new Persistence();

    /**
     * Timeout configuration
     */
    private Timeout timeout = new Timeout();

    @Data
    public static class Persistence {
        /**
         * Persistence type: memory, redis, tiered
         */
        private String type = "memory";

        /**
         * Redis key prefix for FSM instances
         */
        private String redisPrefix = "fsm:instance:";

        /**
         * Redis TTL in hours
         */
        private int redisTtlHours = 24;

        /**
         * Whether to sync to database asynchronously
         */
        private boolean asyncDbSync = true;
    }

    @Data
    public static class Timeout {
        /**
         * Whether to enable timeout handling
         */
        private boolean enabled = true;

        /**
         * Timeout check interval in seconds
         */
        private int checkIntervalSeconds = 5;
    }
}
