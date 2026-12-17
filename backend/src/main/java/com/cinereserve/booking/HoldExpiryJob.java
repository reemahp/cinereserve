package com.cinereserve.booking;

import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Every few seconds: find holds that ran out and give their seats back.
 * Each booking is released in its own small transaction (BookingService.expireHold), so one slow or
 * failing booking never blocks the rest. Correctness does not depend on this job being on time:
 * BookingService.hold already treats an expired hold as a free seat.
 */
@Component
@ConditionalOnProperty(name = "cinereserve.booking.expiry-job-enabled", havingValue = "true", matchIfMissing = true)
public class HoldExpiryJob {

    private static final Logger log = LoggerFactory.getLogger(HoldExpiryJob.class);
    private static final int BATCH = 100;

    private final BookingRepository bookingRepository;
    private final BookingService bookingService;

    public HoldExpiryJob(BookingRepository bookingRepository, BookingService bookingService) {
        this.bookingRepository = bookingRepository;
        this.bookingService = bookingService;
    }

    @Scheduled(fixedDelayString = "${cinereserve.booking.expiry-sweep-ms:15000}")
    public void releaseExpiredHolds() {
        List<Long> ids = bookingRepository.findExpiredHoldIds(Instant.now(), PageRequest.of(0, BATCH));
        int released = 0;
        for (Long id : ids) {
            try {
                if (bookingService.expireHold(id)) {
                    released++;
                }
            } catch (RuntimeException e) {
                log.warn("Could not expire hold {}: {}", id, e.toString());
            }
        }
        if (released > 0) {
            log.info("Released {} expired seat hold(s)", released);
        }
    }
}
