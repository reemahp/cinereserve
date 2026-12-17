package com.cinereserve.containers;

import com.cinereserve.ConcurrentBookingTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** The races on a real MySQL 8.4 (InnoDB row locks), schema from the MySQL Flyway scripts. */
@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext // close the Spring context (and its jobs) before this class's container stops
@TestPropertySource(properties = "spring.flyway.locations=classpath:db/migration/mysql")
class MySqlConcurrentBookingTest extends ConcurrentBookingTest {

    @Container
    @ServiceConnection
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.4");
}
