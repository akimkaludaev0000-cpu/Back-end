package com.example.demo.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * CORS: фронтенд (React/Vite на другом порту/домене) может ходить в /api/** и загружать фото с /uploads/**.
 * Раздача самих фото — в FileController (они лежат в БД, а не в папке).
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        // Для хакатона разрешаем всё. Без cookies/credentials, поэтому "*" допустим.
        registry.addMapping("/api/**")
                .allowedOrigins("*")
                .allowedMethods("*")
                .allowedHeaders("*");
        registry.addMapping("/uploads/**")
                .allowedOrigins("*")
                .allowedMethods("GET", "HEAD");
    }
}
