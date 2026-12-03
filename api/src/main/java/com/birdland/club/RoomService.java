package com.birdland.club;

import java.net.URI;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class RoomService {
    private final JdbcTemplate db;
    private final RoomSocket socket;
    private final SecureRandom random = new SecureRandom();
    RoomService(JdbcTemplate db, RoomSocket socket) { this.db = db; this.socket = socket; }

    static ApiException bad(String message) { return new ApiException(HttpStatus.BAD_REQUEST, message); }
    static ApiException conflict(String message) { return new ApiException(HttpStatus.CONFLICT, message); }
    static UUID id(String raw) { try { return UUID.fromString(raw); } catch (Exception e) { throw bad("잘못된 방 주소입니다."); } }
    static String required(Object value, String label, int max) {
        String text = value == null ? "" : value.toString().trim();
        if (text.isEmpty() || text.length() > max) throw bad(label + "을(를) 확인해 주세요.");
        return text;
    }
    static String optional(Object value, int max) {
        String text = value == null ? "" : value.toString().trim();
        if (text.length() > max) throw bad("입력 내용이 너무 깁니다.");
        return text.isEmpty() ? null : text;
    }
    static String hash(String token) {
        try {
            byte[] bytes = MessageDigest.getInstance("SHA-256").digest(token.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(bytes);
        } catch (Exception e) { throw new IllegalStateException(e); }
    }
    private String token() { byte[] bytes = new byte[32]; random.nextBytes(bytes); return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes); }
    private String code() { byte[] bytes = new byte[18]; random.nextBytes(bytes); return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes); }
    private Map<String,Object> one(String sql, Object... args) {
        return db.query(sql, rs -> rs.next() ? row(rs) : null, args);
    }
    private static Map<String,Object> row(java.sql.ResultSet rs) throws java.sql.SQLException {
        var meta = rs.getMetaData(); Map<String,Object> result = new LinkedHashMap<>();
        for (int i=1; i<=meta.getColumnCount(); i++) result.put(meta.getColumnLabel(i), rs.getObject(i));
        return result;
    }
    private List<Map<String,Object>> list(String sql, Object... args) { return db.query(sql, (rs,n) -> row(rs), args); }
    private void emit(UUID roomId, String type) {
        UUID eventId=UUID.randomUUID(); Instant occurredAt=Instant.now();
        db.update("INSERT INTO room_events(id,room_id,event_type,created_at) VALUES (?,?,?,?)", eventId, roomId, type, java.sql.Timestamp.from(occurredAt));
        Long version=db.query("SELECT version FROM sessions WHERE room_id=?",rs->rs.next()?rs.getLong(1):null,roomId);
        if (TransactionSynchronizationManager.isSynchronizationActive()) TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit() { socket.broadcast(roomId.toString(), type, eventId.toString(), occurredAt.toString(), version); }
        });
    }
    public Map<String,Object> actor(UUID roomId, String token) {
        return actor(roomId,token,null);
    }
    public Map<String,Object> actor(UUID roomId, String token, String profileToken) {
        Map<String,Object> actor=null;
        if(token!=null && !token.isBlank()) actor=one("SELECT id,room_id,display_name,role FROM participants WHERE room_id=? AND token_hash=? AND left_at IS NULL", roomId, hash(token));
        if(actor==null && profileToken!=null && !profileToken.isBlank()) actor=one("""
            SELECT p.id,p.room_id,p.display_name,p.role FROM participants p
            WHERE p.room_id=? AND p.left_at IS NULL AND p.profile_id IN (
              SELECT id FROM guest_profiles WHERE token_hash=?
              UNION SELECT profile_id FROM profile_sessions WHERE token_hash=?)
            """,roomId,hash(profileToken),hash(profileToken));
        if (actor == null) throw new ApiException(HttpStatus.UNAUTHORIZED, "참가자 인증이 필요합니다.");
        return actor;
    }
    @Transactional
    public List<Map<String,Object>> mine(Map<UUID,String> tokens, UUID profileId) {
        for(var entry:tokens.entrySet()) db.update("""
            UPDATE participants SET profile_id=? WHERE room_id=? AND token_hash=? AND profile_id IS NULL
            AND NOT EXISTS (SELECT 1 FROM participants x WHERE x.room_id=? AND x.profile_id=?)
            """,profileId,entry.getKey(),hash(entry.getValue()),entry.getKey(),profileId);
        return list("""
            SELECT r.id,r.topic,r.description,r.status,r.scheduled_at,r.created_at,r.max_participants,
              p.id AS participant_id,p.display_name,p.role,
              COALESCE((SELECT max(e.created_at) FROM room_events e WHERE e.room_id=r.id),r.created_at) AS last_activity_at,
              (SELECT count(*) FROM participants x WHERE x.room_id=r.id AND x.left_at IS NULL) AS participant_count,
              (SELECT count(*) FROM submissions x WHERE x.room_id=r.id) AS submission_count,
              (SELECT x.sequence_number FROM sessions x WHERE x.room_id=r.id) AS sequence_number,
              (SELECT count(*) FROM submissions x WHERE x.room_id=r.id) AS track_count
            FROM rooms r JOIN participants p ON p.room_id=r.id
            WHERE p.profile_id=? AND p.left_at IS NULL ORDER BY last_activity_at DESC
            """,profileId);
    }
    public void host(Map<String,Object> actor) { if (!"HOST".equals(actor.get("role"))) throw new ApiException(HttpStatus.FORBIDDEN, "모임장만 할 수 있습니다."); }
    public Map<String,Object> invite(String code) {
        var room = one("SELECT id,topic,description,scheduled_at,max_participants,status FROM rooms WHERE invite_code=?", code);
        if (room == null) throw new ApiException(HttpStatus.NOT_FOUND, "초대 링크를 찾을 수 없습니다.");
        return room;
    }
    @Transactional
    public Map<String,Object> create(Map<String,Object> body) {
        return create(body,null);
    }
    @Transactional
    public Map<String,Object> create(Map<String,Object> body,UUID profileId) {
        String topic = required(body.get("topic"), "주제", 120);
        String name = required(body.get("displayName"), "닉네임", 40);
        String description = optional(body.get("description"), 2000);
        int max = 10;
        if (body.get("maxParticipants") != null) try { max = Integer.parseInt(body.get("maxParticipants").toString()); } catch (Exception e) { throw bad("인원은 2~10명으로 설정해 주세요."); }
        if (max < 2 || max > 10) throw bad("인원은 2~10명으로 설정해 주세요.");
        Instant scheduled = null;
        if (body.get("scheduledAt") != null && !body.get("scheduledAt").toString().isBlank()) try { scheduled = Instant.parse(body.get("scheduledAt").toString()); } catch (Exception e) { throw bad("예정 시각을 확인해 주세요."); }
        UUID roomId = UUID.randomUUID(), participantId = UUID.randomUUID(); String inviteCode = code(), token = token();
        db.update("INSERT INTO rooms(id,invite_code,topic,description,scheduled_at,max_participants,status) VALUES (?,?,?,?,?,?,'OPEN')", roomId,inviteCode,topic,description,scheduled == null ? null : java.sql.Timestamp.from(scheduled),max);
        db.update("INSERT INTO participants(id,room_id,display_name,role,token_hash,profile_id) VALUES (?,?,?,'HOST',?,?)",participantId,roomId,name,hash(token),profileId);
        db.update("UPDATE rooms SET host_participant_id=? WHERE id=?",participantId,roomId);
        return Map.of("roomId",roomId,"inviteCode",inviteCode,"token",token);
    }
    @Transactional
    public Map<String,Object> join(Map<String,Object> body) {
        return join(body,null);
    }
    @Transactional
    public Map<String,Object> join(Map<String,Object> body,UUID profileId) {
        String code = required(body.get("inviteCode"), "초대 코드", 32), name = required(body.get("displayName"), "닉네임", 40);
        var room = one("SELECT id,status,max_participants FROM rooms WHERE invite_code=? FOR UPDATE",code);
        if (room == null) throw new ApiException(HttpStatus.NOT_FOUND,"초대 링크를 찾을 수 없습니다.");
        UUID roomId = (UUID)room.get("id");
        if (!"OPEN".equals(room.get("status"))) throw conflict("참가 접수가 끝난 모임입니다.");
        if(profileId!=null && one("SELECT id FROM participants WHERE room_id=? AND profile_id=? AND left_at IS NULL",roomId,profileId)!=null) throw conflict("이미 참여한 모임입니다. 내 모임에서 들어가 주세요.");
        Integer count = db.queryForObject("SELECT count(*) FROM participants WHERE room_id=? AND left_at IS NULL",Integer.class,roomId);
        if (count >= ((Number)room.get("max_participants")).intValue()) throw conflict("모임 정원이 찼습니다.");
        if (one("SELECT id FROM participants WHERE room_id=? AND lower(display_name)=lower(?)",roomId,name) != null) throw conflict("이미 사용 중인 닉네임입니다.");
        UUID participantId = UUID.randomUUID(); String token=token();
        db.update("INSERT INTO participants(id,room_id,display_name,role,token_hash,profile_id) VALUES (?,?,?,'MEMBER',?,?)",participantId,roomId,name,hash(token),profileId);
        emit(roomId,"ROOM_PARTICIPANTS_CHANGED");
        return Map.of("roomId",roomId,"token",token);
    }
    public Map<String,Object> state(UUID roomId, Map<String,Object> actor) {
        var room = one("SELECT id,invite_code,topic,description,scheduled_at,max_participants,status,created_at,finished_at FROM rooms WHERE id=?",roomId);
        if (room == null) throw new ApiException(HttpStatus.NOT_FOUND,"모임을 찾을 수 없습니다.");
        var participants = list("SELECT id,display_name,role,joined_at FROM participants WHERE room_id=? AND left_at IS NULL ORDER BY joined_at",roomId);
        var own = one("SELECT id,track_title,artist_name,official_url,story_note FROM submissions WHERE room_id=? AND participant_id=?",roomId,actor.get("id"));
        Integer count = db.queryForObject("SELECT count(*) FROM submissions WHERE room_id=?",Integer.class,roomId);
        var result = new LinkedHashMap<String,Object>(); result.put("room",room); result.put("me",actor); result.put("participants",participants); result.put("submissionCount",count); result.put("mySubmission",own);
        if ("LIVE".equals(room.get("status")) || "FINISHED".equals(room.get("status"))) result.put("session",session(roomId));
        return result;
    }
    public Map<String,Object> session(UUID roomId) {
        var session = one("SELECT id,phase,sequence_number,version,started_at,finished_at FROM sessions WHERE room_id=?",roomId);
        if (session == null) return null;
        var current = one("SELECT s.id,s.track_title,s.artist_name,s.official_url,s.story_note,p.id AS submitter_id,p.display_name AS submitter FROM sessions x JOIN submissions s ON s.id=x.current_submission_id JOIN participants p ON p.id=s.participant_id WHERE x.room_id=?",roomId);
        var candidates = list("SELECT s.id,s.track_title,s.artist_name FROM submissions s WHERE s.room_id=? AND NOT EXISTS (SELECT 1 FROM play_history h WHERE h.session_id=? AND h.submission_id=s.id) ORDER BY s.track_title",roomId,session.get("id"));
        var result = new LinkedHashMap<String,Object>(session); result.put("current",current); result.put("candidates",candidates);
        result.put("total",db.queryForObject("SELECT count(*) FROM submissions WHERE room_id=?",Integer.class,roomId));
        return result;
    }
    @Transactional
    public void submit(UUID roomId, Map<String,Object> actor, Map<String,Object> body) {
        var room = one("SELECT status FROM rooms WHERE id=? FOR UPDATE",roomId);
        if (!"OPEN".equals(room.get("status"))) throw conflict("제출이 마감되었습니다.");
        String title=required(body.get("trackTitle"),"곡명",160), artist=required(body.get("artistName"),"아티스트",160), url=required(body.get("officialUrl"),"음악 링크",2000), note=optional(body.get("storyNote"),2000);
        validateUrl(url);
        var duplicate=one("SELECT id FROM submissions WHERE room_id=? AND lower(track_title)=lower(?) AND lower(artist_name)=lower(?) AND participant_id<>?",roomId,title,artist,actor.get("id"));
        if (duplicate != null) throw conflict("이미 제출된 곡입니다. 다른 곡을 골라 주세요.");
        db.update("INSERT INTO submissions(id,room_id,participant_id,track_title,artist_name,official_url,story_note) VALUES (?,?,?,?,?,?,?) ON CONFLICT(room_id,participant_id) DO UPDATE SET track_title=excluded.track_title,artist_name=excluded.artist_name,official_url=excluded.official_url,story_note=excluded.story_note,updated_at=now()",UUID.randomUUID(),roomId,actor.get("id"),title,artist,url,note);
        emit(roomId,"SUBMISSION_COUNT_CHANGED");
    }
    static void validateUrl(String raw) {
        try {
            URI uri=URI.create(raw); String host=uri.getHost();
            if (!"https".equalsIgnoreCase(uri.getScheme()) || host==null || uri.getUserInfo()!=null || uri.getPort()!=-1) throw bad("공식 서비스의 HTTPS 링크를 입력해 주세요.");
            host=host.toLowerCase(Locale.ROOT);
            boolean allowed=List.of("open.spotify.com","music.apple.com","music.youtube.com","youtube.com","www.youtube.com","youtu.be","music.amazon.com","music.melon.com","www.melon.com","music.bugs.co.kr","www.genie.co.kr","genie.co.kr","tidal.com","listen.tidal.com","soundcloud.com","www.soundcloud.com","deezer.com","www.deezer.com").contains(host);
            if (!allowed) throw bad("지원되는 공식 음악 서비스 링크를 입력해 주세요.");
        } catch (IllegalArgumentException e) { throw bad("링크 형식을 확인해 주세요."); }
    }
    @Transactional
    public void lock(UUID roomId, Map<String,Object> actor) {
        host(actor); var room=one("SELECT status FROM rooms WHERE id=? FOR UPDATE",roomId);
        if (!"OPEN".equals(room.get("status"))) throw conflict("이미 마감되었거나 시작한 모임입니다.");
        db.update("UPDATE rooms SET status='SUBMISSIONS_LOCKED' WHERE id=?",roomId); emit(roomId,"SUBMISSIONS_LOCKED");
    }
    @Transactional
    public void start(UUID roomId, Map<String,Object> actor) {
        host(actor); var room=one("SELECT status FROM rooms WHERE id=? FOR UPDATE",roomId);
        if (!"SUBMISSIONS_LOCKED".equals(room.get("status"))) throw conflict("먼저 제출을 마감해 주세요.");
        var picks=list("SELECT id FROM submissions WHERE room_id=?",roomId);
        if (picks.size()<2) throw conflict("시작하려면 최소 2곡이 필요합니다.");
        UUID chosen=(UUID)picks.get(random.nextInt(picks.size())).get("id"), sessionId=UUID.randomUUID();
        db.update("INSERT INTO sessions(id,room_id,phase,current_submission_id,sequence_number) VALUES (?,?,'LISTENING',?,1)",sessionId,roomId,chosen);
        db.update("INSERT INTO play_history(id,session_id,submission_id,sequence_number,selection_type) VALUES (?,?,?,1,'RANDOM_FIRST')",UUID.randomUUID(),sessionId,chosen);
        db.update("UPDATE rooms SET status='LIVE' WHERE id=?",roomId); emit(roomId,"SESSION_STARTED");
    }
    @Transactional
    public void phase(UUID roomId, Map<String,Object> actor) {
        var s=one("SELECT x.id,x.phase,x.version,x.current_submission_id FROM sessions x JOIN rooms r ON r.id=x.room_id WHERE x.room_id=? AND r.status='LIVE' FOR UPDATE OF x",roomId);
        if (s==null) throw conflict("진행 중인 모임이 아닙니다.");
        var owner=one("SELECT participant_id FROM submissions WHERE id=?",s.get("current_submission_id"));
        if (!"HOST".equals(actor.get("role")) && !actor.get("id").equals(owner.get("participant_id"))) throw new ApiException(HttpStatus.FORBIDDEN,"현재 선곡자만 단계를 진행할 수 있습니다.");
        String next=switch((String)s.get("phase")) { case "LISTENING" -> "STORY"; case "STORY" -> "PICKING_NEXT"; default -> throw conflict("다음 곡을 선택할 차례입니다."); };
        db.update("UPDATE sessions SET phase=?,version=version+1 WHERE id=?",next,s.get("id"));
        if ("STORY".equals(next)) db.update("UPDATE play_history SET story_started_at=now() WHERE session_id=? AND submission_id=?",s.get("id"),s.get("current_submission_id"));
        emit(roomId,"PHASE_CHANGED");
    }
    @Transactional
    public void next(UUID roomId, Map<String,Object> actor, Map<String,Object> body) {
        var s=one("SELECT x.id,x.phase,x.version,x.current_submission_id,x.sequence_number FROM sessions x JOIN rooms r ON r.id=x.room_id WHERE x.room_id=? AND r.status='LIVE' FOR UPDATE OF x",roomId);
        if (s==null || !"PICKING_NEXT".equals(s.get("phase"))) throw conflict("다음 곡을 선택할 단계가 아닙니다.");
        long expected; try { expected=Long.parseLong(String.valueOf(body.get("expectedVersion"))); } catch(Exception e) { throw bad("진행 버전이 필요합니다."); }
        if (expected!=((Number)s.get("version")).longValue()) throw conflict("다른 참가자가 먼저 진행했습니다. 화면을 새로고침해 주세요.");
        var owner=one("SELECT participant_id FROM submissions WHERE id=?",s.get("current_submission_id"));
        boolean override="HOST".equals(actor.get("role")) && !actor.get("id").equals(owner.get("participant_id"));
        if (override && !Boolean.TRUE.equals(body.get("override"))) throw new ApiException(HttpStatus.FORBIDDEN,"대리 진행을 명시해 주세요.");
        if (!override && !actor.get("id").equals(owner.get("participant_id"))) throw new ApiException(HttpStatus.FORBIDDEN,"현재 선곡자만 다음 곡을 고를 수 있습니다.");
        UUID selected=id(String.valueOf(body.get("submissionId")));
        var candidate=one("SELECT id FROM submissions WHERE room_id=? AND id=? AND NOT EXISTS (SELECT 1 FROM play_history WHERE session_id=? AND submission_id=?)",roomId,selected,s.get("id"),selected);
        if (candidate==null) throw conflict("이미 재생했거나 이 방의 곡이 아닙니다.");
        int sequence=((Number)s.get("sequence_number")).intValue()+1;
        db.update("UPDATE play_history SET story_finished_at=now() WHERE session_id=? AND submission_id=?",s.get("id"),s.get("current_submission_id"));
        db.update("INSERT INTO play_history(id,session_id,submission_id,sequence_number,selected_by_participant_id,selection_type) VALUES (?,?,?,?,?,?)",UUID.randomUUID(),s.get("id"),selected,sequence,actor.get("id"),override?"HOST_OVERRIDE":"PARTICIPANT_PICK");
        db.update("UPDATE sessions SET current_submission_id=?,sequence_number=?,phase='LISTENING',version=version+1 WHERE id=?",selected,sequence,s.get("id"));
        emit(roomId,override?"HOST_OVERRIDE":"TRACK_CHANGED");
    }
    @Transactional
    public void finish(UUID roomId, Map<String,Object> actor) {
        host(actor); var s=one("SELECT x.id,x.phase FROM sessions x JOIN rooms r ON r.id=x.room_id WHERE x.room_id=? AND r.status='LIVE' FOR UPDATE OF x",roomId);
        if (s==null) throw conflict("진행 중인 모임이 아닙니다.");
        Integer remaining=db.queryForObject("SELECT count(*) FROM submissions s WHERE s.room_id=? AND NOT EXISTS (SELECT 1 FROM play_history h WHERE h.session_id=? AND h.submission_id=s.id)",Integer.class,roomId,s.get("id"));
        if (remaining!=0 || !"PICKING_NEXT".equals(s.get("phase"))) throw conflict("모든 곡의 이야기를 마친 뒤 종료할 수 있습니다.");
        db.update("UPDATE play_history SET story_finished_at=now() WHERE session_id=? AND story_finished_at IS NULL",s.get("id"));
        db.update("UPDATE sessions SET phase='COMPLETED',finished_at=now(),version=version+1 WHERE id=?",s.get("id"));
        db.update("UPDATE rooms SET status='FINISHED',finished_at=now() WHERE id=?",roomId); emit(roomId,"SESSION_FINISHED");
    }
    public List<Map<String,Object>> summary(UUID roomId) {
        return list("SELECT h.sequence_number,h.selection_type,h.selected_at,s.track_title,s.artist_name,s.official_url,s.story_note,p.display_name AS submitter FROM play_history h JOIN sessions x ON x.id=h.session_id JOIN submissions s ON s.id=h.submission_id JOIN participants p ON p.id=s.participant_id WHERE x.room_id=? ORDER BY h.sequence_number",roomId);
    }
    @Transactional
    public void remove(UUID roomId, Map<String,Object> actor, UUID participantId) {
        host(actor);
        if (actor.get("id").equals(participantId)) throw bad("모임장은 자신을 내보낼 수 없습니다.");
        var room=one("SELECT status FROM rooms WHERE id=? FOR UPDATE",roomId);
        if ("FINISHED".equals(room.get("status"))) throw conflict("종료된 모임입니다.");
        int changed=db.update("UPDATE participants SET left_at=now() WHERE room_id=? AND id=? AND role='MEMBER' AND left_at IS NULL",roomId,participantId);
        if (changed==0) throw new ApiException(HttpStatus.NOT_FOUND,"참가자를 찾을 수 없습니다.");
        if (!"LIVE".equals(room.get("status"))) db.update("DELETE FROM submissions WHERE room_id=? AND participant_id=?",roomId,participantId);
        emit(roomId,"ROOM_PARTICIPANTS_CHANGED");
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit() { socket.kick(roomId.toString(),participantId.toString()); }
        });
    }
}
