package com.birdland.club;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class AlbumService {
    private static final Object RATE_LOCK=new Object();
    private static long nextMusicBrainzCall=0;
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).followRedirects(HttpClient.Redirect.NEVER).build();
    @Value("${app.musicbrainz-user-agent:BirdlandClub/0.2 (https://github.com/onigiriman)}") String userAgent;
    @Value("${app.musicbrainz-base-url:https://musicbrainz.org}") String musicbrainzBase;
    @Value("${app.cover-art-base-url:https://coverartarchive.org}") String coverArtBase;
    @Value("${app.itunes-base-url:https://itunes.apple.com}") String itunesBase;
    AlbumService(JdbcTemplate db,ObjectMapper json) { this.db=db; this.json=json; }

    record Album(UUID id,String title,String artistName,Integer releaseYear,String coverUrl,String source,String sourceId) {}
    record CoverOption(UUID releaseId,String label,String coverUrl) {}
    private Album row(java.sql.ResultSet rs) throws java.sql.SQLException {
        int year=rs.getInt("release_year"); Integer releaseYear=rs.wasNull()?null:year;
        return new Album((UUID)rs.getObject("id"),rs.getString("title"),rs.getString("artist_name"),releaseYear,rs.getString("cover_url"),"musicbrainz",rs.getString("id"));
    }
    Album get(UUID id) {
        var rows=db.query("SELECT id,title,artist_name,release_year,cover_url FROM albums WHERE id=?",(rs,n)->row(rs),id);
        if(rows.isEmpty()) throw new ApiException(HttpStatus.NOT_FOUND,"앨범을 찾을 수 없습니다. 다시 검색해 주세요.");
        return rows.get(0);
    }
    List<CoverOption> covers(UUID albumId) {
        get(albumId);
        Boolean fresh=db.query("SELECT covers_checked_at>now()-interval '30 days' FROM albums WHERE id=?",rs->rs.next()?rs.getObject(1,Boolean.class):Boolean.FALSE,albumId);
        if(!Boolean.TRUE.equals(fresh)) {
            JsonNode root;
            synchronized(RATE_LOCK) {
                long wait=nextMusicBrainzCall-System.currentTimeMillis();
                if(wait>0) try { Thread.sleep(wait); } catch(InterruptedException e) { Thread.currentThread().interrupt(); throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,"잠시 후 다시 시도해 주세요."); }
                nextMusicBrainzCall=System.currentTimeMillis()+1100;
                try {
                    var request=HttpRequest.newBuilder(URI.create(musicbrainzBase+"/ws/2/release/?fmt=json&limit=12&release-group="+albumId)).timeout(Duration.ofSeconds(9)).header("User-Agent",userAgent).header("Accept","application/json").GET().build();
                    var response=http.send(request,HttpResponse.BodyHandlers.ofString());
                    if(response.statusCode()!=200) throw new IllegalStateException();
                    root=json.readTree(response.body());
                } catch(Exception e) { throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,"발매판 정보를 가져오지 못했습니다."); }
            }
            for(var release:root.path("releases")) {
                UUID releaseId; try { releaseId=UUID.fromString(release.path("id").asText()); } catch(Exception e) { continue; }
                String url=coverArtBase+"/release/"+releaseId+"/front-500";
                if(!hasCover(url)) continue;
                String label=release.path("title").asText("발매판");
                String date=release.path("date").asText(""); if(!date.isBlank()) label+=" · "+date;
                if(label.length()>300) label=label.substring(0,300);
                db.update("INSERT INTO album_cover_options(album_id,release_id,label,cover_url) VALUES (?,?,?,?) ON CONFLICT(album_id,release_id) DO UPDATE SET label=excluded.label,cover_url=excluded.cover_url,fetched_at=now()",albumId,releaseId,label,url);
            }
            db.update("UPDATE albums SET covers_checked_at=now() WHERE id=?",albumId);
        }
        return db.query("SELECT release_id,label,cover_url FROM album_cover_options WHERE album_id=? ORDER BY label LIMIT 12",(rs,n)->new CoverOption((UUID)rs.getObject(1),rs.getString(2),rs.getString(3)),albumId);
    }
    String chosenCover(UUID albumId,UUID releaseId) {
        if(releaseId==null) return get(albumId).coverUrl();
        var matches=db.query("SELECT cover_url FROM album_cover_options WHERE album_id=? AND release_id=?",(rs,n)->rs.getString(1),albumId,releaseId);
        if(matches.isEmpty()) throw RoomService.bad("먼저 발매판 표지를 선택해 주세요.");
        return matches.get(0);
    }
    void requireAlbum(UUID id,String source,String sourceId) {
        if("itunes".equals(source)) {
            Integer count=db.queryForObject("SELECT count(*) FROM external_albums WHERE id=? AND source_id=?",Integer.class,id,sourceId);
            if(count==null||count==0)throw RoomService.bad("앨범을 다시 검색해 선택해 주세요.");
        } else get(id);
    }
    List<Album> search(String raw,String type) {
        String q=raw==null?"":raw.strip().replaceAll("\\s+"," ");
        if(q.length()<2||q.length()>160) throw RoomService.bad("앨범이나 아티스트를 두 글자 이상 입력해 주세요.");
        if(!Set.of("artist","title","album").contains(type)) throw RoomService.bad("검색 유형을 확인해 주세요.");
        String key=type+":"+q.toLowerCase(Locale.ROOT);
        var cached=db.query("SELECT album_ids FROM album_search_cache WHERE query=? AND fetched_at>now()-interval '15 minutes'",(rs,n)->rs.getString(1),key);
        if(!cached.isEmpty()) return fromCache(cached.get(0));
        var ids=new ArrayList<String>();
        try {
        JsonNode root;
        synchronized(RATE_LOCK) {
            long wait=nextMusicBrainzCall-System.currentTimeMillis();
            if(wait>0) try { Thread.sleep(wait); } catch(InterruptedException e) { Thread.currentThread().interrupt(); throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,"검색을 다시 시도해 주세요."); }
            nextMusicBrainzCall=System.currentTimeMillis()+1100;
            try {
                String url=musicbrainzBase+"/ws/2/release-group/?fmt=json&limit=12&query="+URLEncoder.encode(musicBrainzQuery(q,type),StandardCharsets.UTF_8);
                var request=HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(9)).header("User-Agent",userAgent).header("Accept","application/json").GET().build();
                var response=http.send(request,HttpResponse.BodyHandlers.ofString());
                if(response.statusCode()!=200) throw new IllegalStateException("MusicBrainz "+response.statusCode());
                root=json.readTree(response.body());
            } catch(Exception e) { throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,"음악 검색 서비스에 연결하지 못했습니다. 잠시 후 다시 시도해 주세요."); }
        }
        for(var result:root.path("release-groups")) {
            UUID id; try { id=UUID.fromString(result.path("id").asText()); } catch(Exception e) { continue; }
            String title=result.path("title").asText("").strip();
            StringBuilder credit=new StringBuilder();
            for(var part:result.path("artist-credit")) credit.append(part.isTextual()?part.asText():part.path("name").asText(""));
            String artist=credit.toString().strip();
            if(title.isBlank()||artist.isBlank()) continue;
            if(title.length()>300) title=title.substring(0,300);
            if(artist.length()>300) artist=artist.substring(0,300);
            String date=result.path("first-release-date").asText(""); Integer year=date.matches("^\\d{4}.*")?Integer.parseInt(date.substring(0,4)):null;
            String cover=cover(id);
            db.update("""
                INSERT INTO albums(id,musicbrainz_id,title,artist_name,release_year,cover_url,cover_checked_at) VALUES (?,?,?,?,?,?,now())
                ON CONFLICT (musicbrainz_id) DO UPDATE SET title=excluded.title,artist_name=excluded.artist_name,
                release_year=excluded.release_year,cover_url=COALESCE(excluded.cover_url,albums.cover_url),cover_checked_at=now(),fetched_at=now()
                """,id,id,title,artist,year,cover);
            ids.add(id.toString());
        }
        } catch(Exception ignored) { /* Continue with independent catalog sources. */ }
        ids.addAll(searchItunes(q,type));
        try { db.update("INSERT INTO album_search_cache(query,album_ids) VALUES (?,?::jsonb) ON CONFLICT(query) DO UPDATE SET album_ids=excluded.album_ids,fetched_at=now()",key,json.writeValueAsString(ids)); }
        catch(Exception e) { throw new IllegalStateException(e); }
        return fromIds(ids);
    }
    private List<String> searchItunes(String query,String type) {
        try {
            String url=itunesBase+"/search?entity=album&limit=20&term="+URLEncoder.encode(query,StandardCharsets.UTF_8);
            var request=HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(5)).header("User-Agent",userAgent).header("Accept","application/json").GET().build();
            var response=http.send(request,HttpResponse.BodyHandlers.ofString());
            if(response.statusCode()!=200)return List.of();
            JsonNode root=json.readTree(response.body());var ids=new ArrayList<String>();
            for(var result:root.path("results")) {
                String sourceId=result.path("collectionId").asText("");String name=result.path("collectionName").asText("").strip();String artist=result.path("artistName").asText("").strip();
                if(sourceId.isBlank()||name.isBlank()||artist.isBlank())continue;
                if(type.equals("artist")&&!artist.toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT)))continue;
                if(type.equals("title")&&!name.toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT)))continue;
                String uuid=UUID.nameUUIDFromBytes(("itunes:"+sourceId).getBytes(StandardCharsets.UTF_8)).toString();String cover=result.path("artworkUrl100").asText("");
                if(!cover.isBlank())cover=cover.replace("100x100bb","500x500bb");else cover=null;
                String date=result.path("releaseDate").asText("");Integer year=date.length()>=4&&date.substring(0,4).matches("\\d{4}")?Integer.parseInt(date.substring(0,4)):null;
                db.update("INSERT INTO external_albums(id,source,source_id,title,artist_name,release_year,cover_url,fetched_at) VALUES (?,'itunes',?,?,?,?,?,now()) ON CONFLICT(source,source_id) DO UPDATE SET title=excluded.title,artist_name=excluded.artist_name,release_year=excluded.release_year,cover_url=excluded.cover_url,fetched_at=now()",UUID.fromString(uuid),sourceId,name,artist,year,cover);
                ids.add("external:"+uuid);
            }
            return ids;
        }catch(Exception ignored){return List.of();}
    }
    private String musicBrainzQuery(String input,String type) {
        String safe=input.replaceAll("[^\\p{L}\\p{N}\\s'-]"," ").replaceAll("\\s+"," ").strip();
        if(safe.replaceAll("[^\\p{L}\\p{N}]","").length()<2) throw RoomService.bad("검색어를 확인해 주세요.");
        if(type.equals("artist")) return "artist:\""+safe+"\" AND primarytype:album";
        if(type.equals("title")) return "release:\""+safe+"\" AND primarytype:album";
        var clauses=new ArrayList<String>();
        clauses.add("release:\""+safe+"\""); clauses.add("artist:\""+safe+"\"");
        String[] words=safe.split(" ");
        if(words.length>1 && words.length<=7) for(int split=1;split<words.length;split++) {
            String artist=String.join(" ",Arrays.copyOfRange(words,0,split));
            String album=String.join(" ",Arrays.copyOfRange(words,split,words.length));
            clauses.add("(artist:\""+artist+"\" AND release:\""+album+"\")");
        }
        return "("+String.join(" OR ",clauses)+") AND primarytype:album";
    }
    private String cover(UUID id) {
        String url=coverArtBase+"/release-group/"+id+"/front-500";
        return hasCover(url)?url:null;
    }
    private boolean hasCover(String url) {
        try {
            var request=HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(4)).header("User-Agent",userAgent).method("HEAD",HttpRequest.BodyPublishers.noBody()).build();
            int status=http.send(request,HttpResponse.BodyHandlers.discarding()).statusCode();
            return status==307||status==200;
        } catch(Exception ignored) { return false; }
    }
    private List<Album> fromCache(String raw) {
        try { var ids=new ArrayList<String>(); for(var id:json.readTree(raw)) ids.add(id.asText()); return fromIds(ids); }
        catch(Exception e) { return List.of(); }
    }
    private List<Album> fromIds(List<String> ids) { var result=new ArrayList<Album>(); for(String raw:ids) try { boolean external=raw.startsWith("external:");UUID id=UUID.fromString(external?raw.substring(9):raw);if(external){var rows=db.query("SELECT id,title,artist_name,release_year,cover_url,source,source_id FROM external_albums WHERE id=?",(rs,n)->{int y=rs.getInt("release_year");return new Album((UUID)rs.getObject("id"),rs.getString("title"),rs.getString("artist_name"),rs.wasNull()?null:y,rs.getString("cover_url"),rs.getString("source"),rs.getString("source_id"));},id);if(!rows.isEmpty())result.add(rows.get(0));}else result.add(get(id));}catch(Exception ignored){} return result; }
}
