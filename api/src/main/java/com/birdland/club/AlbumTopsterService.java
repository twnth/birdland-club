package com.birdland.club;

import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AlbumTopsterService {
    record Choice(int position,UUID albumId,UUID externalAlbumId,UUID coverReleaseId) {}
    private final JdbcTemplate db;
    private final AlbumService albums;
    AlbumTopsterService(JdbcTemplate db,AlbumService albums) { this.db=db; this.albums=albums; }
    private UUID owned(UUID id,UUID profile) {
        var found=db.query("SELECT id FROM topsters WHERE id=? AND profile_id=?",(rs,n)->(UUID)rs.getObject(1),id,profile);
        if(found.isEmpty()) throw new ApiException(HttpStatus.NOT_FOUND,"탑스터를 찾을 수 없습니다.");
        return found.get(0);
    }
    Map<String,Object> mine(UUID profile) {
        var ids=db.query("SELECT id FROM topsters WHERE profile_id=?",(rs,n)->(UUID)rs.getObject(1),profile);
        return ids.isEmpty()?Map.of("title","나의 탑스터","gridSize",3,"items",List.of()):get(ids.get(0),profile);
    }
    Map<String,Object> get(UUID id,UUID profile) {
        owned(id,profile);
        var topster=db.queryForMap("SELECT id,title,grid_size,created_at,updated_at FROM topsters WHERE id=?",id);
        var items=db.query("""
            SELECT i.position,COALESCE(a.id,e.id) AS album_id,COALESCE(a.title,e.title) AS title,
              COALESCE(a.artist_name,e.artist_name) AS artist_name,COALESCE(a.release_year,e.release_year) AS release_year,
              i.cover_release_id,COALESCE(o.cover_url,a.cover_url,e.cover_url) AS cover_url,
              COALESCE(e.source,'musicbrainz') AS source,COALESCE(e.source_id,a.musicbrainz_id::text) AS source_id
            FROM topster_items i LEFT JOIN albums a ON a.id=i.album_id LEFT JOIN external_albums e ON e.id=i.external_album_id
            LEFT JOIN album_cover_options o ON o.album_id=i.album_id AND o.release_id=i.cover_release_id
            WHERE i.topster_id=? ORDER BY i.position
            """,(rs,n)->{
            var item=new LinkedHashMap<String,Object>(); item.put("position",rs.getInt("position"));
            item.put("albumId",rs.getObject("album_id")); item.put("source",rs.getString("source")); item.put("sourceId",rs.getString("source_id")); item.put("title",rs.getString("title"));
            item.put("artistName",rs.getString("artist_name")); int year=rs.getInt("release_year"); item.put("releaseYear",rs.wasNull()?null:year);
            item.put("coverUrl",rs.getString("cover_url")); item.put("coverReleaseId",rs.getObject("cover_release_id")); return item;
        },id);
        var result=new LinkedHashMap<String,Object>(); result.put("id",topster.get("id")); result.put("title",topster.get("title")); result.put("gridSize",topster.get("grid_size")); result.put("items",items); return result;
    }
    @Transactional
    Map<String,Object> create(UUID profile,Map<String,Object> body) {
        UUID id=UUID.randomUUID();
        db.update("INSERT INTO topsters(id,profile_id) VALUES (?,?)",id,profile);
        return update(id,profile,body);
    }
    @Transactional
    Map<String,Object> update(UUID id,UUID profile,Map<String,Object> body) {
        owned(id,profile);
        String title=RoomService.required(body.get("title"),"탑스터 제목",100);
        int size; try { size=Integer.parseInt(String.valueOf(body.get("gridSize"))); } catch(Exception e) { throw RoomService.bad("격자 크기를 확인해 주세요."); }
        if(size<3||size>5) throw RoomService.bad("격자는 3×3, 4×4, 5×5 중 선택해 주세요.");
        if(!(body.get("items") instanceof List<?> raw)||raw.size()>size*size) throw RoomService.bad("앨범 배치를 확인해 주세요.");
        Set<Integer> positions=new HashSet<>(); Set<String> albumIds=new HashSet<>();
        var items=new ArrayList<Choice>();
        for(Object obj:raw) {
            if(!(obj instanceof Map<?,?> item)) throw RoomService.bad("앨범 배치를 확인해 주세요.");
            int position; UUID album,coverRelease=null;String source="musicbrainz",sourceId=null;
            try { position=Integer.parseInt(String.valueOf(item.get("position"))); album=UUID.fromString(String.valueOf(item.get("albumId")));if(item.get("source")!=null)source=String.valueOf(item.get("source"));if(item.get("sourceId")!=null)sourceId=String.valueOf(item.get("sourceId")); if(item.get("coverReleaseId")!=null) coverRelease=UUID.fromString(String.valueOf(item.get("coverReleaseId"))); }
            catch(Exception e) { throw RoomService.bad("앨범 배치를 확인해 주세요."); }
            if(position<0||position>=size*size||!positions.add(position)||!albumIds.add(source+":"+album)) throw RoomService.bad("한 앨범은 한 칸에만 배치할 수 있습니다.");
            if(source.equals("itunes")&&sourceId==null)throw RoomService.bad("앨범을 다시 검색해 선택해 주세요.");
            albums.requireAlbum(album,source,sourceId);
            if(!source.equals("musicbrainz")&&coverRelease!=null)throw RoomService.bad("선택한 표지를 확인해 주세요.");
            if(source.equals("musicbrainz"))albums.chosenCover(album,coverRelease);
            items.add(new Choice(position,album,source.equals("itunes")?album:null,coverRelease));
        }
        db.update("UPDATE topsters SET title=?,grid_size=?,updated_at=now() WHERE id=?",title,size,id);
        db.update("DELETE FROM topster_items WHERE topster_id=?",id);
        for(var item:items) db.update("INSERT INTO topster_items(topster_id,album_id,position,cover_release_id,external_album_id) VALUES (?,?,?,?,?)",id,item.externalAlbumId()==null?item.albumId():null,item.position(),item.coverReleaseId(),item.externalAlbumId());
        return get(id,profile);
    }
    @Transactional
    void delete(UUID id,UUID profile) { owned(id,profile); db.update("DELETE FROM topsters WHERE id=?",id); }
}
