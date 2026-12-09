package com.example.radio_timer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Tur 6: v1→v2 geçişinin SQL'i Room'un dışa aktardığı şema (2.json) ile birebir aynı olmalı. */
public class MigrationSqlTest {

    @Test
    public void migrationMatchesExportedSchema() throws Exception {
        String json = new String(Files.readAllBytes(
                Paths.get("schemas/com.example.radio_timer.AppDatabase/2.json")), StandardCharsets.UTF_8);
        JSONObject db = new JSONObject(json).getJSONObject("database");
        assertEquals(2, db.getInt("version"));
        List<String> expected = new ArrayList<>();
        JSONArray entities = db.getJSONArray("entities");
        for (int i = 0; i < entities.length(); i++) {
            JSONObject e = entities.getJSONObject(i);
            String table = e.getString("tableName");
            if ("listening_logs".equals(table)) continue;
            expected.add(e.getString("createSql").replace("${TABLE_NAME}", table));
            JSONArray idx = e.optJSONArray("indices");
            if (idx == null) continue;
            for (int j = 0; j < idx.length(); j++) {
                expected.add(idx.getJSONObject(j).getString("createSql").replace("${TABLE_NAME}", table));
            }
        }
        assertEquals(expected, Arrays.asList(AppDatabase.MIGRATION_1_2_SQL));
    }

    @Test
    public void migrationNeverTouchesListeningLogs() {
        for (String sql : AppDatabase.MIGRATION_1_2_SQL) {
            assertTrue(sql.startsWith("CREATE"));
            assertTrue(!sql.contains("listening_logs"));
        }
    }
}
