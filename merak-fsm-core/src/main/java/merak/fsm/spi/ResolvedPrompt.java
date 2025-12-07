package merak.fsm.spi;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * @author zshuo336@gmail.com
 *
 * Resolved Prompt DTO - Result of prompt resolution
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ResolvedPrompt {

    /**
     * System prompt after template filling
     */
    private String systemPrompt;

    /**
     * User prompt after template filling
     */
    private String userPrompt;

    /**
     * Model to use
     */
    private String model;

    /**
     * Temperature setting
     */
    private Float temperature;

    /**
     * Response format (optional, e.g., json_object)
     */
    private String responseFormat;
}
