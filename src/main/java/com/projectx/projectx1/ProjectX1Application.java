package com.projectx.projectx1;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Main application class to bootstrap the Spring Boot application.
 */
@SpringBootApplication
@EnableJpaRepositories("com.projectx.projectx1.dto.repo")
@EnableAsync
@EnableScheduling
public class ProjectX1Application {

    static void main(String[] args) {
        SpringApplication.run(ProjectX1Application.class, args);
    }

}
