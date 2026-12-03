package com.birdland.club;

import java.util.*;
import java.util.concurrent.*;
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
class RelayIntegrationTest {
    @Container static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17");
    @DynamicPropertySource static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url",postgres::getJdbcUrl);
        registry.add("spring.datasource.username",postgres::getUsername);
        registry.add("spring.datasource.password",postgres::getPassword);
    }
    @Autowired RoomService rooms;

    @Test void relayPreservesOrderAndRejectsStaleConcurrentPicks() throws Exception {
        var created=rooms.create(Map.of("topic","도입부가 기가 막힌 노래","displayName","모임장"));
        UUID roomId=(UUID)created.get("roomId"); String code=(String)created.get("inviteCode");
        var joinedA=rooms.join(Map.of("inviteCode",code,"displayName","A"));
        var joinedB=rooms.join(Map.of("inviteCode",code,"displayName","B"));
        var host=rooms.actor(roomId,(String)created.get("token"));
        var a=rooms.actor(roomId,(String)joinedA.get("token"));
        var b=rooms.actor(roomId,(String)joinedB.get("token"));
        rooms.submit(roomId,host,Map.of("trackTitle","Song H","artistName","Artist H","officialUrl","https://music.youtube.com/watch?v=h"));
        rooms.submit(roomId,a,Map.of("trackTitle","Song A","artistName","Artist A","officialUrl","https://open.spotify.com/track/a"));
        rooms.submit(roomId,b,Map.of("trackTitle","Song B","artistName","Artist B","officialUrl","https://music.apple.com/kr/album/b"));
        rooms.lock(roomId,host);
        assertThrows(ApiException.class,()->rooms.submit(roomId,a,Map.of("trackTitle","Changed","artistName","Artist","officialUrl","https://open.spotify.com/track/c")));
        rooms.start(roomId,host);
        var first=rooms.session(roomId);
        assertEquals(1,((Number)first.get("sequence_number")).intValue());
        rooms.phase(roomId,host); rooms.phase(roomId,host);
        var picking=rooms.session(roomId);
        @SuppressWarnings("unchecked") var candidates=(List<Map<String,Object>>)picking.get("candidates");
        assertEquals(2,candidates.size());
        @SuppressWarnings("unchecked") var current=(Map<String,Object>)picking.get("current");
        var owner=List.of(host,a,b).stream().filter(p->p.get("id").equals(current.get("submitter_id"))).findFirst().orElseThrow();
        var other=List.of(host,a,b).stream().filter(p->!p.get("id").equals(owner.get("id"))&&"MEMBER".equals(p.get("role"))).findFirst().orElse(null);
        UUID selected=(UUID)candidates.get(0).get("id"); long version=((Number)picking.get("version")).longValue();
        if(other!=null) assertThrows(ApiException.class,()->rooms.next(roomId,other,Map.of("submissionId",selected.toString(),"expectedVersion",version)));
        var payload=Map.<String,Object>of("submissionId",selected.toString(),"expectedVersion",version);
        ExecutorService pool=Executors.newFixedThreadPool(2);
        try {
            var firstTry=pool.submit(()->{try{rooms.next(roomId,owner,payload);return true;}catch(ApiException e){return false;}});
            var secondTry=pool.submit(()->{try{rooms.next(roomId,owner,payload);return true;}catch(ApiException e){return false;}});
            assertEquals(1,(firstTry.get()?1:0)+(secondTry.get()?1:0));
        } finally { pool.shutdownNow(); }
        assertEquals(2,rooms.summary(roomId).size());
        assertEquals(2,((Number)rooms.session(roomId).get("sequence_number")).intValue());
        assertThrows(ApiException.class,()->rooms.next(roomId,owner,payload));
    }
}
