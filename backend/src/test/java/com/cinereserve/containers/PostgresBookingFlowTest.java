package com.cinereserve.containers;

import com.cinereserve.BookingFlowTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.annotation.DirtiesContext;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** hold -> pay / decline / cancel on real PostgreSQL. */
@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext // close the Spring context (and its jobs) before this class's container stops
class PostgresBookingFlowTest extends BookingFlowTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");
}
