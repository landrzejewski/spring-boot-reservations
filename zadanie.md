## Część 1 – JPA i Spring Data w pigułce

### Po co osobna warstwa utrwalania?
Do tej pory pokoje żyły w `HashMapRoomRepository`, więc znikały po zatrzymaniu aplikacji. Teraz zapisujemy je
w bazie PostgreSQL.
* Architektura się nie zmienia. Przypadki użycia znają tylko port `RoomRepository`, a dostęp do bazy to kolejny
  **adapter** tego portu.
* Domena nie dostaje żadnej adnotacji JPA. Model domenowy (`Room`, `Reservation`) i model utrwalania
  (`RoomEntity`, `ReservationEntity`) to osobne klasy, a między nimi tłumaczy **mapper**. Dzięki temu schemat bazy
  może się zmieniać niezależnie od reguł biznesowych i odwrotnie.

### Elementy stosu
| Element | Rola | W projekcie |
|---|---|---|
| **Sterownik JDBC** | niskopoziomowa komunikacja z bazą | `org.postgresql:postgresql` |
| **Pula połączeń** (`DataSource`) | wielokrotne użycie otwartych połączeń | HikariCP |
| **JPA** (`jakarta.persistence`) | standard mapowania obiektowo-relacyjnego: adnotacje, `EntityManager`, JPQL | samo API |
| **Hibernate** | implementacja (dostawca) JPA | `hibernate-core` |
| **spring-orm** | integracja JPA ze Springiem: fabryka `EntityManagerFactory`, menedżer transakcji | `LocalContainerEntityManagerFactoryBean`, `JpaTransactionManager` |
| **Spring Data JPA** | repozytoria, których implementację Spring generuje z interfejsu | `JpaRoomRepository` |

### Pojęcia JPA
| Pojęcie | Znaczenie | Przykład z tego zadania |
|---|---|---|
| **Encja** (`@Entity`) | klasa mapowana na tabelę, z identyfikatorem (`@Id`) i konstruktorem bezargumentowym | `RoomEntity` → tabela `rooms` |
| **Obiekt osadzony** (`@Embeddable`, `@Embedded`) | wartość bez własnej tożsamości, zapisana w kolumnach tabeli właściciela | `MoneyEmbeddable` → `price_amount`, `price_currency` |
| **Kontekst utrwalania** (*persistence context*) | encje zarządzane przez `EntityManager` w ramach transakcji; działa jak pamięć podręczna: ten sam wiersz wczytany dwa razy to ten sam obiekt, a ponowny odczyt po id nie idzie do bazy | pokój wczytany w `AddReservationUseCase` |
| **Dirty checking** | przy zatwierdzaniu transakcji Hibernate porównuje stan zarządzanych encji z tym, co wczytał, i sam generuje `UPDATE` | zmiana przychodu pokoju |
| **Strona właścicielska relacji** | strona z kluczem obcym; `mappedBy` oznacza stronę odwrotną (*inverse*) | `ReservationEntity.room` (kolumna `room_id`) |
| **Kaskada** (`cascade`) | przeniesienie operacji (np. zapisu) z encji nadrzędnej na powiązane | zapis pokoju zapisuje nowe rezerwacje |
| **Leniwe ładowanie** (`LAZY`) | relacja jest wczytywana dopiero przy pierwszym użyciu, i tylko w otwartym kontekście; relacje `*ToMany` są leniwe domyślnie, `*ToOne` nie | `RoomEntity.reservations` |
| **Optymistyczne blokowanie** (`@Version`) | każdy `UPDATE` ma warunek `where version = ?` i zwiększa wersję; jeśli ktoś zmienił wiersz w międzyczasie, transakcja kończy się wyjątkiem | `RoomEntity.version` |

