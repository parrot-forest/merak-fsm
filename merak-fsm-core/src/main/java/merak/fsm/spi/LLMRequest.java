package merak.fsm.spi;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/**
 * @author zshuo336@gmail.com
 *
 * LLM Request DTO
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LLMRequest {

    /**
     * Unique request ID for tracing
     */
    private String requestId;

    /**
     * System prompt
     */
    private String systemPrompt;

    /**
     * User prompt / question
     */
    private String userPrompt;

    /**
     * Model name (e.g., gpt-4, claude-3)
     */
    private String model;

    /**
     * Temperature for generation
     */
    private Float temperature;

    /**
     * Chat history
     */
    private List<Message> history;

    /**
     * Extra parameters for specific providers
     */
    private Map<String, Object> extraParams;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Message {
        private String role;
        private String content;
    }
}
