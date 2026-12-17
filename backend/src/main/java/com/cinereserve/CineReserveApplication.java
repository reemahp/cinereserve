package com.cinereserve;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;

/**
 * Entry point. Run this class from VS Code (the "Run" link above main) or use
 * "mvn spring-boot:run" / "java -jar cinereserve-0.2.0.jar".
 *
 * UserDetailsServiceAutoConfiguration is excluded because we do our own authentication with JWT;
 * otherwise Spring Boot would print a random "generated security password" at startup.
 */
@EnableScheduling   // runs the HoldExpiryJob
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class CineReserveApplication {

    public static void main(String[] args) {
        SpringApplication.run(CineReserveApplication.class, args);
    }
}
