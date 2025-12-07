package merak.fsm.spi;

import java.util.Map;

/**
 * @author zshuo336@gmail.com
 *
 * Prompt Resolver SPI - Interface for resolving prompt templates
 * Applications can implement this to integrate with existing prompt management
 */
public interface PromptResolver {

    /**
     * Resolve prompt template
     *
     * @param templateRef template reference (e.g., themeCode)
     * @param params      parameters to fill the template
     * @return resolved prompt
     */
    ResolvedPrompt resolve(String templateRef, Map<String, Object> params);
}
