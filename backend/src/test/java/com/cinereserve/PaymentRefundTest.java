package com.cinereserve;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;

import com.cinereserve.booking.BookingDtos.BookingDto;
import com.cinereserve.booking.BookingDtos.BookingRequest;
import com.cinereserve.booking.BookingService;
import com.cinereserve.common.ApiException;
import com.cinereserve.events.OutboxRepository;
import com.cinereserve.payment.MockPaymentGateway;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/**
 * The card is charged OUTSIDE the seat locks. If the hold is lost while the card is being charged
 * (here: the customer cancels in another tab), the charge must be refunded and nothing confirmed.
 */
@SpringBootTest(properties = {
        "cinereserve.seed.enabled=false",
        "cinereserve.booking.expiry-job-enabled=false",
        "cinereserve.outbox.relay-enabled=false"})
@Import(TestShows.class)
class PaymentRefundTest {

    @Autowired BookingService bookingService;
    @Autowired OutboxRepository outboxRepository;
    @Autowired TestShows testShows;
    @MockitoSpyBean MockPaymentGateway gateway;

    @Test
    void holdLostDuringCharge_isRefunded() {
        TestShows.Fixture f = testShows.create(1);
        Long user = f.userIds().get(0);
        BookingDto held = bookingService.hold(user, new BookingRequest(f.showId(), List.of(f.showSeatIds().get(0))));
        long outboxBefore = outboxRepository.count();

        doAnswer(invocation -> {
            String paymentId = (String) invocation.callRealMethod();
            bookingService.cancel(user, held.id()); // hold disappears while "the bank" is working
            return paymentId;
        }).when(gateway).charge(any(), anyString(), anyString());

        assertThatThrownBy(() -> bookingService.pay(user, held.id(), BookingFlowTest.GOOD_CARD))
                .extracting(e -> ((ApiException) e).getCode()).isEqualTo("BOOKING_CANCELLED");
        verify(gateway).refund(anyString(), eq(new BigDecimal("200.00")), eq(held.reference()));
        assertThat(outboxRepository.count()).isEqualTo(outboxBefore);
    }
}
