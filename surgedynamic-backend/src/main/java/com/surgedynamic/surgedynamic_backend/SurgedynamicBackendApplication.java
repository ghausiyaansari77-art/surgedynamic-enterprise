package com.surgedynamic.surgedynamic_backend;

import com.surgedynamic.surgedynamic_backend.config.DatabaseConfig;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class SurgedynamicBackendApplication {

    public static void main(String[] args) {
        String dbUrl = System.getenv().getOrDefault("SPRING_DATASOURCE_URL", "jdbc:postgresql://localhost:5432/surgedynamic_db");
        String dbUser = System.getenv().getOrDefault("SPRING_DATASOURCE_USERNAME", "postgres");
        String dbPass = System.getenv().getOrDefault("SPRING_DATASOURCE_PASSWORD", "root");

        DatabaseConfig.ensureDatabaseExists(dbUrl, dbUser, dbPass);
        SpringApplication.run(SurgedynamicBackendApplication.class, args);
    }
}
