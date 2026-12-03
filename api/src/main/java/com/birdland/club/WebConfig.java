package com.birdland.club;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.*;

@Configuration
public class WebConfig implements WebMvcConfigurer {
    @Value("${app.web-origin}") String origin;
    @Override public void addCorsMappings(CorsRegistry registry) { registry.addMapping("/api/**").allowedOriginPatterns(origin,"http://192.168.*.*:*","http://10.*.*.*:*","http://172.16.*.*:*").allowedMethods("GET","POST","PUT","DELETE","OPTIONS").allowCredentials(true); }
}
