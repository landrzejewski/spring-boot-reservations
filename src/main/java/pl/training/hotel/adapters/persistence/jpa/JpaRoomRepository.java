package pl.training.hotel.adapters.persistence.jpa;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface JpaRoomRepository extends JpaRepository<RoomEntity, UUID> {

    @EntityGraph(attributePaths = "reservations")
    Optional<RoomEntity> findByNumber(String number);

}
