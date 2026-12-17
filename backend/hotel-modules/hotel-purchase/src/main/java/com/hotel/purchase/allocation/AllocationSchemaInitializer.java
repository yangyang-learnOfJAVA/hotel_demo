package com.hotel.purchase.allocation;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class AllocationSchemaInitializer implements ApplicationRunner {
    private final JdbcTemplate jdbc;

    @Override
    public void run(ApplicationArguments args) {
        Integer length = jdbc.queryForObject("""
                SELECT CHARACTER_MAXIMUM_LENGTH FROM information_schema.COLUMNS
                WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='pur_kitchen_alloc' AND COLUMN_NAME='unit'
                """, Integer.class);
        if (length != null && length < 32) {
            new ResourceDatabasePopulator(new ClassPathResource("db/20261217_kitchen_allocation.sql"))
                    .execute(jdbc.getDataSource());
        }
    }
}
