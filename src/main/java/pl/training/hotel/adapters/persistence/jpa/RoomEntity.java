package pl.training.hotel.adapters.persistence.jpa;

import jakarta.persistence.*;
import org.hibernate.annotations.OptimisticLock;
import pl.training.hotel.domain.RoomType;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Table(name = "rooms")
@Entity(name = "Room")
public class RoomEntity {

    @Id
    private UUID id;
    @Version
    private Long version;
    @Column(unique = true, nullable = false, length = 5)
    private String number;
    @Enumerated(EnumType.STRING)
    private RoomType type;
    @Embedded
    @AttributeOverride(name = "amount", column = @Column(name = "price_amount"))
    @AttributeOverride(name = "currencyCode", column = @Column(name = "price_currency", length = 3))
    private MoneyEmbeddable pricePerNight;
    @Embedded
    @AttributeOverride(name = "amount", column = @Column(name = "revenue_amount"))
    @AttributeOverride(name = "currencyCode", column = @Column(name = "revenue_currency", length = 3))
    private MoneyEmbeddable revenue;
    // Kolekcja po stronie mappedBy domyślnie nie podbija wersji właściciela. Wymuszamy to, żeby dwie równoległe
    // transakcje dodające rezerwacje do tego samego pokoju nie ominęły sprawdzenia kolizji terminów w agregacie.
    @OptimisticLock(excluded = false)
    @OrderBy("checkIn")
    @OneToMany(mappedBy = "room", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<ReservationEntity> reservations = new ArrayList<>();

    public void addReservation(ReservationEntity reservation) {
        reservation.setRoom(this);
        reservations.add(reservation);
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public Long getVersion() {
        return version;
    }

    public String getNumber() {
        return number;
    }

    public void setNumber(String number) {
        this.number = number;
    }

    public RoomType getType() {
        return type;
    }

    public void setType(RoomType type) {
        this.type = type;
    }

    public MoneyEmbeddable getPricePerNight() {
        return pricePerNight;
    }

    public void setPricePerNight(MoneyEmbeddable pricePerNight) {
        this.pricePerNight = pricePerNight;
    }

    public MoneyEmbeddable getRevenue() {
        return revenue;
    }

    public void setRevenue(MoneyEmbeddable revenue) {
        this.revenue = revenue;
    }

    public List<ReservationEntity> getReservations() {
        return reservations;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof RoomEntity that)) {
            return false;
        }
        return Objects.equals(getId(), that.getId());
    }

    @Override
    public int hashCode() {
        return Objects.hash(getId());
    }

}