### Konfiguracja bez Spring Boota
Spring Boot skonfigurowałby wszystko sam na podstawie `application.properties`. Tutaj trzy beany definiujesz ręcznie:
```
DataSource (Hikari) ──► LocalContainerEntityManagerFactoryBean (Hibernate) ──► JpaTransactionManager
```
* `@EnableTransactionManagement` rejestruje obsługę `@Transactional`. To zwykłe Spring AOP: bean z `@Transactional`
  dostaje proxy, tak samo jak beany z aspektami z poprzedniego etapu.
* `@EnableJpaRepositories` wyszukuje interfejsy repozytoriów (domyślnie w pakiecie klasy konfiguracyjnej
  i podpakietach) i tworzy ich implementacje. Używa beanów o nazwach `entityManagerFactory` i `transactionManager`,
  dlatego metody `@Bean` muszą się tak nazywać.

### Spring Data – repozytoria
* Interfejs `JpaRepository<RoomEntity, UUID>` daje gotowe metody `save`, `findById`, `findAll(Pageable)`, `count`, `delete` itd.
* **Zapytania pochodne**: implementacja powstaje z nazwy metody, np. `findByNumber(String number)` to
  `select r from Room r where r.number = ?1`. W JPQL używa się **nazwy encji** (`@Entity(name = "Room")`), a nie nazwy tabeli.
* `@Query` pozwala napisać własne zapytanie JPQL, a z `nativeQuery = true` zapytanie SQL. Parametry nazwane (`:type`)
  wymagają znajomości nazw parametrów metody. Projekt **nie** jest kompilowany z `-parameters`, więc dodaj wtedy `@Param("type")`.
* `@EntityGraph(attributePaths = "reservations")` wczytuje relację razem z encją w jednym zapytaniu (`left join`).
* `Pageable` (np. `PageRequest.of(index, size, Sort.by("number"))`) opisuje stronę wyników, a `Page` zwraca treść i liczbę stron.
* `save(entity)` dla nowej encji wywołuje `persist`, a dla istniejącej `merge`. O tym, czy encja jest nowa, decyduje pole
  `@Version` (`null` oznacza nową encję). Jeśli encja nie ma wersji, decyduje identyfikator.

### Transakcje
* `@Transactional` na klasie obejmuje jej metody wywoływane **przez proxy**. Wywołanie `this.metoda()` omija
  transakcję tak samo, jak omija aspekty.
* Propagacja `REQUIRED` (domyślna) dołącza do istniejącej transakcji albo rozpoczyna nową. Przy `MANDATORY` transakcja
  musi już istnieć, inaczej leci `IllegalTransactionStateException`. Ustawiamy ją na adapterze, żeby granicę
  transakcji zawsze wyznaczał przypadek użycia, a nie repozytorium.
* Wyjątek niekontrolowany (`RuntimeException`) wycofuje transakcję. Wyjątek kontrolowany domyślnie **nie** wycofuje
  (można to zmienić atrybutem `rollbackFor`).
* `readOnly = true` to wskazówka dla Hibernate i sterownika: Hibernate nie śledzi zmian encji i nie robi `flush`.

---

## Część 2 – Zadanie
Po każdym kroku uruchom aplikację i sprawdź efekt opisany w punkcie **Sprawdź**.

### Krok 1 – Zależności i baza danych
* W `pom.xml` dodaj właściwość `<spring.version>7.1.0</spring.version>` i użyj jej w `spring-context` oraz
  `spring-aspects`. Dodaj zależności:
  * `org.postgresql:postgresql:42.7.15`
  * `com.zaxxer:HikariCP:7.1.0`
  * `org.hibernate.orm:hibernate-core:7.4.17.Final`
  * `org.springframework:spring-orm:${spring.version}`
  * `org.springframework.data:spring-data-jpa:4.2.0`
* W katalogu głównym projektu utwórz `docker-compose.yml`:
  ```yaml
  services:
    postgres:
      image: postgres:19-alpine
      ports:
        - "5432:5432"
      environment:
        - POSTGRES_USER=admin
        - POSTGRES_PASSWORD=admin
        - POSTGRES_DB=hotel
  ```
