package com.birdland.club;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/profile")
public class ProfileController {
    private final TopsterService profiles;
    private final RoomService rooms;
    private final Map<String,Deque<Long>> attempts=new ConcurrentHashMap<>();
    @Value("${app.secure-cookie}") boolean secureCookie;
    ProfileController(TopsterService profiles,RoomService rooms) { this.profiles=profiles; this.rooms=rooms; }
    private String token(HttpServletRequest req) {
        if(req.getCookies()!=null) for(var cookie:req.getCookies()) if("bc_profile".equals(cookie.getName())) return cookie.getValue();
        return null;
    }
    private void cookie(HttpServletResponse res,String token) {
        res.addHeader(HttpHeaders.SET_COOKIE,ResponseCookie.from("bc_profile",token).httpOnly(true).secure(secureCookie).sameSite("Lax").path("/").maxAge(Duration.ofDays(365)).build().toString());
    }
    private void limit(HttpServletRequest req) {
        String key=req.getRemoteAddr(); long now=System.currentTimeMillis(); Deque<Long> times=attempts.computeIfAbsent(key,k->new ArrayDeque<>());
        synchronized(times) { while(!times.isEmpty()&&times.peekFirst()<now-60000) times.removeFirst(); if(times.size()>=10) throw new ApiException(HttpStatus.TOO_MANY_REQUESTS,"잠시 후 다시 시도해 주세요."); times.addLast(now); }
    }
    @PostMapping("/recovery-code") public Map<String,String> code(HttpServletRequest req,HttpServletResponse res) {
        var identity=profiles.ensure(token(req)); if(identity.created()) cookie(res,identity.token());
        Map<UUID,String> roomTokens=new LinkedHashMap<>();
        if(req.getCookies()!=null) for(var item:req.getCookies()) if(item.getName().startsWith("bc_") && roomTokens.size()<100) {
            try { roomTokens.put(UUID.fromString(item.getName().substring(3)),item.getValue()); } catch(IllegalArgumentException ignored) {}
        }
        rooms.mine(roomTokens,identity.id());
        return Map.of("code",profiles.recoveryCode(identity.id()));
    }
    @PostMapping("/link") public Map<String,String> link(@RequestBody Map<String,Object> body,HttpServletRequest req,HttpServletResponse res) {
        limit(req); var identity=profiles.recover(String.valueOf(body.get("code"))); cookie(res,identity.token()); return Map.of("status","linked");
    }
}
