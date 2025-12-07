package merak.fsm.spi;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

/**
 * @author zshuo336@gmail.com
 *
 * LLM Response DTO
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LLMResponse {

    /**
     * Response content from LLM
     */
    private String content;

    /**
     * Whether the call was successful
     */
    private boolean success;

    /**
     * Error message if failed
     */
    private String errorMsg;

    /**
     * Additional metadata (tokens used, model info, etc.)
     */
    private Map<String, Object> metadata;

    public static LLMResponse success(String content) {
        return LLMResponse.builder()
                .content(content)
                .success(true)
                .build();
    }

    public static LLMResponse fail(String errorMsg) {
        return LLMResponse.builder()
                .success(false)
                .errorMsg(errorMsg)
                .build();
    }
}