* Utwórz `src/main/resources/jdbc.properties`:
  ```properties
  database.username=admin
  database.password=admin
  database.url=jdbc:postgresql://localhost:5432/hotel
  database.driver=org.postgresql.Driver
  database.pool-size=5
  ```

**Sprawdź:** `docker compose up -d`, a potem `docker compose exec postgres psql -U admin -d hotel -c 'select version()'`.
Jeśli port 5432 jest zajęty (np. przez kontener z innego projektu), zatrzymaj tamten kontener.

### Krok 2 – Konfiguracja (`pl.training.PersistenceConfiguration`)
Osobna klasa konfiguracyjna z adnotacjami `@PropertySource("classpath:jdbc.properties")`, `@EnableJpaRepositories`,
`@EnableTransactionManagement` i `@Configuration`. Leży w pakiecie `pl.training`, więc znajdzie ją istniejące
`@ComponentScan` z `HotelConfiguration`.

* `DataSource dataSource(Environment environment)` zwraca `HikariDataSource` z nazwą użytkownika, hasłem, adresem,
  klasą sterownika i rozmiarem puli. Wartości odczytuj przez `environment.getRequiredProperty(...)`, które od razu
  zgłasza błąd, gdy klucza brakuje. Rozmiar puli: `getRequiredProperty("database.pool-size", Integer.class)`.
* `LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource dataSource)`:
  * `setDataSource(dataSource)`, `setPackagesToScan("pl.training")`,
    `setPersistenceProviderClass(HibernatePersistenceProvider.class)`
  * `setJpaPropertyMap(Map.of(...))` z dwoma ustawieniami:
    * `jakarta.persistence.schema-generation.database.action` = `drop-and-create`. Przy każdym starcie schemat jest
      tworzony od nowa na podstawie encji. Jest to potrzebne, bo generatory numerów pokoi zaczynają przy każdym
      uruchomieniu od 101, więc drugie uruchomienie na starych danych naruszyłoby unikalność numeru.
    * `hibernate.physical_naming_strategy` = `CamelCaseToUnderscoresNamingStrategy.class.getName()`
      (`org.hibernate.boot.model.naming`). Pole `checkIn` trafia wtedy do kolumny `check_in`. Spring Boot ustawia tę
      strategię domyślnie, a sam Hibernate zostawia nazwy bez zmian, więc PostgreSQL zamieniłby je na `checkin`.
* `PlatformTransactionManager transactionManager(EntityManagerFactory entityManagerFactory)` zwraca
  `new JpaTransactionManager(entityManagerFactory)`. Parametr ma typ `EntityManagerFactory`, choć bean jest typu
  `LocalContainerEntityManagerFactoryBean`. Ten bean to `FactoryBean`, więc kontener wstrzykuje jego produkt.

**Sprawdź:** aplikacja działa jak wcześniej (repozytorium to wciąż `HashMapRoomRepository`), a na starcie pojawia się
log Hibernate `HHH10001005: Database info` z adresem bazy. Ostrzeżenie `SLF4J(W): No SLF4J providers were found`
pochodzi z HikariCP i jest nieszkodliwe (zob. **Uruchomienie**).

### Krok 3 – Model JPA (pakiet `pl.training.hotel.adapters.persistence.jpa`)
* `MoneyEmbeddable`: rekord `(BigDecimal amount, String currencyCode)` z adnotacją `@Embeddable`. Hibernate od wersji
  6.2 obsługuje rekordy jako obiekty osadzone i tworzy je przez konstruktor kanoniczny.
