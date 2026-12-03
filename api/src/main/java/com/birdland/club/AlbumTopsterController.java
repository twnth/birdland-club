package com.birdland.club;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/topsters")
public class AlbumTopsterController {
    private final AlbumTopsterService topsters;
    private final TopsterService profiles;
    @Value("${app.secure-cookie}") boolean secureCookie;
    AlbumTopsterController(AlbumTopsterService topsters,TopsterService profiles) { this.topsters=topsters; this.profiles=profiles; }
    private UUID profile(HttpServletRequest req,HttpServletResponse res) {
        String token=null;
        if(req.getCookies()!=null) for(var cookie:req.getCookies()) if("bc_profile".equals(cookie.getName())) token=cookie.getValue();
        var identity=profiles.ensure(token);
        if(identity.created()) res.addHeader(HttpHeaders.SET_COOKIE,ResponseCookie.from("bc_profile",identity.token()).httpOnly(true).secure(secureCookie).sameSite("Lax").path("/").maxAge(Duration.ofDays(365)).build().toString());
        return identity.id();
    }
    @GetMapping("/me") public Map<String,Object> mine(HttpServletRequest req,HttpServletResponse res) { return topsters.mine(profile(req,res)); }
    @GetMapping("/{id}") public Map<String,Object> get(@PathVariable UUID id,HttpServletRequest req,HttpServletResponse res) { return topsters.get(id,profile(req,res)); }
    @PostMapping public Map<String,Object> create(@RequestBody Map<String,Object> body,HttpServletRequest req,HttpServletResponse res) { return topsters.create(profile(req,res),body); }
    @PatchMapping("/{id}") public Map<String,Object> update(@PathVariable UUID id,@RequestBody Map<String,Object> body,HttpServletRequest req,HttpServletResponse res) { return topsters.update(id,profile(req,res),body); }
    @DeleteMapping("/{id}") public Map<String,String> delete(@PathVariable UUID id,HttpServletRequest req,HttpServletResponse res) { topsters.delete(id,profile(req,res)); return Map.of("status","deleted"); }
}
