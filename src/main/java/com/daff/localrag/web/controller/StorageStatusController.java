package com.daff.localrag.web.controller;

import com.daff.localrag.web.response.StorageStatusResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Locale;

@RestController
@RequiredArgsConstructor
@Slf4j
public class StorageStatusController {

    private final JdbcTemplate jdbcTemplate;

    @GetMapping("/api/status/storage")
    public StorageStatusResponse status() {
        String productName = databaseProductName();
        if (!"PostgreSQL".equalsIgnoreCase(productName)) {
            return unavailable(productName);
        }

        try {
            Long sizeBytes = jdbcTemplate.queryForObject(
                    "select pg_database_size(current_database())",
                    Long.class
            );
            if (sizeBytes == null) {
                return unavailable(productName);
            }
            return new StorageStatusResponse(true, productName, sizeBytes, formatBytes(sizeBytes));
        } catch (RuntimeException exception) {
            log.debug("Database size status is unavailable", exception);
            return unavailable(productName);
        }
    }

    private String databaseProductName() {
        try {
            return jdbcTemplate.execute((ConnectionCallback<String>) connection ->
                    connection.getMetaData().getDatabaseProductName()
            );
        } catch (RuntimeException exception) {
            log.debug("Database product name is unavailable", exception);
            return "unknown";
        }
    }

    private StorageStatusResponse unavailable(String productName) {
        return new StorageStatusResponse(false, productName, null, "unavailable");
    }

    private String formatBytes(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }

        double value = bytes;
        String[] units = {"KB", "MB", "GB", "TB"};
        int unitIndex = -1;
        do {
            value = value / 1024.0;
            unitIndex++;
        } while (value >= 1024.0 && unitIndex < units.length - 1);

        return String.format(Locale.ROOT, "%.1f %s", value, units[unitIndex]);
    }
}
