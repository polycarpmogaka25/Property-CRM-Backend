package com.projectx.projectx1;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

@SpringBootApplication
@EnableJpaRepositories("com.projectx.projectx1.dto.repo")
public class ProjectX1Application {

    static void main(String[] args) {
        SpringApplication.run(ProjectX1Application.class, args);
    }

}