* `RoomEntity` z adnotacjami `@Entity(name = "Room")` i `@Table(name = "rooms")`:
  * `@Id UUID id`. Identyfikator nadaje domena (`RoomId`), więc **bez** `@GeneratedValue`. W PostgreSQL kolumna ma typ `uuid`.
  * `@Version Long version`
  * `String number` z `@Column(unique = true, nullable = false, length = 5)`
  * `RoomType type` z `@Enumerated(EnumType.STRING)`. Domyślne `ORDINAL` zapisuje numer stałej, który zmieni
    znaczenie po zmianie kolejności stałych w enumie.
  * `pricePerNight` i `revenue` typu `MoneyEmbeddable` z `@Embedded`. Oba pola mają te same atrybuty, więc kolumny
    rozróżnij przez `@AttributeOverride`: `price_amount`, `price_currency`, `revenue_amount`, `revenue_currency`
    (walutom ustaw `length = 3`).
  * `List<ReservationEntity> reservations = new ArrayList<>()` z adnotacjami
    `@OneToMany(mappedBy = "room", cascade = CascadeType.ALL, orphanRemoval = true)`, `@OrderBy("checkIn")`
    oraz `@OptimisticLock(excluded = false)` (wyjaśnienie niżej)
  * metoda pomocnicza `addReservation(ReservationEntity reservation)`, która ustawia obie strony relacji
    (`reservation.setRoom(this)` i dodanie do listy)
  * gettery i settery; `equals` i `hashCode` tylko po `id`, tak jak w `PaymentEntity` z przykładu
* `ReservationEntity` z adnotacjami `@Entity(name = "Reservation")` i `@Table(name = "reservations")`:
  * `@Id UUID id`
  * `RoomEntity room` z `@ManyToOne(fetch = FetchType.LAZY, optional = false)` i `@JoinColumn(name = "room_id")`
  * `ZonedDateTime timestamp`, `LocalDate checkIn`, `LocalDate checkOut`, `int guests`
  * `MoneyEmbeddable value` z `@Embedded` i kolumnami `value_amount`, `value_currency`
* **Po co `@OptimisticLock(excluded = false)`?** Kolekcja po stronie `mappedBy` jest domyślnie wyłączona
  z blokowania optymistycznego. Dodanie rezerwacji nie zmienia samo z siebie żadnej kolumny tabeli `rooms`, więc
  wersja pokoju nie rośnie. Tymczasem kolizję terminów sprawdza agregat `Room` w pamięci. Bez podbicia wersji dwie
  równoległe transakcje mogłyby więc dodać nakładające się rezerwacje. Adnotacja Hibernate sprawia, że każda zmiana
  kolekcji podbija wersję pokoju, a jedna z takich transakcji się nie powiedzie. Zmiana przychodu też podbija wersję,
  ale nie przy rezerwacji o wartości 0.

**Sprawdź:** po uruchomieniu `docker compose exec postgres psql -U admin -d hotel -c '\d rooms' -c '\d reservations'`
pokazuje obie tabele, unikalny indeks `rooms_number_key`, ograniczenie `check` na kolumnie `type` i klucz obcy `room_id`.

### Krok 4 – Repozytorium Spring Data
```java
public interface JpaRoomRepository extends JpaRepository<RoomEntity, UUID> {

    @EntityGraph(attributePaths = "reservations")
    Optional<RoomEntity> findByNumber(String number);

}
```
Nie piszesz implementacji, bo Spring Data tworzy ją przy starcie kontenera. `@EntityGraph` jest tu uzasadnione: aby
dodać rezerwację, agregat potrzebuje wszystkich istniejących rezerwacji pokoju (sprawdzenie kolizji), więc lepiej
wczytać je od razu, w tym samym zapytaniu.

### Krok 5 – Odtwarzanie agregatu `Room`
`Room` ma tylko konstruktor tworzący pusty pokój. Rezerwacje i przychód zmienia wyłącznie `registerReservation`, które
sprawdza reguły biznesowe (np. „pobyt nie może zaczynać się przed dniem rezerwacji”) i publikuje zdarzenia. Przy
odczycie z bazy reguł nie należy sprawdzać ponownie: zapisane dane były już poprawne, a reguły mogą się z czasem
zmienić. Dodaj do `Room` konstruktor odtwarzający stan:
```java
public Room(final RoomId id, final RoomNumber number, final RoomType type, final Money pricePerNight,
            final List<Reservation> reservations) {
    this(id, number, type, pricePerNight);
    reservations.forEach(this::commit);
}
```
`commit` dodaje rezerwację i dolicza jej wartość do przychodu. Przychód jest wartością wyliczaną, więc kolumna
`revenue_amount` jest tylko zapisywana (przydaje się w raportach), a przy odczycie nie jest używana.

