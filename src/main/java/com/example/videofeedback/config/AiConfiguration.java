package com.example.videofeedback.config;

import com.example.videofeedback.ai.HeuristicReviewAiService;
import com.example.videofeedback.ai.PromptLibrary;
import com.example.videofeedback.ai.ReviewAiService;
import com.example.videofeedback.ai.SpringAiReviewAiService;
import com.example.videofeedback.queue.HeuristicQueueTopologyAdvisor;
import com.example.videofeedback.queue.QueueTopologyAdvisor;
import com.example.videofeedback.queue.SpringAiQueueTopologyAdvisor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Chooses the reviewer. With {@code app.ai.provider=auto} (the default) the Spring AI OpenAI reviewer
 * is used when an API key is configured, otherwise the offline heuristic reviewer keeps the app
 * usable without credentials.
 */
@Configuration
public class AiConfiguration {

    private static final Logger log = LoggerFactory.getLogger(AiConfiguration.class);
    private static final String UNCONFIGURED_KEY = "not-configured";

    @Bean
    public ReviewAiService reviewAiService(AppProperties properties,
                                           ObjectProvider<ChatClient.Builder> chatClientBuilders,
                                           PromptLibrary promptLibrary,
                                           @Value("${spring.ai.openai.api-key:}") String apiKey) {
        AiProvider requested = properties.getAi().getProvider() == null
                ? AiProvider.AUTO : properties.getAi().getProvider();
        boolean keyConfigured = apiKey != null && !apiKey.isBlank()
                && !UNCONFIGURED_KEY.equalsIgnoreCase(apiKey.strip());
        boolean useOpenAi = requested == AiProvider.OPENAI
                || (requested == AiProvider.AUTO && keyConfigured);
        ChatClient.Builder builder = chatClientBuilders.getIfAvailable();

        if (useOpenAi) {
            if (!keyConfigured || builder == null) {
                throw new IllegalStateException("app.ai.provider=" + requested
                        + " needs a usable OpenAI key and ChatClient. Set OPENAI_API_KEY, "
                        + "or use app.ai.provider=heuristic.");
            }
            log.info("Review AI provider: Spring AI OpenAI ChatClient");
            return new SpringAiReviewAiService(builder.build(), promptLibrary);
        }

        log.info("Review AI provider: heuristic offline reviewer (set OPENAI_API_KEY and "
                + "app.ai.provider=openai for LLM-backed review)");
        return new HeuristicReviewAiService();
    }

    /**
     * The queue topology advisor can use the same LLM as the reviewer. It sees only aggregate
     * traffic metrics; the deterministic advisor is the fallback and the no-key default.
     */
    @Bean
    public QueueTopologyAdvisor queueTopologyAdvisor(AppProperties properties,
                                                     ObjectProvider<ChatClient.Builder> chatClientBuilders,
                                                     @Value("${spring.ai.openai.api-key:}") String apiKey) {
        HeuristicQueueTopologyAdvisor heuristic = new HeuristicQueueTopologyAdvisor(properties);
        AiProvider requested = properties.getAi().getProvider() == null
                ? AiProvider.AUTO : properties.getAi().getProvider();
        boolean keyConfigured = apiKey != null && !apiKey.isBlank()
                && !UNCONFIGURED_KEY.equalsIgnoreCase(apiKey.strip());
        boolean useOpenAi = requested == AiProvider.OPENAI
                || (requested == AiProvider.AUTO && keyConfigured);
        ChatClient.Builder builder = chatClientBuilders.getIfAvailable();
        if (useOpenAi && keyConfigured && builder != null) {
            log.info("Queue topology advisor: Spring AI OpenAI ChatClient");
            return new SpringAiQueueTopologyAdvisor(builder.build(), heuristic);
        }
        log.info("Queue topology advisor: heuristic (set OPENAI_API_KEY for LLM decisions)");
        return heuristic;
    }
}
