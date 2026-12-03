package com.birdland.club;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker=true)
class AlbumTopsterIntegrationTest {
    @Container static PostgreSQLContainer<?> postgres=new PostgreSQLContainer<>("postgres:17");
    static final AtomicInteger searches=new AtomicInteger();
    static final AtomicReference<String> observedAgent=new AtomicReference<>();
    static final String ALBUM="4b34043f-3a1f-4b61-a599-9b0655a13079";
    static final String RELEASE="9eff0482-170f-3e93-8c65-73ce18e10ee7";
    static HttpServer upstream;
    @DynamicPropertySource static void properties(DynamicPropertyRegistry registry) throws Exception {
        upstream=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        upstream.createContext("/ws/2/release-group/",exchange->{
            searches.incrementAndGet(); observedAgent.set(exchange.getRequestHeaders().getFirst("User-Agent")); byte[] data=("{\"release-groups\":[{\"id\":\""+ALBUM+"\",\"title\":\"OK Computer\",\"artist-credit\":[{\"name\":\"Radiohead\"}],\"first-release-date\":\"1997-05-21\"}]}").getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type","application/json"); exchange.sendResponseHeaders(200,data.length); try(var out=exchange.getResponseBody()){out.write(data);}
        });
        upstream.createContext("/ws/2/release/",exchange->{
            byte[] data=("{\"releases\":[{\"id\":\""+RELEASE+"\",\"title\":\"OK Computer\",\"date\":\"1997-05-21\"}]}").getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type","application/json"); exchange.sendResponseHeaders(200,data.length); try(var out=exchange.getResponseBody()){out.write(data);}
        });
        upstream.createContext("/release-group/",exchange->{exchange.getResponseHeaders().add("Location","https://archive.org/example.jpg");exchange.sendResponseHeaders(307,-1);exchange.close();});
        upstream.createContext("/release/",exchange->{exchange.getResponseHeaders().add("Location","https://archive.org/edition.jpg");exchange.sendResponseHeaders(307,-1);exchange.close();});
        upstream.start(); String base="http://127.0.0.1:"+upstream.getAddress().getPort();
        registry.add("spring.datasource.url",postgres::getJdbcUrl);
        registry.add("spring.datasource.username",postgres::getUsername);
        registry.add("spring.datasource.password",postgres::getPassword);
        registry.add("app.musicbrainz-base-url",()->base);
        registry.add("app.cover-art-base-url",()->base);
    }
    @AfterAll static void close() { if(upstream!=null) upstream.stop(0); }
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    @Test void searchCacheAndPersonalAlbumPlacement() throws Exception {
        var first=mvc.perform(get("/api/v1/albums/search").param("q","Radiohead"))
            .andExpect(status().isOk()).andReturn();
        var album=json.readTree(first.getResponse().getContentAsString()).get(0);
        assertEquals("OK Computer",album.get("title").asText());
        assertEquals(1997,album.get("releaseYear").asInt());
        assertTrue(album.get("coverUrl").asText().contains("/release-group/"));
        assertTrue(observedAgent.get().startsWith("BirdlandClub/"));
        mvc.perform(get("/api/v1/albums/search").param("q","radiohead")).andExpect(status().isOk());
        assertEquals(1,searches.get());
        mvc.perform(get("/api/v1/albums/"+ALBUM)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/albums/"+ALBUM+"/covers")).andExpect(status().isOk())
            .andExpect(jsonPath("$[0].releaseId").value(RELEASE));

        var created=mvc.perform(post("/api/v1/topsters").contentType(MediaType.APPLICATION_JSON)
            .content("{\"title\":\"내 앨범\",\"gridSize\":3,\"items\":[{\"albumId\":\""+ALBUM+"\",\"position\":0}]}"))
            .andExpect(status().isOk()).andReturn();
        String topsterId=json.readTree(created.getResponse().getContentAsString()).get("id").asText();
        var cookie=created.getResponse().getCookie("bc_profile"); assertNotNull(cookie);
        mvc.perform(get("/api/v1/topsters/me").cookie(cookie)).andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].title").value("OK Computer"));
        mvc.perform(patch("/api/v1/topsters/"+topsterId).cookie(cookie).contentType(MediaType.APPLICATION_JSON)
            .content("{\"title\":\"내 앨범\",\"gridSize\":4,\"items\":[{\"albumId\":\""+ALBUM+"\",\"position\":5,\"coverReleaseId\":\""+RELEASE+"\"}]}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].position").value(5))
            .andExpect(jsonPath("$.items[0].coverReleaseId").value(RELEASE));
        mvc.perform(patch("/api/v1/topsters/"+topsterId).cookie(cookie).contentType(MediaType.APPLICATION_JSON)
            .content("{\"title\":\"중복\",\"gridSize\":3,\"items\":[{\"albumId\":\""+ALBUM+"\",\"position\":0},{\"albumId\":\""+ALBUM+"\",\"position\":1}]}"))
            .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/topsters/"+topsterId).cookie(cookie)).andExpect(jsonPath("$.items[0].position").value(5));
        mvc.perform(delete("/api/v1/topsters/"+topsterId).cookie(cookie)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/topsters/me").cookie(cookie)).andExpect(jsonPath("$.items.length()").value(0));
    }
}
