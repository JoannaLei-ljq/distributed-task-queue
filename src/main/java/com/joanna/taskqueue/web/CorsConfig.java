package com.joanna.taskqueue.web;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Allows the React dashboard (dashboard/, run separately via `npm run dev`
 * on Vite's default port) to call the API from a different origin. Includes
 * POST so the dashboard's submit-job form can call POST /jobs directly.
 */
@Configuration
public class CorsConfig implements WebMvcConfigurer {

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/**")
                .allowedOriginPatterns("http://localhost:*")
                .allowedMethods("GET", "POST");
    }
}
