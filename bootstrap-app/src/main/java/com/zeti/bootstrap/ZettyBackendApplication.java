package com.zeti.bootstrap;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;


@SpringBootApplication(
        scanBasePackages = {
                "com.zeti.bootstrap",
                "com.zeti.application",
                "com.zeti.infrastructure"
        }
)
@EntityScan("com.zeti.domain")
@EnableJpaRepositories("com.zeti.infrastructure")
public class ZettyBackendApplication {

    public static void main(String[] args) {
        SpringApplication.run(ZettyBackendApplication.class, args);
    }
}
