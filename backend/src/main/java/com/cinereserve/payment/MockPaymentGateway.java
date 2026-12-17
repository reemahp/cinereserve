package com.cinereserve.payment;

import com.cinereserve.common.ApiException;
import java.math.BigDecimal;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * A pretend payment provider so the booking flow has a real "pay" step without any external service.
 *
 * Test cards (any expiry in the future, any 3-digit CVV):
 * <ul>
 *   <li>4242 4242 4242 4242 - approved</li>
 *   <li>any card number ending in 0002 - declined</li>
 * </ul>
 * The card number must be 12 to 19 digits and pass the Luhn checksum, like a real one.
 * Card details are only checked here; they are never stored or logged.
 */
@Component
public class MockPaymentGateway {

    private static final Logger log = LoggerFactory.getLogger(MockPaymentGateway.class);

    /** Charges the card and returns the provider's payment id, or throws PAYMENT_DECLINED (402). */
    public String charge(BigDecimal amount, String cardNumber, String bookingReference) {
        String digits = cardNumber.replaceAll("[\\s-]", "");
        if (!digits.matches("\\d{12,19}") || !passesLuhn(digits)) {
            throw ApiException.badRequest("INVALID_CARD", "That card number is not valid");
        }
        if (digits.endsWith("0002")) {
            log.info("Mock payment DECLINED for booking {}", bookingReference);
            throw new ApiException(HttpStatus.PAYMENT_REQUIRED, "PAYMENT_DECLINED",
                    "Your card was declined. Try another card.");
        }
        String paymentId = "PAY-" + UUID.randomUUID().toString().substring(0, 18).toUpperCase();
        log.info("Mock payment of {} approved for booking {} -> {}", amount, bookingReference, paymentId);
        return paymentId;
    }

    /** Gives the money back (used when a payment succeeded but the hold was lost meanwhile). */
    public void refund(String paymentId, BigDecimal amount, String bookingReference) {
        log.info("Mock refund of {} for booking {} (payment {})", amount, bookingReference, paymentId);
    }

    /** The checksum every real card number satisfies. */
    static boolean passesLuhn(String digits) {
        int sum = 0;
        boolean doubleIt = false;
        for (int i = digits.length() - 1; i >= 0; i--) {
            int d = digits.charAt(i) - '0';
            if (doubleIt) {
                d *= 2;
                if (d > 9) {
                    d -= 9;
                }
            }
            sum += d;
            doubleIt = !doubleIt;
        }
        return sum % 10 == 0;
    }
}
