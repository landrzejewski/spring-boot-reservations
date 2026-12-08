package pl.training.hotel.adapters.persistence.jpa;

import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import pl.training.common.PageSpec;
import pl.training.common.ResultPage;
import pl.training.hotel.application.RoomRepository;
import pl.training.hotel.domain.Room;
import pl.training.hotel.domain.RoomNumber;

import java.util.Optional;

@Primary
@Transactional(propagation = Propagation.MANDATORY)
@Component
public class JpaRoomRepositoryAdapter implements RoomRepository {

    private final JpaRoomRepository repository;
    private final JpaRoomModelMapper mapper;

    public JpaRoomRepositoryAdapter(final JpaRoomRepository repository, final JpaRoomModelMapper mapper) {
        this.repository = repository;
        this.mapper = mapper;
    }

    @Override
    public Room save(final Room room) {
        var roomEntity = repository.findById(room.getId().value())
                .orElseGet(RoomEntity::new);
        mapper.update(roomEntity, room);
        var persistedEntity = repository.save(roomEntity);
        return mapper.toDomain(persistedEntity);
    }

    @Override
    public ResultPage<Room> findAll(final PageSpec pageSpec) {
        var pageable = mapper.toEntity(pageSpec);
        var roomEntitiesPage = repository.findAll(pageable);
        return mapper.toDomain(roomEntitiesPage);
    }

    @Override
    public Optional<Room> findByNumber(final RoomNumber roomNumber) {
        return repository.findByNumber(roomNumber.value())
                .map(mapper::toDomain);
    }

}
