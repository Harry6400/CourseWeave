package com.smartcourse.backend.teaching.service;

import com.smartcourse.backend.common.BusinessException;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class AiChatServiceTest {
    @Test
    void directIsExplicitUsesConfiguredEndpointAndDoesNotRetryOrFallBack() throws Exception {
        var dify = mock(DifyGatewayService.class);
        var chat = new AiChatService(dify);
        var calls = new AtomicInteger();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/chat/completions", exchange -> {
            try (exchange) {
                String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                calls.incrementAndGet();
                if (!"Bearer local-test".equals(exchange.getRequestHeaders().getFirst("Authorization"))
                        || !body.contains("test-model") || !body.contains("test-chapter")) {
                    exchange.sendResponseHeaders(400, -1);
                    return;
                }
                if (calls.get() > 1) {
                    exchange.sendResponseHeaders(429, -1);
                    return;
                }
                byte[] answer = """
                        {"choices":[{"message":{"content":"test-result"}}]}
                        """.getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, answer.length);
                exchange.getResponseBody().write(answer);
            }
        });
        server.start();
        try {
            ReflectionTestUtils.setField(chat, "provider", "disabled");
            assertThatThrownBy(() -> chat.generateKnowledgeGraphDraft("test-chapter")).hasMessageContaining("未启用");
            ReflectionTestUtils.setField(chat, "provider", "direct");
            ReflectionTestUtils.setField(chat, "model", "test-model");
            ReflectionTestUtils.setField(chat, "apiKey", "local-test");
            ReflectionTestUtils.setField(chat, "baseUrl", "http://example.invalid/v1");
            assertThatThrownBy(() -> chat.generateKnowledgeGraphDraft("test-chapter")).hasMessageContaining("HTTPS");
            assertThat(calls.get()).isZero();
            ReflectionTestUtils.setField(chat, "baseUrl", "http://127.0.0.1:" + server.getAddress().getPort() + "/v1/");
            assertThat(chat.generateKnowledgeGraphDraft("test-chapter")).isEqualTo("test-result");
            assertThatThrownBy(() -> chat.generateCourseCatalogDraft("test-chapter"))
                    .isInstanceOf(BusinessException.class).hasMessageContaining("429");
            assertThat(calls.get()).isEqualTo(2);
            verifyNoInteractions(dify);
        } finally {
            server.stop(0);
        }
    }
}
