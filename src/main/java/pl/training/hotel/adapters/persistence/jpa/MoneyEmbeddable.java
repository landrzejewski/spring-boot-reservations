package pl.training.hotel.adapters.persistence.jpa;

import jakarta.persistence.Embeddable;

import java.math.BigDecimal;

@Embeddable
public record MoneyEmbeddable(BigDecimal amount, String currencyCode) {
}
