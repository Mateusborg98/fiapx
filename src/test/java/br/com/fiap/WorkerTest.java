package br.com.fiap;

import java.nio.file.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.embedded.*;
import static org.junit.jupiter.api.Assertions.*;

class WorkerTest {
    @Test
    void onlyExpiredWorkIsReclaimed(@TempDir Path storage) throws Exception {
        var source = new EmbeddedDatabaseBuilder().setType(EmbeddedDatabaseType.H2)
                .addScript("classpath:schema.sql").build();
        try {
            var db = new JdbcTemplate(source);
            db.update("insert into accounts values ('alice','hash')");
            for (String id : new String[]{"expired","active"}) {
                db.update("insert into videos(id,original_name,owner_name,status,lease_until) values (?,?,'alice','PROCESSING',?)",
                        id,id,id.equals("active")?Long.MAX_VALUE:0L);
                Files.writeString(storage.resolve(id),"invalid");
            }
            new Worker(db,storage,"missing-ffmpeg-for-test").processNext();
            assertEquals("FAILED", db.queryForObject("select status from videos where id='expired'",String.class));
            assertEquals("PROCESSING", db.queryForObject("select status from videos where id='active'",String.class));
            assertTrue(Files.exists(storage.resolve("expired")));
        } finally {
            source.shutdown();
        }
    }
}
