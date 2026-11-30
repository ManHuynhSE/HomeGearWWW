package iuh.fit.demoprj.ai.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

@Service
public class AiChatService {
    private static final Logger logger = LoggerFactory.getLogger(AiChatService.class);

    private final ObjectProvider<ChatClient> storeChatClient;
    private final ObjectProvider<ChatClient> adminChatClient;
    private final ChatMemory chatMemory;

    public AiChatService(@Qualifier("storeChatClient") ObjectProvider<ChatClient> storeChatClient,
                         @Qualifier("adminChatClient") ObjectProvider<ChatClient> adminChatClient,
                         ChatMemory chatMemory) {
        this.storeChatClient = storeChatClient;
        this.adminChatClient = adminChatClient;
        this.chatMemory = chatMemory;
    }

    public String answerStoreQuestion(String message, String conversationId) {
        return answer(storeChatClient.getIfAvailable(), message, conversationId);
    }

    public String answerAdminQuestion(String message, String conversationId) {
        return answer(adminChatClient.getIfAvailable(), message, conversationId);
    }

    public void clearConversation(String conversationId) {
        chatMemory.clear(conversationId);
    }

    private String answer(ChatClient chatClient, String message, String conversationId) {
        if (chatClient == null) {
            throw new AiServiceUnavailableException();
        }
        try {
            ChatResponse chatResponse = chatClient.prompt()
                    .user(message)
                    .advisors(advisors -> advisors.param(ChatMemory.CONVERSATION_ID, conversationId))
                    .call()
                    .chatResponse();
            Generation result = chatResponse.getResult();
            String reply = result.getOutput().getText();
            if (reply == null || reply.isBlank()) {
                throw new IllegalStateException("AI provider returned an empty response.");
            }
            String finishReason = result.getMetadata() == null ? null : result.getMetadata().getFinishReason();
            if ("MAX_TOKENS".equals(finishReason)) {
                logger.warn("AI reply stopped at the output token limit (finishReason=MAX_TOKENS) for conversation {}.",
                        conversationId);
            }
            return reply;
        } catch (RuntimeException exception) {
            throw AiProviderException.from(exception);
        }
    }
}
