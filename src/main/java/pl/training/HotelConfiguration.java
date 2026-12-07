package pl.training;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.EnableAspectJAutoProxy;
import org.springframework.context.annotation.PropertySource;
import pl.training.hotel.adapters.FloorRoomNumberGenerator;
import pl.training.hotel.adapters.SequentialRoomNumberGenerator;
import pl.training.hotel.adapters.StayPolicyAspect;
import pl.training.hotel.adapters.StayPolicyProperties;
import pl.training.hotel.application.*;

@PropertySource("classpath:application.properties")
@EnableAspectJAutoProxy
@ComponentScan
@Configuration
public class HotelConfiguration {

    @Bean
    public StayPolicyProperties stayPolicyProperties(@Value("${hotel.stay-policy.max-nights}") int maxNights) {
        return new StayPolicyProperties(maxNights);
    }

    @Bean
    public StayPolicyAspect stayPolicyAspect(StayPolicyProperties stayPolicyProperties) {
        return new StayPolicyAspect(stayPolicyProperties);
    }

    @Bean
    public RoomNumberGenerator standardRoomNumberGenerator() {
        return new FloorRoomNumberGenerator(10);
    }

    @Bean
    public RoomNumberGenerator suiteRoomNumberGenerator() {
        return new SequentialRoomNumberGenerator(900);
    }

    @Bean
    public AddReservationUseCase addReservationUseCase(DateTimeProvider dateTimeProvider,
                                                       ReservationEventPublisher reservationEventPublisher,
                                                       RoomRepository roomRepository) {
        return new AddReservationUseCase(dateTimeProvider, reservationEventPublisher, roomRepository);
    }

    @Bean
    public AddRoomUseCase addRoomUseCase(@Qualifier("standardRoomNumberGenerator") RoomNumberGenerator roomNumberGenerator,
                                         @Qualifier("suiteRoomNumberGenerator") RoomNumberGenerator suiteRoomNumberGenerator,
                                         RoomRepository roomRepository)  {
        return new AddRoomUseCase(roomNumberGenerator, suiteRoomNumberGenerator, roomRepository);
    }

    @Bean
    public GetRoomUseCase getRoomUseCase(RoomRepository roomRepository) {
        return new GetRoomUseCase(roomRepository);
    }

    @Bean
    public GetRoomsUseCase getRoomsUseCase(RoomRepository roomRepository) {
        return new GetRoomsUseCase(roomRepository);
    }

}
