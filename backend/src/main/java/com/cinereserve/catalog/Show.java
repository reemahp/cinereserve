package com.cinereserve.catalog;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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

/** One screening of one movie on one screen at one time. */
@Entity
@Table(name = "shows", indexes = {
        @Index(name = "idx_shows_start_time", columnList = "start_time"),
        @Index(name = "idx_shows_movie", columnList = "movie_id"),
        @Index(name = "idx_shows_screen", columnList = "screen_id")
})
public class Show {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "movie_id")
    private Movie movie;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "screen_id")
    private Screen screen;

    @Column(name = "start_time", nullable = false)
    private Instant startTime;

    @Column(name = "end_time", nullable = false)
    private Instant endTime;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal price;

    @Column(name = "premium_price", nullable = false, precision = 10, scale = 2)
    private BigDecimal premiumPrice;

    @Column(name = "recliner_price", nullable = false, precision = 10, scale = 2)
    private BigDecimal reclinerPrice;

    protected Show() {
        // required by JPA
    }

    public Show(Movie movie, Screen screen, Instant startTime, Instant endTime,
                BigDecimal price, BigDecimal premiumPrice, BigDecimal reclinerPrice) {
        this.movie = movie;
        this.screen = screen;
        this.startTime = startTime;
        this.endTime = endTime;
        this.price = price;
        this.premiumPrice = premiumPrice;
        this.reclinerPrice = reclinerPrice;
    }

    public Long getId() {
        return id;
    }

    public Movie getMovie() {
        return movie;
    }

    public Screen getScreen() {
        return screen;
    }

    public Instant getStartTime() {
        return startTime;
    }

    public Instant getEndTime() {
        return endTime;
    }

    /** The STANDARD seat price (also the "from" price shown in listings). */
    public BigDecimal getPrice() {
        return price;
    }

    public BigDecimal getPremiumPrice() {
        return premiumPrice;
    }

    public BigDecimal getReclinerPrice() {
        return reclinerPrice;
    }

    public BigDecimal priceFor(SeatTier tier) {
        return switch (tier) {
            case STANDARD -> price;
            case PREMIUM -> premiumPrice;
            case RECLINER -> reclinerPrice;
        };
    }
}
