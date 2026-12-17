package com.surgedynamic.surgedynamic_backend.config;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;

public class DatabaseConfig {
    public static void ensureDatabaseExists(String url, String user, String pass) {
        if (url == null || !url.contains("localhost:5432/surgedynamic_db")) return;
        String adminUrl = url.replace("/surgedynamic_db", "/postgres");
        try (Connection conn = DriverManager.getConnection(adminUrl, user, pass);
             Statement stmt = conn.createStatement()) {
            stmt.executeUpdate("CREATE DATABASE surgedynamic_db");
            System.out.println("Auto-created database: surgedynamic_db");
        } catch (Exception ignored) {
        }
    }
}
