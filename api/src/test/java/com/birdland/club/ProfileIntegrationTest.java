package com.birdland.club;

import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class ProfileIntegrationTest {
    @Container static PostgreSQLContainer<?> postgres=new PostgreSQLContainer<>("postgres:17");
    @DynamicPropertySource static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url",postgres::getJdbcUrl);
        registry.add("spring.datasource.username",postgres::getUsername);
        registry.add("spring.datasource.password",postgres::getPassword);
    }
    @Autowired TopsterService profiles;
    @Autowired RoomService rooms;

    @Test void linkedDevicesSharePrivateRoomsAndPersonalTopster() {
        var first=profiles.ensure(null);
        var created=rooms.create(Map.of("topic","밤에 듣는 노래","displayName","진행자"),first.id());
        UUID roomId=(UUID)created.get("roomId");
        assertEquals(1,rooms.mine(Map.of(),first.id()).size());
        var topster=profiles.save(first.id(),Map.of("title","나의 아홉 곡","gridSize",3,"entries",List.of(Map.of("position",0,"trackTitle","Blue","artistName","Artist","officialUrl","https://music.apple.com/kr/album/blue"))));
        assertEquals("나의 아홉 곡",topster.get("title"));
        String code=profiles.recoveryCode(first.id());
        var second=profiles.recover(code);
        assertEquals(first.id(),second.id());
        assertEquals(first.id(),profiles.ensure(first.token()).id());
        assertEquals(first.id(),profiles.ensure(second.token()).id());
        assertThrows(ApiException.class,()->profiles.recover(code));
        assertEquals(1,rooms.mine(Map.of(),second.id()).size());
        assertEquals("HOST",rooms.actor(roomId,null,second.token()).get("role"));
        assertEquals(1,((List<?>)profiles.load(second.id()).get("entries")).size());
    }
}
