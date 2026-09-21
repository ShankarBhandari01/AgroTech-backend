package com.farmerxential.agri.infra.websocket

import com.farmerxential.agri.core.notifications.*

import com.farmerxential.agri.infra.websocket.AppNotificationWebSocketHandler
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.web.reactive.HandlerMapping
import org.springframework.web.reactive.handler.SimpleUrlHandlerMapping
import org.springframework.web.reactive.socket.WebSocketHandler
import org.springframework.web.reactive.socket.server.support.WebSocketHandlerAdapter

@Configuration
class WebSocketConfig {

    @Bean
    fun webSocketHandlerMapping(handler: AppNotificationWebSocketHandler): HandlerMapping {
        // "/ws/notifications", NOT "/notifications". This mapping has order -1, so it beats
        // RequestMappingHandlerMapping (order 0) for any path it claims — and `spring.webflux.base-path`
        // strips /api/v1 BEFORE handler mappings run, so a REST request to /api/v1/notifications
        // arrived here as /notifications and was answered with a WebSocket handshake 400 instead of
        // JSON. A greedy order -1 mapping must not squat on a bare resource name.
        //
        // "/" stays for the same reason it always did: some clients open the socket at the root.
        val map = mapOf<String, WebSocketHandler>("/ws/notifications" to handler, "/" to handler)
        val mapping = SimpleUrlHandlerMapping()
        mapping.urlMap = map
        mapping.order = -1
        return mapping
    }

    @Bean
    fun handlerAdapter(): WebSocketHandlerAdapter {
        return WebSocketHandlerAdapter()
    }
}