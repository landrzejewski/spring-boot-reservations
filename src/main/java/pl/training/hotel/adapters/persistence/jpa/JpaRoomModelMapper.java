package pl.training.hotel.adapters.persistence.jpa;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;
import pl.training.common.PageSpec;
import pl.training.common.ResultPage;
import pl.training.hotel.domain.*;

import java.util.Currency;

import static java.util.stream.Collectors.toSet;

@Component
public class JpaRoomModelMapper {

    public void update(final RoomEntity roomEntity, final Room room) {
        roomEntity.setId(room.getId().value());
        roomEntity.setNumber(room.getNumber().value());
        roomEntity.setType(room.getType());
        roomEntity.setPricePerNight(toEntity(room.getPricePerNight()));
        roomEntity.setRevenue(toEntity(room.getRevenue()));
        var storedReservationIds = roomEntity.getReservations().stream()
                .map(ReservationEntity::getId)
                .collect(toSet());
        room.getReservations().stream()
                .filter(reservation -> !storedReservationIds.contains(reservation.id().value()))
                .map(this::toEntity)
                .forEach(roomEntity::addReservation);
    }

    public Room toDomain(final RoomEntity roomEntity) {
        var reservations = roomEntity.getReservations().stream()
                .map(this::toDomain)
                .toList();
        return new Room(
                new RoomId(roomEntity.getId()),
                new RoomNumber(roomEntity.getNumber()),
                roomEntity.getType(),
                toDomain(roomEntity.getPricePerNight()),
                reservations
        );
    }

    public Pageable toEntity(final PageSpec pageSpec) {
        return PageRequest.of(pageSpec.index(), pageSpec.size(), Sort.by("number"));
    }

    public ResultPage<Room> toDomain(final Page<RoomEntity> page) {
        var content = page.stream()
                .map(this::toDomain)
                .toList();
        return new ResultPage<>(content, new PageSpec(page.getNumber(), page.getSize()), page.getTotalPages());
    }

    private ReservationEntity toEntity(final Reservation reservation) {
        var reservationEntity = new ReservationEntity();
        reservationEntity.setId(reservation.id().value());
        reservationEntity.setTimestamp(reservation.timestamp());
        reservationEntity.setCheckIn(reservation.period().checkIn());
        reservationEntity.setCheckOut(reservation.period().checkOut());
        reservationEntity.setGuests(reservation.guests());
        reservationEntity.setValue(toEntity(reservation.value()));
        return reservationEntity;
    }

    private Reservation toDomain(final ReservationEntity reservationEntity) {
        return new Reservation(
                new ReservationId(reservationEntity.getId()),
                reservationEntity.getTimestamp(),
                new StayPeriod(reservationEntity.getCheckIn(), reservationEntity.getCheckOut()),
                reservationEntity.getGuests(),
                toDomain(reservationEntity.getValue())
        );
    }

    private MoneyEmbeddable toEntity(final Money money) {
        return new MoneyEmbeddable(money.amount(), money.currency().getCurrencyCode());
    }

    private Money toDomain(final MoneyEmbeddable money) {
        return new Money(money.amount(), Currency.getInstance(money.currencyCode()));
    }

}
