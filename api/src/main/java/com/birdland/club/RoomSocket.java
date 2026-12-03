package com.birdland.club;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.socket.*;
import org.springframework.web.socket.config.annotation.*;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;

@Configuration
@EnableWebSocket
public class RoomSocket extends TextWebSocketHandler implements WebSocketConfigurer {
    private final Map<String,Set<WebSocketSession>> rooms = new ConcurrentHashMap<>();
    private final RoomServiceLazy service;
    @Value("${app.web-origin}") String origin;
    public RoomSocket(RoomServiceLazy service) { this.service=service; }
    @Override public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(this,"/ws/rooms/{roomId}").addInterceptors(new HandshakeInterceptor() {
            @Override public boolean beforeHandshake(ServerHttpRequest req, ServerHttpResponse res, WebSocketHandler handler, Map<String,Object> attrs) {
                try {
                    String path=req.getURI().getPath(), roomId=path.substring(path.lastIndexOf('/')+1);
                    String cookie=req.getHeaders().getFirst("Cookie"), token=null,profileToken=null;
                    if (cookie!=null) for (String part:cookie.split(";")) {
                        String[] kv=part.trim().split("=",2);
                        if (kv.length==2 && kv[0].equals("bc_"+roomId)) token=kv[1];
                        if (kv.length==2 && kv[0].equals("bc_profile")) profileToken=kv[1];
                    }
                    var actor=service.get().actor(UUID.fromString(roomId),token,profileToken); attrs.put("roomId",roomId); attrs.put("participantId",actor.get("id").toString()); return true;
                } catch(Exception e) { return false; }
            }
            @Override public void afterHandshake(ServerHttpRequest req, ServerHttpResponse res, WebSocketHandler handler, Exception ex) {}
        }).setAllowedOrigins(origin);
    }
    @Override public void afterConnectionEstablished(WebSocketSession session) {
        String roomId=(String)session.getAttributes().get("roomId"); rooms.computeIfAbsent(roomId,k->ConcurrentHashMap.newKeySet()).add(session);
    }
    @Override public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        String roomId=(String)session.getAttributes().get("roomId"); Set<WebSocketSession> clients=rooms.get(roomId); if(clients!=null) clients.remove(session);
    }
    public void broadcast(String roomId,String type,String eventId,String occurredAt,Long version) {
        Set<WebSocketSession> clients=rooms.get(roomId); if(clients==null) return;
        String message="{\"type\":\""+type+"\",\"roomId\":\""+roomId+"\",\"eventId\":\""+eventId+"\",\"occurredAt\":\""+occurredAt+"\",\"sessionVersion\":"+(version==null?"null":version)+",\"payload\":{}}";
        for (WebSocketSession client:clients) try { if(client.isOpen()) synchronized(client) { client.sendMessage(new TextMessage(message)); } } catch(Exception ignored) {}
    }
    public void kick(String roomId,String participantId) {
        Set<WebSocketSession> clients=rooms.get(roomId); if(clients==null) return;
        for (WebSocketSession client:clients) if(participantId.equals(client.getAttributes().get("participantId"))) try { client.close(CloseStatus.POLICY_VIOLATION); } catch(Exception ignored) {}
    }
}
