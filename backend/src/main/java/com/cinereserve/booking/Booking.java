package com.cinereserve.booking;

import com.cinereserve.catalog.Show;
import com.cinereserve.user.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "bookings", indexes = @Index(name = "idx_bookings_user", columnList = "user_id"))
public class Booking {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Short public code shown to the customer, e.g. "CR7K2M9QXA". */
    @Column(nullable = false, unique = true, length = 20)
    private String reference;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    private User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "show_id")
    private Show show;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private BookingStatus status = BookingStatus.PENDING_PAYMENT;

    /** Snapshot such as "A1,A2" - still readable after the seats are released by a cancellation. */
    @Column(name = "seat_labels", nullable = false, length = 200)
    private String seatLabels;

    @Column(name = "total_amount", nullable = false, precision = 10, scale = 2)
    private BigDecimal totalAmount;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    /** While PENDING_PAYMENT: the moment the seat hold runs out. */
    @Column(name = "expires_at")
    private Instant expiresAt;

    @Column(name = "paid_at")
    private Instant paidAt;

    /** Id the (mock) payment provider gave us. Never a card number. */
    @Column(name = "payment_reference", length = 40)
    private String paymentReference;

    protected Booking() {
        // required by JPA
    }

    /** A new booking starts as a hold: PENDING_PAYMENT until {@code expiresAt}. */
    public Booking(String reference, User user, Show show, String seatLabels, BigDecimal totalAmount,
                   Instant expiresAt) {
        this.reference = reference;
        this.user = user;
        this.show = show;
        this.seatLabels = seatLabels;
        this.totalAmount = totalAmount;
        this.status = BookingStatus.PENDING_PAYMENT;
        this.createdAt = Instant.now();
        this.expiresAt = expiresAt;
    }

    public Long getId() {
        return id;
    }

    public String getReference() {
        return reference;
    }

    public User getUser() {
        return user;
    }

    public Show getShow() {
        return show;
    }

    public BookingStatus getStatus() {
        return status;
    }

    public String getSeatLabels() {
        return seatLabels;
    }

    public BigDecimal getTotalAmount() {
        return totalAmount;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public Instant getPaidAt() {
        return paidAt;
    }

    public String getPaymentReference() {
        return paymentReference;
    }

    /** True while the booking still owns its HELD seats. */
    public boolean isActiveHold(Instant now) {
        return status == BookingStatus.PENDING_PAYMENT && expiresAt != null && expiresAt.isAfter(now);
    }

    public void confirm(String paymentReference, Instant now) {
        this.status = BookingStatus.CONFIRMED;
        this.paymentReference = paymentReference;
        this.paidAt = now;
    }

    public void expire() {
        this.status = BookingStatus.EXPIRED;
    }

    public void cancel() {
        this.status = BookingStatus.CANCELLED;
    }
}
