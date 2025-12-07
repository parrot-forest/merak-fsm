package merak.fsm.spi;

import java.util.function.Consumer;

/**
 * @author zshuo336@gmail.com
 *
 * LLM Gateway SPI - Interface for LLM invocation
 * Applications can implement this interface to bridge to actual LLM service
 */
public interface LLMGateway {

    /**
     * Synchronous LLM call
     *
     * @param request LLM request
     * @return LLM response
     */
    LLMResponse chat(LLMRequest request);

    /**
     * Streaming LLM call
     *
     * @param request           LLM request
     * @param tokenConsumer     consumer for each token
     * @param completedConsumer consumer when completed
     */
    void streamChat(LLMRequest request, Consumer<String> tokenConsumer, Consumer<String> completedConsumer);
}