### Krok 6 – Mapper (`JpaRoomModelMapper`, `@Component`)
* `void update(RoomEntity roomEntity, Room room)` przepisuje pola pokoju na encję i **dodaje tylko te rezerwacje,
  których encja jeszcze nie ma** (porównanie zbioru identyfikatorów). Nowe rezerwacje dodawaj przez
  `roomEntity.addReservation(...)`.
* `Room toDomain(RoomEntity roomEntity)` korzysta z nowego konstruktora `Room`. Do tego prywatne metody konwersji
  `Reservation` ↔ `ReservationEntity` i `Money` ↔ `MoneyEmbeddable` (`Currency.getInstance(currencyCode)`).
* `Pageable toEntity(PageSpec pageSpec)` zwraca `PageRequest.of(pageSpec.index(), pageSpec.size(), Sort.by("number"))`.
  Sortowanie jest potrzebne, bo bez `order by` baza nie gwarantuje kolejności wierszy i strony mogłyby się nakładać.
* `ResultPage<Room> toDomain(Page<RoomEntity> page)` zwraca treść, `new PageSpec(page.getNumber(), page.getSize())`
  i `page.getTotalPages()`.

### Krok 7 – Adapter (`JpaRoomRepositoryAdapter`)
Klasa z adnotacjami `@Primary`, `@Transactional(propagation = Propagation.MANDATORY)` i `@Component`, implementująca
`RoomRepository`. `JpaRoomRepository` i mapper wstrzykiwane przez konstruktor.

* `save(Room room)`:
  ```java
  var roomEntity = repository.findById(room.getId().value())
          .orElseGet(RoomEntity::new);
  mapper.update(roomEntity, room);
  var persistedEntity = repository.save(roomEntity);
  return mapper.toDomain(persistedEntity);
  ```
  Dlaczego nie po prostu `repository.save(mapper.toEntity(room))`, jak w przykładzie z płatnościami?
  * Świeżo utworzona encja ma `version == null`, więc Spring Data uzna ją za nową i wywoła `persist`. Dla pokoju,
    który już istnieje, skończy się to błędem.
  * Kontrola wersji ma sens tylko wtedy, gdy porównujemy z wersją wczytaną **na początku** transakcji.
  * W `AddReservationUseCase` pokój został już wczytany przez `findByNumber` w tej samej transakcji, więc `findById`
    zwraca obiekt z kontekstu utrwalania bez kolejnego zapytania. Dla nowego pokoju wykona się jeden `select`, który
    niczego nie znajdzie.
* `findAll(PageSpec pageSpec)` wywołuje `repository.findAll(mapper.toEntity(pageSpec))` i mapuje wynik.
* `findByNumber(RoomNumber roomNumber)` wywołuje `repository.findByNumber(roomNumber.value()).map(mapper::toDomain)`.
* Mapowanie na domenę odbywa się wewnątrz adaptera, a więc wewnątrz transakcji, dzięki czemu leniwe kolekcje można
  jeszcze wczytać. Poza adapter wychodzą wyłącznie obiekty domenowe.
* `HashMapRoomRepository` zostaje, tak jak `InMemoryPaymentRepository` w przykładzie. Oba adaptery są beanami typu
  `RoomRepository`, a `@Primary` wskazuje, który wstrzyknąć.

### Krok 8 – Transakcje w przypadkach użycia
* `AddRoomUseCase` i `AddReservationUseCase` dostają `@Transactional` na klasie.
* `GetRoomUseCase` i `GetRoomsUseCase` dostają `@Transactional(readOnly = true)`.
* W `AddReservationUseCase` odczyt pokoju, sprawdzenie reguł, dodanie rezerwacji i zapis dzieją się w jednej
  transakcji. Wyjątki domenowe (`RoomNotAvailableException`, `RoomCapacityExceededException`, …) dziedziczą po
  `RuntimeException`, więc wycofują transakcję.
