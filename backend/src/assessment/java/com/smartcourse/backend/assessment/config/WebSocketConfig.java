package com.smartcourse.backend.assessment.config;

import com.smartcourse.backend.assessment.websocket.QaWebSocketHandler;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {

    private final QaWebSocketHandler qaWebSocketHandler;

    public WebSocketConfig(QaWebSocketHandler qaWebSocketHandler) {
        this.qaWebSocketHandler = qaWebSocketHandler;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(qaWebSocketHandler, "/ws/qa")
                .setAllowedOriginPatterns("http://127.0.0.1:*", "http://localhost:*");
    }
}
