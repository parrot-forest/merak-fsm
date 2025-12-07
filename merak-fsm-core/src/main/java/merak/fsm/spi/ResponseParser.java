package merak.fsm.spi;

import java.util.Map;

/**
 * @author zshuo336@gmail.com
 *
 * Response Parser SPI - Interface for parsing LLM responses
 * Applications can implement this to extract structured data from LLM output
 */
public interface ResponseParser {

    /**
     * Parse LLM response content
     *
     * @param content    raw LLM response content
     * @param expectType expected result type (e.g., "mode", "json", "boolean")
     * @return parsed result as a map
     */
    Map<String, Object> parse(String content, String expectType);

    /**
     * Get parser ID
     *
     * @return unique identifier for this parser
     */
    String getParserId();
}
