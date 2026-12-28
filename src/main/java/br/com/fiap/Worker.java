package br.com.fiap;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.zip.*;
import org.slf4j.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name="worker", matchIfMissing=true)
class Worker {
    private static final Logger log = LoggerFactory.getLogger(Worker.class);
    private final JdbcTemplate db;
    private final Path storage;
    private final String ffmpeg;

    Worker(JdbcTemplate db, Path storage, @Value("${ffmpeg:ffmpeg}") String ffmpeg) {
        this.db=db;
        this.storage=storage;
        this.ffmpeg=ffmpeg;
    }

    @Scheduled(fixedDelay=750)
    void first() throws IOException { processNext(); }

    @Scheduled(fixedDelay=750)
    void second() throws IOException { processNext(); }

    void processNext() throws IOException {
        long now = System.currentTimeMillis();
        String ready = "(status='QUEUED' or (status='PROCESSING' and lease_until<?))";
        var ids = db.queryForList("select id from videos where "+ready+" order by created_at limit 2",
                String.class,now);
        for (String id : ids) {
            String attempt = UUID.randomUUID().toString();
            if (db.update("update videos set status='PROCESSING',attempt=?,lease_until=? where id=? and "+ready,
                    attempt,now+1_200_000,id,now)==1) {
                convert(id,attempt);
                return;
            }
        }
    }

    private void convert(String id, String attempt) throws IOException {
        Path input = storage.resolve(id);
        Path zip = storage.resolve(attempt+".zip");
        Path temp = Files.createTempDirectory("frames-");
        try {
            int count;
            try {
                count = extract(input,temp,zip);
            } catch (IOException e) {
                log.warn("Falha no vídeo {}",id,e);
                db.update("update videos set status='FAILED' where id=? and attempt=?",id,attempt);
                Files.deleteIfExists(zip);
                return;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            if (db.update("update videos set status='DONE',frame_count=?,zip_size=? where id=? and attempt=?",
                    count,Files.size(zip),id,attempt)==1) Files.deleteIfExists(input);
            else Files.deleteIfExists(zip);
        } finally {
            try (var files = Files.list(temp)) {
                for (Path file : files.toList()) Files.deleteIfExists(file);
            }
            Files.deleteIfExists(temp);
        }
    }

    private int extract(Path input, Path temp, Path zip) throws IOException, InterruptedException {
        Process process = new ProcessBuilder(ffmpeg,"-nostdin","-v","error","-protocol_whitelist","file",
                "-format_whitelist","mov,matroska,webm,asf,flv,avi","-i",input.toString(),
                "-vf","fps=1","-threads","1",temp.resolve("frame_%04d.png").toString())
                .redirectError(ProcessBuilder.Redirect.INHERIT).start();
        try {
            if (!process.waitFor(10,TimeUnit.MINUTES) || process.exitValue()!=0)
                throw new IOException("Falha ou tempo excedido no FFmpeg");
        } finally {
            if (process.isAlive()) process.destroyForcibly().waitFor();
        }
        try (var frames = Files.list(temp);
             var out = new ZipOutputStream(new BufferedOutputStream(Files.newOutputStream(zip)))) {
            out.setLevel(0);
            int count=0;
            for (Path frame : frames.sorted().toList()) {
                out.putNextEntry(new ZipEntry(frame.getFileName().toString()));
                Files.copy(frame,out);
                out.closeEntry();
                count++;
            }
            if (count==0) throw new IOException("Nenhum quadro gerado");
            return count;
        }
    }
}
