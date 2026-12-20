package com.smartcourse.backend.teaching.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.teaching.dto.StudioRequests.Trial;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.util.ReflectionTestUtils.setField;

class GraphTrialTest {
    @Test
    void validatesBothInputsBeforeCallingAnyModel() {
        var chat = mock(AiChatService.class);
        var trial = new GraphTrial(chat);
        assertThatThrownBy(() -> trial.compare("Python", new Trial("材料", "相同", "相同")))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> trial.compare("Python", new Trial("材料", "原版", "示例 student@example.org")))
                .isInstanceOf(BusinessException.class).hasMessageContaining("脱敏");
        verifyNoInteractions(chat);
    }

    @Test
    void sendsTwoDifferentInstructionsWithIdenticalSourceToLoopbackOnly() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var requests = new CopyOnWriteArrayList<String>();
        server.createContext("/v1/chat/completions", exchange -> {
            try (exchange) {
                requests.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                byte[] response = ("{\"choices\":[{\"message\":{\"content\":\"result-" + requests.size()
                        + "\"}}]}").getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, response.length);
                exchange.getResponseBody().write(response);
            }
        });
        server.start();
        try {
            var chat = new AiChatService(mock(DifyGatewayService.class));
            setField(chat, "provider", "direct");
            setField(chat, "apiKey", "local-fixture");
            setField(chat, "model", "local-fixture");
            setField(chat, "baseUrl", "http://127.0.0.1:" + server.getAddress().getPort() + "/v1");
            var pair = new GraphTrial(chat).compare("Python", new Trial("文件读取\n多键连接", "强调读表", "强调连接键"));
            assertThat(pair).isEqualTo(new GraphTrial.Pair("result-1", "result-2"));
            assertThat(requests).hasSize(2);
            var json = new ObjectMapper();
            var first = json.readTree(requests.get(0)).get("messages");
            var next = json.readTree(requests.get(1)).get("messages");
            assertThat(first.at("/0/content").asText()).contains("强调读表");
            assertThat(next.at("/0/content").asText()).contains("强调连接键");
            assertThat(first.get(1)).isEqualTo(next.get(1));
            assertThat(first.at("/1/content").asText()).contains("多键连接", "文件读取");
        } finally {
            server.stop(0);
        }
    }
}