* Obsługa transakcji ma najniższy priorytet (`Ordered.LOWEST_PRECEDENCE`), więc `AuditAspect` z `@Order(1)` jest
  warstwą zewnętrzną. Audyt widzi zatem również błędy zgłoszone dopiero przy zatwierdzaniu (np. konflikt wersji).

**Sprawdź:**
* scenariusz w `Application` przebiega jak w poprzednim etapie, a na końcu jest `Audit log contains 7 entries`
* lista pokoi jest posortowana po numerze, a kwoty mają dwa miejsca po przecinku (`300.00`), bo kolumny mają typ
  `numeric(38,2)`. W wyniku `ADD_ROOM` kwota to jeszcze `300.0`, bo ta encja nie była czytana z bazy.
* w bazie są tylko dwie rezerwacje (odrzucone zostały wycofane), a pokój 101 ma wersję 2:
  ```
  docker compose exec postgres psql -U admin -d hotel -c 'select number, type, version, revenue_amount from rooms order by number'

   number |  type  | version | revenue_amount
  --------+--------+---------+----------------
   101    | DOUBLE |       2 |        1500.00
   102    | SINGLE |       0 |           0.00
   900    | SUITE  |       0 |           0.00
  ```
* usuń na chwilę `@Transactional` z `GetRoomUseCase`. Wywołanie skończy się wyjątkiem
  `IllegalTransactionStateException: No existing transaction found for transaction marked with propagation 'mandatory'`.

Oczekiwany wynik (fragment):
```
INFO: HHH000001: Hibernate ORM core version 7.4.17.Final
...
INFO: AUDIT ADD_ROOM SUCCESS args=[DOUBLE, Money[amount=300.0, currency=PLN]] result=Room{id=..., number=101, type=DOUBLE, pricePerNight=Money[amount=300.0, currency=PLN], revenue=Money[amount=0, currency=PLN]}
...
INFO: AUDIT ADD_RESERVATION FAILURE args=[RoomNumber[value=101], StayPeriod[...], 2] exception=RoomNotAvailableException
INFO: Room 101 is not available in the requested period
INFO: AUDIT ADD_RESERVATION FAILURE args=[RoomNumber[value=101], StayPeriod[...], 2] exception=StayPolicyViolationException
INFO: Stay in room 101 exceeds 14 night(s)
INFO: Room{id=..., number=101, type=DOUBLE, pricePerNight=Money[amount=300.00, currency=PLN], revenue=Money[amount=1500.00, currency=PLN]}
INFO: Room{id=..., number=102, type=SINGLE, pricePerNight=Money[amount=200.00, currency=PLN], revenue=Money[amount=0, currency=PLN]}
INFO: Room{id=..., number=900, type=SUITE, pricePerNight=Money[amount=800.00, currency=PLN], revenue=Money[amount=0, currency=PLN]}
INFO: Limit of 3 call(s) per 1 s exceeded for public pl.training.common.ResultPage pl.training.hotel.application.GetRoomsUseCase.handle(pl.training.common.PageSpec)
INFO: Reservation{id=..., timestamp=...Z, checkIn=..., checkOut=..., guests=2, value=Money[amount=900.00, currency=PLN]}
INFO: Reservation{id=..., timestamp=...Z, checkIn=..., checkOut=..., guests=1, value=Money[amount=600.00, currency=PLN]}
INFO: Audit log contains 7 entries
```

---

## Do sprawdzenia
* Dodaj do mapy właściwości `hibernate.show_sql` i `hibernate.format_sql` ustawione na `true`. Ile zapytań wykonuje
  `GetRoomsUseCase` dla trzech pokoi? Skąd problem N+1 i jak go ograniczyć (`hibernate.default_batch_fetch_size`,
  `join fetch`, `@EntityGraph`)? Dlaczego `@EntityGraph` na kolekcji razem ze stronicowaniem to zły pomysł?
