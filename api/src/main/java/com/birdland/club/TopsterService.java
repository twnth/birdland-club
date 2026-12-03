package com.birdland.club;

import java.net.URI;
import java.security.SecureRandom;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TopsterService {
    private final JdbcTemplate db;
    private final SecureRandom random=new SecureRandom();
    TopsterService(JdbcTemplate db) { this.db=db; }
    record Identity(UUID id,String token,boolean created) {}
    @Transactional
    Identity ensure(String token) {
        if(token!=null && !token.isBlank()) {
            var matches=db.query("SELECT id FROM guest_profiles WHERE token_hash=?",(rs,n)->(UUID)rs.getObject(1),RoomService.hash(token));
            if(matches.isEmpty()) matches=db.query("SELECT profile_id FROM profile_sessions WHERE token_hash=?",(rs,n)->(UUID)rs.getObject(1),RoomService.hash(token));
            if(!matches.isEmpty()) return new Identity(matches.get(0),token,false);
        }
        byte[] bytes=new byte[32]; random.nextBytes(bytes);
        String fresh=Base64.getUrlEncoder().withoutPadding().encodeToString(bytes); UUID id=UUID.randomUUID();
        db.update("INSERT INTO guest_profiles(id,token_hash) VALUES (?,?)",id,RoomService.hash(fresh));
        return new Identity(id,fresh,true);
    }
    Map<String,Object> load(UUID profileId) {
        var profile=db.queryForMap("SELECT title,grid_size FROM guest_profiles WHERE id=?",profileId);
        var entries=db.query("SELECT position,track_title,artist_name,official_url,cover_url FROM topster_entries WHERE profile_id=? ORDER BY position",(rs,n)->{
            var item=new LinkedHashMap<String,Object>(); item.put("position",rs.getInt("position")); item.put("trackTitle",rs.getString("track_title")); item.put("artistName",rs.getString("artist_name")); item.put("officialUrl",rs.getString("official_url")); item.put("coverUrl",rs.getString("cover_url")); return item;
        },profileId);
        return Map.of("title",profile.get("title"),"gridSize",profile.get("grid_size"),"entries",entries);
    }
    @Transactional
    Map<String,Object> save(UUID profileId,Map<String,Object> body) {
        String title=RoomService.required(body.get("title"),"탑스터 제목",100);
        int size; try { size=Integer.parseInt(String.valueOf(body.get("gridSize"))); } catch(Exception e) { throw RoomService.bad("격자는 3×3, 4×4, 5×5 중 선택해 주세요."); }
        if(size<3||size>5) throw RoomService.bad("격자는 3×3, 4×4, 5×5 중 선택해 주세요.");
        if(!(body.get("entries") instanceof List<?> raw)||raw.size()>size*size) throw RoomService.bad("격자 칸 수를 확인해 주세요.");
        var entries=new ArrayList<Map<String,Object>>();
        for(Object item:raw) {
            if(!(item instanceof Map<?,?> m)) throw RoomService.bad("곡 정보를 확인해 주세요.");
            int position; try { position=Integer.parseInt(String.valueOf(m.get("position"))); } catch(Exception e) { throw RoomService.bad("곡의 위치를 확인해 주세요."); }
            if(position<0||position>=size*size) throw RoomService.bad("곡의 위치를 확인해 주세요.");
            String track=RoomService.required(m.get("trackTitle"),"곡명",160), artist=RoomService.required(m.get("artistName"),"아티스트",160);
            String link=RoomService.optional(m.get("officialUrl"),2000), cover=RoomService.optional(m.get("coverUrl"),400000);
            if(link!=null) RoomService.validateUrl(link);
            if(cover!=null && !cover.matches("^data:image/(jpeg|png|webp);base64,[A-Za-z0-9+/=]+$")) try { var uri=URI.create(cover); if(!"https".equalsIgnoreCase(uri.getScheme())||uri.getHost()==null||uri.getUserInfo()!=null) throw RoomService.bad("커버는 이미지 파일이나 HTTPS 주소를 입력해 주세요."); } catch(IllegalArgumentException e) { throw RoomService.bad("커버 이미지 주소를 확인해 주세요."); }
            entries.add(Map.of("position",position,"track",track,"artist",artist,"link",link==null?"":link,"cover",cover==null?"":cover));
        }
        db.update("UPDATE guest_profiles SET title=?,grid_size=?,updated_at=now() WHERE id=?",title,size,profileId);
        db.update("DELETE FROM topster_entries WHERE profile_id=?",profileId);
        for(var item:entries) db.update("INSERT INTO topster_entries(profile_id,position,track_title,artist_name,official_url,cover_url) VALUES (?,?,?,?,?,?)",profileId,item.get("position"),item.get("track"),item.get("artist"),empty((String)item.get("link")),empty((String)item.get("cover")));
        return load(profileId);
    }
    private String empty(String value) { return value.isEmpty()?null:value; }
    @Transactional
    String recoveryCode(UUID profileId) {
        byte[] bytes=new byte[32]; random.nextBytes(bytes);
        String code=Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        db.update("UPDATE guest_profiles SET recovery_hash=?,updated_at=now() WHERE id=?",RoomService.hash(code),profileId);
        return code;
    }
    @Transactional
    Identity recover(String code) {
        if(code==null || code.length()!=43) throw RoomService.bad("연결 코드를 확인해 주세요.");
        var matches=db.query("SELECT id FROM guest_profiles WHERE recovery_hash=? FOR UPDATE",(rs,n)->(UUID)rs.getObject(1),RoomService.hash(code));
        if(matches.isEmpty()) throw new ApiException(HttpStatus.NOT_FOUND,"유효하지 않거나 이미 사용한 연결 코드입니다.");
        UUID profileId=matches.get(0); byte[] bytes=new byte[32]; random.nextBytes(bytes);
        String token=Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        db.update("UPDATE guest_profiles SET recovery_hash=NULL,updated_at=now() WHERE id=?",profileId);
        db.update("INSERT INTO profile_sessions(token_hash,profile_id) VALUES (?,?)",RoomService.hash(token),profileId);
        return new Identity(profileId,token,true);
    }
}
