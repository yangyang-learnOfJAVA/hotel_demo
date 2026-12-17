package com.hotel.purchase.requisition;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.stereotype.Component;

@Component
@Order(25)
@RequiredArgsConstructor
class PreciousRegistrationInitializer implements ApplicationRunner {
    private final JdbcTemplate jdbc;

    @Value("${hotel.precious-registration.seed-demo:false}")
    private boolean seedDemo;

    @Override
    public void run(ApplicationArguments args) {
        Integer columns = jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE()
                AND TABLE_NAME='pur_food_loss' AND COLUMN_NAME='record_type'
                """, Integer.class);
        if (columns != null && columns == 0) {
            new ResourceDatabasePopulator(new ClassPathResource("db/20261217_precious_registration.sql"))
                    .execute(jdbc.getDataSource());
        }
        if (seedDemo) {
            seed("demo-precious-cold-use", "USAGE", "三文鱼", "冷菜", "0.800", "公斤", "冷盘备餐使用");
            seed("demo-precious-hot-use", "USAGE", "10头鲍鱼", "热厨", "6", "个", "宴会菜品备餐使用");
            seed("demo-precious-cold-loss", "LOSS", "三文鱼", "冷菜", "0.120", "公斤", "切配修整损耗");
            jdbc.update("""
                    INSERT INTO pur_kitchen_clock (id, updated_at) VALUES (1, NOW(3))
                    ON DUPLICATE KEY UPDATE updated_at=NOW(3)
                    """);
        }
    }

    private void seed(String id, String type, String name, String station, String quantity, String unit, String reason) {
        jdbc.update("""
                INSERT INTO pur_food_loss
                  (id, record_type, demo, item_name, station_name, person_name, quantity, unit, reason, created_at)
                SELECT ?, ?, 1, item_name, ?, '演示记录', ?, ?, ?, NOW()
                FROM pur_precious_name WHERE item_name=?
                ON DUPLICATE KEY UPDATE id=pur_food_loss.id
                """, id, type, station, new java.math.BigDecimal(quantity), unit, reason, name);
    }
}
