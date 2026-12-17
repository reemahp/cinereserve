package com.cinereserve.containers;

import com.cinereserve.ConcurrentBookingTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.annotation.DirtiesContext;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * The same three races as ConcurrentBookingTest, but on a REAL PostgreSQL 16 (in Docker), with the
 * schema built by the Flyway migrations. This proves the row locks work on the production database,
 * not only on H2. @ServiceConnection points spring.datasource at the container automatically.
 */
@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext // close the Spring context (and its jobs) before this class's container stops
class PostgresConcurrentBookingTest extends ConcurrentBookingTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");
}
