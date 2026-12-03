package com.birdland.club;

import java.util.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/albums")
public class AlbumController {
    private final AlbumService albums;
    AlbumController(AlbumService albums) { this.albums=albums; }
    @GetMapping("/search") public List<AlbumService.Album> search(@RequestParam String q,@RequestParam(defaultValue="album") String type) { return albums.search(q,type); }
    @GetMapping("/{id}") public AlbumService.Album get(@PathVariable UUID id) { return albums.get(id); }
    @GetMapping("/{id}/covers") public List<AlbumService.CoverOption> covers(@PathVariable UUID id) { return albums.covers(id); }
}
