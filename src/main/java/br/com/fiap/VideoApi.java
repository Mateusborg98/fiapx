package br.com.fiap;

import java.io.IOException;
import java.nio.file.*;
import java.security.Principal;
import java.util.*;
import org.springframework.core.io.FileSystemResource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@RestController
record VideoApi(JdbcTemplate db, Path storage, BCryptPasswordEncoder encoder) {
    @GetMapping("/csrf")
    Map<String,String> csrf(CsrfToken token) { return Map.of("token", token.getToken()); }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    void register(@RequestParam String username, @RequestParam String password) {
        if (!username.matches("[a-zA-Z0-9_.-]{3,64}") || password.length()<8 ||
                password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>72)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        try {
            db.update("insert into accounts values (?,?)", username, encoder.encode(password));
        } catch (DuplicateKeyException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
    }

    @PostMapping("/upload")
    @ResponseStatus(HttpStatus.ACCEPTED)
    Map<String,Object> upload(@RequestParam MultipartFile video, Principal user) throws IOException {
        String name = Objects.toString(video.getOriginalFilename(),"").replaceFirst("^.*[/\\\\]", "");
        if (video.isEmpty() || !name.matches("(?i).{1,250}\\.(mp4|avi|mov|mkv|wmv|flv|webm)"))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        String id = UUID.randomUUID().toString();
        Path input = storage.resolve(id);
        video.transferTo(input);
        db.update("insert into videos(id,owner_name,original_name,status) values (?,?,?,'QUEUED')",
                id,user.getName(),name);
        return Map.of("success",true,"id",id,"status","QUEUED","message","Vídeo recebido");
    }

    @GetMapping("/api/status")
    Map<String,Object> status(Principal user) {
        var files = db.query("select * from videos where owner_name=? order by created_at desc", (rs,i) -> {
            String id = rs.getString("id");
            String file = "frames_"+id+".zip";
            var item = new LinkedHashMap<String,Object>();
            item.put("id",id);
            item.put("original_name",rs.getString("original_name"));
            item.put("created_at",rs.getTimestamp("created_at").toString());
            item.put("status",rs.getString("status"));
            item.put("frame_count",rs.getInt("frame_count"));
            if ("DONE".equals(rs.getString("status"))) {
                item.put("filename",file);
                item.put("zip_path",file);
                item.put("size",rs.getLong("zip_size"));
                item.put("download_url","/download/"+file);
            }
            return item;
        },user.getName());
        return Map.of("username",user.getName(),"total",files.size(),"files",files);
    }

    @GetMapping("/download/{filename}")
    ResponseEntity<FileSystemResource> download(@PathVariable String filename, Principal user) {
        var missing = new ResponseStatusException(HttpStatus.NOT_FOUND);
        if (!filename.matches("frames_[0-9a-f-]{36}\\.zip")) throw missing;
        String attempt = db.query("select attempt from videos where id=? and owner_name=? and status='DONE'",
                (rs,i)->rs.getString(1),filename.substring(7,43),user.getName())
                .stream().findFirst().orElseThrow(()->missing);
        var resource = new FileSystemResource(storage.resolve(attempt+".zip"));
        if (!resource.isReadable()) throw missing;
        return ResponseEntity.ok().header("Content-Disposition","attachment; filename="+filename)
                .contentType(MediaType.parseMediaType("application/zip")).body(resource);
    }
}