* Co się zmieni, gdy z `findByNumber` usuniesz `@EntityGraph`? Czy aplikacja nadal działa? Ile zapytań wykonuje
  teraz dodanie rezerwacji?
* Usuń `@OptimisticLock(excluded = false)` i dodaj rezerwację do pokoju w cenie 0 PLN. Jak zmienia się kolumna
  `version`? A przy zwykłej cenie? Dlaczego?
* W `save` zamiast `findById(...).orElseGet(RoomEntity::new)` użyj zawsze `new RoomEntity()`. Dla którego przypadku
  użycia to zadziała, a dla którego nie?
* Zmień `drop-and-create` na `update` i uruchom aplikację dwa razy. Co się stanie przy drugim uruchomieniu i dlaczego?
* Pobierz w `Application` bean `RoomRepository` i wywołaj `findByNumber(...)` bezpośrednio. Co się stanie? Dlaczego
  takie zachowanie jest pożądane?
* Znacznik czasu rezerwacji odczytany z bazy ma strefę `Z` (UTC), choć zapisano go w strefie lokalnej. Dlaczego?
  Jak zachować oryginalną strefę, gdyby była potrzebna?
* Dlaczego `MoneyEmbeddable` może być rekordem, a `RoomEntity` nie?
* W przypadku użycia z `readOnly = true` zmień stan pokoju i wywołaj `save`. Co trafi do bazy?

## Zadania dodatkowe (opcjonalne)
1. **Wolne pokoje** – w `JpaRoomRepository` metoda `findAvailable(RoomType type, LocalDate checkIn, LocalDate checkOut)`
   z zapytaniem JPQL z `not exists`. Rezerwacja koliduje, gdy `reservation.checkIn < :checkOut and :checkIn < reservation.checkOut`
   (ten sam warunek co w `StayPeriod.overlaps`). Pamiętaj o `@Param`. Udostępnij ją przez nową metodę portu i nowy
   przypadek użycia.
2. **Zapytania pochodne** – `findByType(RoomType type, Pageable pageable)` i `countByType(RoomType type)`.
3. **Raport obłożenia** – rekord `RoomOccupancy(String number, long reservations, long guests)` i zapytanie JPQL
   z wyrażeniem konstruktorowym (`select new ...`), `left join` i `group by`.
4. **Zapytanie natywne** – suma przychodu we wskazanej walucie na podstawie kolumny `revenue_amount` (`nativeQuery = true`).
5. **Audyt Spring Data** – pola `@CreatedDate` i `@LastModifiedDate` w `RoomEntity`,
   `@EntityListeners(AuditingEntityListener.class)` na encji i `@EnableJpaAuditing` w `PersistenceConfiguration`.
6. **Konflikt wersji** – w dwóch wątkach wczytaj ten sam pokój i dodaj rezerwacje w tym samym terminie. Jedna
   z transakcji powinna zakończyć się wyjątkiem `ObjectOptimisticLockingFailureException`. Dodaj ponawianie
   (`@Retry` z poprzedniego etapu). Jaki priorytet musi mieć aspekt ponawiania względem obsługi transakcji, żeby
   każda próba działała w nowej transakcji?

## Uruchomienie
```
docker compose up -d
mvn compile exec:java -Dexec.mainClass=pl.training.Application
```
albo metoda `Application.main` uruchomiona z IDE (baza musi działać).
* Podgląd bazy: `docker compose exec postgres psql -U admin -d hotel`.
* Port 5432 musi być wolny. Jeśli działa na nim inny PostgreSQL, zatrzymaj go albo zmień port w `docker-compose.yml`
  i w `database.url`.
* Ostrzeżenie `SLF4J(W): No SLF4J providers were found` pochodzi z HikariCP, który loguje przez SLF4J, a w projekcie
  nie ma implementacji SLF4J. Można je zignorować albo dodać zależność `org.slf4j:slf4j-jdk14`, żeby logi Hikari
  trafiały do `java.util.logging`.
