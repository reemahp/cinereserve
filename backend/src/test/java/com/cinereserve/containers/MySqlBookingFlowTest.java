package com.cinereserve.containers;

import com.cinereserve.BookingFlowTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** hold -> pay / decline / cancel on real MySQL. */
@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext // close the Spring context (and its jobs) before this class's container stops
@TestPropertySource(properties = "spring.flyway.locations=classpath:db/migration/mysql")
class MySqlBookingFlowTest extends BookingFlowTest {

    @Container
    @ServiceConnection
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.4");
}
