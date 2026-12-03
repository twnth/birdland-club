package com.birdland.club;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/profile/topster")
public class TopsterController {
    private final TopsterService service;
    @Value("${app.secure-cookie}") boolean secureCookie;
    TopsterController(TopsterService service) { this.service=service; }
    private TopsterService.Identity identity(HttpServletRequest req,HttpServletResponse res) {
        String token=null;
        if(req.getCookies()!=null) for(var cookie:req.getCookies()) if("bc_profile".equals(cookie.getName())) token=cookie.getValue();
        var identity=service.ensure(token);
        if(identity.created()) res.addHeader(HttpHeaders.SET_COOKIE,ResponseCookie.from("bc_profile",identity.token()).httpOnly(true).secure(secureCookie).sameSite("Lax").path("/").maxAge(Duration.ofDays(365)).build().toString());
        return identity;
    }
    @GetMapping public Map<String,Object> get(HttpServletRequest req,HttpServletResponse res) { return service.load(identity(req,res).id()); }
    @PutMapping public Map<String,Object> put(@RequestBody Map<String,Object> body,HttpServletRequest req,HttpServletResponse res) { return service.save(identity(req,res).id(),body); }
}
