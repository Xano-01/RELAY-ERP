package com.relay.mdm;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class RelayMdmApplication {
    @org.springframework.context.annotation.Bean
    org.springframework.boot.ApplicationRunner decimalUnitColumns(org.springframework.jdbc.core.JdbcTemplate jdbc) {
        return args -> {
            for (var entry : java.util.Map.of("mdm_unit_line", java.util.List.of("factor"),
                    "mdm_sku", java.util.List.of("purchase_factor","sales_factor")).entrySet()) {
                for (String column : entry.getValue()) {
                    var row = jdbc.queryForMap("SHOW COLUMNS FROM " + entry.getKey() + " LIKE ?", column);
                    if (!row.get("Type").toString().startsWith("decimal")) {
                        jdbc.execute("ALTER TABLE " + entry.getKey() + " MODIFY COLUMN " + column + " DECIMAL(19,12) NOT NULL");
                    }
                }
            }
        };
    }
    public static void main(String[] args) { SpringApplication.run(RelayMdmApplication.class,args); }
}
