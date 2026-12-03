package com.birdland.club;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.nio.charset.StandardCharsets;
import java.net.URI;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.config.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class ApiController {
    private final RoomService rooms;
    private final TopsterService profiles;
    private final Map<String,Deque<Long>> attempts=new ConcurrentHashMap<>();
    @Value("${app.web-origin}") String origin;
    @Value("${app.secure-cookie}") boolean secureCookie;
    @Value("${app.livekit-url:}") String livekitUrl;
    @Value("${app.livekit-api-key:}") String livekitKey;
    @Value("${app.livekit-api-secret:}") String livekitSecret;
    ApiController(RoomService rooms,TopsterService profiles) { this.rooms=rooms; this.profiles=profiles; }
    private void limit(HttpServletRequest req,String action,int max) {
        String key=req.getRemoteAddr()+":"+action; long now=System.currentTimeMillis();
        Deque<Long> times=attempts.computeIfAbsent(key,k->new ArrayDeque<>());
        synchronized(times) { while(!times.isEmpty() && times.peekFirst()<now-60000) times.removeFirst(); if(times.size()>=max) throw new ApiException(HttpStatus.TOO_MANY_REQUESTS,"잠시 후 다시 시도해 주세요."); times.addLast(now); }
    }
    private String cookieName(UUID id) { return "bc_"+id; }
    private void cookie(HttpServletResponse res,UUID roomId,String token) {
        ResponseCookie cookie=ResponseCookie.from(cookieName(roomId),token).httpOnly(true).secure(secureCookie).sameSite("Lax").path("/").maxAge(java.time.Duration.ofDays(30)).build();
        res.addHeader(HttpHeaders.SET_COOKIE,cookie.toString());
    }
    private Map<String,Object> actor(UUID roomId,HttpServletRequest req) {
        String token=null,profileToken=null; if(req.getCookies()!=null) for(var c:req.getCookies()) {
            if(c.getName().equals(cookieName(roomId))) token=c.getValue();
            if(c.getName().equals("bc_profile")) profileToken=c.getValue();
        }
        return rooms.actor(roomId,token,profileToken);
    }
    private TopsterService.Identity profile(HttpServletRequest req,HttpServletResponse res) {
        String token=null; if(req.getCookies()!=null) for(var c:req.getCookies()) if("bc_profile".equals(c.getName())) token=c.getValue();
        var identity=profiles.ensure(token);
        if(identity.created()) res.addHeader(HttpHeaders.SET_COOKIE,ResponseCookie.from("bc_profile",identity.token()).httpOnly(true).secure(secureCookie).sameSite("Lax").path("/").maxAge(java.time.Duration.ofDays(365)).build().toString());
        return identity;
    }
    private UUID uuid(String raw) { return RoomService.id(raw); }
    @GetMapping("/health") public Map<String,String> health() { return Map.of("status","ok"); }
    @GetMapping("/rooms/mine") public Object mine(HttpServletRequest req,HttpServletResponse res) {
        Map<UUID,String> tokens=new LinkedHashMap<>();
        if(req.getCookies()!=null) for(var cookie:req.getCookies()) if(cookie.getName().startsWith("bc_") && tokens.size()<100) {
            try { tokens.put(UUID.fromString(cookie.getName().substring(3)),cookie.getValue()); } catch(IllegalArgumentException ignored) {}
        }
        return rooms.mine(tokens,profile(req,res).id());
    }
    @PostMapping("/rooms") public Map<String,Object> create(@RequestBody Map<String,Object> body,HttpServletRequest req,HttpServletResponse res) {
        limit(req,"create",10); var created=rooms.create(body,profile(req,res).id()); UUID id=(UUID)created.get("roomId"); cookie(res,id,(String)created.get("token")); return Map.of("roomId",id,"inviteCode",created.get("inviteCode"));
    }
    @GetMapping("/invites/{code}") public Map<String,Object> invite(@PathVariable String code,HttpServletRequest req) { limit(req,"invite",60); return rooms.invite(code); }
    @PostMapping("/rooms/join") public Map<String,Object> join(@RequestBody Map<String,Object> body,HttpServletRequest req,HttpServletResponse res) {
        limit(req,"join",20); var joined=rooms.join(body,profile(req,res).id()); UUID id=(UUID)joined.get("roomId"); cookie(res,id,(String)joined.get("token")); return Map.of("roomId",id);
    }
    @GetMapping("/rooms/{id}") public Map<String,Object> state(@PathVariable String id,HttpServletRequest req) { UUID roomId=uuid(id); return rooms.state(roomId,actor(roomId,req)); }
    @GetMapping("/rooms/{id}/participants") public Object participants(@PathVariable String id,HttpServletRequest req) { return state(id,req).get("participants"); }
    @DeleteMapping("/rooms/{id}/participants/{participantId}") public Map<String,Object> remove(@PathVariable String id,@PathVariable String participantId,HttpServletRequest req) { UUID roomId=uuid(id); rooms.remove(roomId,actor(roomId,req),uuid(participantId)); return rooms.state(roomId,actor(roomId,req)); }
    @GetMapping("/rooms/{id}/submissions") public Object submissions(@PathVariable String id,HttpServletRequest req) {
        UUID roomId=uuid(id); var state=rooms.state(roomId,actor(roomId,req));
        if(state.get("session") instanceof Map<?,?> session) return session.get("candidates");
        return Map.of("count",state.get("submissionCount"),"mine",state.get("mySubmission") == null ? Map.of() : state.get("mySubmission"));
    }
    @PutMapping("/rooms/{id}/submissions/me") public Map<String,Object> submit(@PathVariable String id,@RequestBody Map<String,Object> body,HttpServletRequest req) { UUID roomId=uuid(id); rooms.submit(roomId,actor(roomId,req),body); return rooms.state(roomId,actor(roomId,req)); }
    @PostMapping("/rooms/{id}/lock") public Map<String,Object> lock(@PathVariable String id,HttpServletRequest req) { UUID roomId=uuid(id); rooms.lock(roomId,actor(roomId,req)); return rooms.state(roomId,actor(roomId,req)); }
    @PostMapping("/rooms/{id}/start") public Map<String,Object> start(@PathVariable String id,HttpServletRequest req) { UUID roomId=uuid(id); rooms.start(roomId,actor(roomId,req)); return rooms.state(roomId,actor(roomId,req)); }
    @GetMapping("/rooms/{id}/session") public Object session(@PathVariable String id,HttpServletRequest req) { UUID roomId=uuid(id); actor(roomId,req); return rooms.session(roomId); }
    @PostMapping("/rooms/{id}/session/phase") public Map<String,Object> phase(@PathVariable String id,HttpServletRequest req) { UUID roomId=uuid(id); rooms.phase(roomId,actor(roomId,req)); return rooms.state(roomId,actor(roomId,req)); }
    @PostMapping("/rooms/{id}/session/next") public Map<String,Object> next(@PathVariable String id,@RequestBody Map<String,Object> body,HttpServletRequest req) { UUID roomId=uuid(id); rooms.next(roomId,actor(roomId,req),body); return rooms.state(roomId,actor(roomId,req)); }
    @PostMapping("/rooms/{id}/finish") public Map<String,Object> finish(@PathVariable String id,HttpServletRequest req) { UUID roomId=uuid(id); rooms.finish(roomId,actor(roomId,req)); return rooms.state(roomId,actor(roomId,req)); }
    @GetMapping("/rooms/{id}/summary") public Object summary(@PathVariable String id,HttpServletRequest req) { UUID roomId=uuid(id); actor(roomId,req); return rooms.summary(roomId); }
    @PostMapping("/rooms/{id}/voice-token") public Map<String,Object> voice(@PathVariable String id,HttpServletRequest req) {
        UUID roomId=uuid(id); var participant=actor(roomId,req);
        if(livekitUrl.isBlank()||livekitKey.isBlank()||livekitSecret.isBlank()) throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,"음성 대화가 아직 설정되지 않았습니다.");
        try {
            long exp=Instant.now().getEpochSecond()+3600;
            String header=b64("{\"alg\":\"HS256\",\"typ\":\"JWT\"}");
            String publishSources="HOST".equals(participant.get("role"))?"[\"microphone\",\"screen_share_audio\"]":"[\"microphone\"]";
            String payload=b64("{\"iss\":\""+livekitKey+"\",\"sub\":\""+participant.get("id")+"\",\"name\":\""+safeJson((String)participant.get("display_name"))+"\",\"iat\":"+Instant.now().getEpochSecond()+",\"exp\":"+exp+",\"video\":{\"roomJoin\":true,\"room\":\""+roomId+"\",\"canPublish\":true,\"canPublishSources\":"+publishSources+",\"canSubscribe\":true}}");
            String data=header+"."+payload; Mac mac=Mac.getInstance("HmacSHA256"); mac.init(new SecretKeySpec(livekitSecret.getBytes(StandardCharsets.UTF_8),"HmacSHA256"));
            String socketUrl=livekitUrl;
            if(("localhost".equals(req.getServerName())||"127.0.0.1".equals(req.getServerName()))&&req.getHeader("Origin")!=null) {
                try { String originHost=URI.create(req.getHeader("Origin")).getHost(); if(originHost!=null&&!originHost.equals("localhost")&&!originHost.equals("127.0.0.1")) socketUrl=(req.isSecure()?"wss://":"ws://")+originHost+":7880"; }
                catch(Exception ignored) {}
            }
            return Map.of("url",socketUrl,"token",data+"."+Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal(data.getBytes(StandardCharsets.UTF_8))));
        } catch(Exception e) { throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR,"음성 연결 토큰을 만들지 못했습니다."); }
    }
    private String safeJson(String s) { return s.replace("\\","\\\\").replace("\"","\\\"").replace("\n"," ").replace("\r"," "); }
    private String b64(String s) { return Base64.getUrlEncoder().withoutPadding().encodeToString(s.getBytes(StandardCharsets.UTF_8)); }
    @ExceptionHandler(ApiException.class) public ResponseEntity<Map<String,Object>> apiError(ApiException e) { return ResponseEntity.status(e.status).body(Map.of("error",e.getMessage())); }
    @ExceptionHandler(org.springframework.dao.DuplicateKeyException.class) public ResponseEntity<Map<String,Object>> duplicate() { return ResponseEntity.status(409).body(Map.of("error","이미 처리된 요청입니다.")); }
}
