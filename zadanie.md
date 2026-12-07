## Część 1 – AOP w Springu w pigułce

### Po co AOP?
Niektóre zadania dotyczą wielu klas naraz: audyt, logowanie, sprawdzanie reguł, ograniczanie liczby wywołań,
transakcje, bezpieczeństwo. Nazywamy je **zagadnieniami przekrojowymi** (*cross-cutting concerns*).
* Gdy wpiszesz je do każdego przypadku użycia, logika biznesowa miesza się z techniczną, a ten sam kod się powtarza.
* Ręczne proxy, takie jak `AddReservationAuditProxy`, oddziela te zagadnienia, ale dla każdej klasy trzeba napisać
  osobną podklasę, a w konfiguracji pamiętać, żeby zarejestrować proxy zamiast oryginału.
* AOP pozwala opisać takie zachowanie **raz**, w jednym miejscu (aspekcie), i deklaratywnie wskazać, gdzie ma
  działać (np. „wszystkie metody oznaczone `@Audited`”).

### Pojęcia
| Pojęcie | Znaczenie | Przykład z tego zadania |
|---|---|---|
| **Aspekt** (*aspect*) | klasa z adnotacją `@Aspect`, grupująca porady i punkty przecięcia | `AuditAspect` |
| **Punkt złączenia** (*join point*) | miejsce w działaniu programu, w które można się wpiąć; w Spring AOP to **zawsze wykonanie metody beana** | wykonanie `AddReservationUseCase.handle(...)` |
| **Punkt przecięcia** (*pointcut*) | wyrażenie wybierające punkty złączenia | `@annotation(audited)` |
| **Porada** (*advice*) | kod aspektu razem z momentem wykonania (przed, po, wokół metody) | metoda z `@AfterReturning` |
| **Cel** (*target*) | oryginalny obiekt, którego metoda jest wywoływana | instancja `AddReservationUseCase` |
| **Proxy** | obiekt pośredniczący, który Spring umieszcza w kontenerze zamiast celu | `AddReservationUseCase$$SpringCGLIB$$0` |

### Jak to działa w Springu
* `@EnableAspectJAutoProxy` rejestruje w kontenerze specjalny `BeanPostProcessor`. Po utworzeniu każdego beana
  sprawdza on, czy któryś punkt przecięcia pasuje do metod tego beana. Jeśli tak, w kontenerze ląduje **proxy**,
  a nie sam obiekt. Każdy, kto wstrzyknie ten bean albo pobierze go przez `getBean`, dostaje proxy.
* Wywołanie metody na proxy przechodzi przez łańcuch porad i dopiero na końcu trafia do celu:
  ```
  Application ──► proxy ──► AuditAspect ──► StayPolicyAspect ──► AddReservationUseCase.handle(...)
  ```
* Spring tworzy jeden z dwóch rodzajów proxy:
  * **proxy JDK** – gdy klasa implementuje interfejsy; proxy implementuje te same interfejsy
  * **proxy CGLIB** – generowana w locie **podklasa** celu. Nasze przypadki użycia nie implementują interfejsów,
    więc dostaną proxy CGLIB. Konsekwencje: klasa `final` nie może zostać opakowana, a metody `final` i `private`
    nie zostaną przechwycone.
* Przechwytywane są tylko wywołania, które **przechodzą przez proxy**, czyli wywołania z zewnątrz beana.
  Wywołanie `this.innaMetoda()` wewnątrz klasy omija proxy, więc aspekt nie zadziała (*self-invocation*).
* Spring AOP używa **adnotacji i języka wyrażeń AspectJ** (stąd potrzebna biblioteka `aspectjweaver`), ale nie
  używa kompilatora AspectJ. Kod aspektu nie jest wplatany w bajtkod klas, cały mechanizm działa przez proxy
  w czasie działania programu.

### Rodzaje porad
| Adnotacja | Kiedy się wykonuje | Co może zrobić |
|---|---|---|
| `@Before` | przed metodą | sprawdzić argumenty; zablokować wywołanie może tylko rzucając wyjątek |
| `@AfterReturning` | po poprawnym zakończeniu metody | odczytać zwrócony wynik (`returning`) |
| `@AfterThrowing` | gdy metoda rzuci wyjątek | odczytać wyjątek (`throwing`); nie może go „połknąć”, wyjątek leci dalej |
| `@After` | zawsze po metodzie (jak `finally`) | sprzątanie, logowanie zakończenia |
| `@Around` | **zamiast** metody; sama decyduje, czy i kiedy wywołać `proceed()` | wszystko: nie wywołać metody, zmienić argumenty lub wynik, przechwycić wyjątek, wywołać metodę kilka razy |

### Wyrażenia punktów przecięcia używane w zadaniu
* `execution(public * pl.training.hotel.application..*(..))` – wykonanie metody, opisane wzorcem sygnatury:
  * `public` – modyfikator dostępu (można go pominąć)
  * `*` – dowolny typ zwracany
  * `pl.training.hotel.application..*` – dowolna metoda dowolnej klasy z pakietu `application`
    **i jego podpakietów** (`..` w nazwie pakietu oznacza „i wszystkie podpakiety”)
  * `(..)` – dowolne argumenty; dla porównania: `()` to brak argumentów, `(*)` jeden dowolny argument,
    `(.., int)` ostatni argument typu `int`
* `execution(* pl.training.hotel.application.AddReservationUseCase.handle(..))` – metoda `handle` konkretnej klasy.
* `@annotation(...)` – metody oznaczone daną adnotacją. Są dwie formy:
  * `@annotation(pl.training.common.audit.Audited)` – pełna nazwa typu, tylko dopasowanie
  * `@annotation(audited)` – nazwa parametru porady: dopasowanie **i przekazanie** instancji adnotacji
    do porady; typ adnotacji Spring bierze z typu parametru `audited`
* `args(roomNumber, stayPeriod, guests)` – dopasowuje metody, których argumenty mają typy parametrów porady,
  i przekazuje wartości tych argumentów do porady.
* Wyrażenia łączy się operatorami `&&`, `||`, `!`.
* **Nazwany punkt przecięcia** to metoda z adnotacją `@Pointcut` i pustym ciałem. Do wyrażenia odwołujesz się
  przez nazwę metody, np. `applicationLayer() && @annotation(audited)`. Dzięki temu wyrażenie definiujesz raz
  i używasz go w wielu poradach.

### Parametry porad (wiązanie)
* Pierwszym parametrem porady może być `JoinPoint` (w `@Around` obowiązkowo `ProceedingJoinPoint`). Daje dostęp
  do argumentów (`getArgs()`), sygnatury metody (`getSignature()`) i celu (`getTarget()`).
* Pozostałe parametry są dopasowywane **po nazwach** użytych w wyrażeniu oraz w atrybutach `returning` i `throwing`.
* Typ parametru też filtruje. Jeśli parametr `throwing` ma typ `RuntimeException`, porada wykona się tylko dla
  wyjątków tego typu. Parametr `returning` typu `Object` pasuje do każdego wyniku.
* Żeby dopasować parametry po nazwach, Spring musi znać nazwy parametrów metody porady. Zna je, gdy kod jest
  skompilowany z flagą `-parameters` (Spring Boot ustawia ją automatycznie) albo gdy podasz je jawnie w atrybucie
  `argNames`. **Ten projekt nie używa `-parameters`.** Proste przypadki (jedna adnotacja, jeden wynik lub wyjątek)
  Spring rozstrzygnie sam po typach. W niejednoznacznych przypadkach zgłosi błąd przy starcie kontenera.

### Kolejność aspektów
* Gdy na jedną metodę działa kilka aspektów, kolejność określa `@Order` na **klasie aspektu** (albo implementacja
  interfejsu `Ordered`). Aspekt bez kolejności ma najniższy priorytet.
* Mniejsza wartość oznacza wyższy priorytet, czyli **zewnętrzną warstwę**: jego porady „przed” wykonują się
  pierwsze, a porady „po” ostatnie. Aspekty układają się jak warstwy cebuli wokół metody.

---

## Część 2 – Zadanie
Po każdym kroku uruchom aplikację i sprawdź efekt opisany w punkcie **Sprawdź**.

### Krok 1 – Włączenie AOP
* W `pom.xml` dodaj zależność `org.springframework:spring-aspects` w tej samej wersji co `spring-context` (7.1.0).
  Dociąga ona `aspectjweaver` z adnotacjami `@Aspect`, `@Before` itd. oraz parserem wyrażeń. Sam moduł `spring-aop`
  przychodzi już razem ze `spring-context`.
* Na klasie `HotelConfiguration` dodaj `@EnableAspectJAutoProxy`. Bez Spring Boota nikt nie włączy
  automatycznego tworzenia proxy za ciebie.

**Sprawdź:** aplikacja działa dokładnie tak jak wcześniej. Nie ma jeszcze żadnego aspektu, więc żaden bean nie dostał proxy.

### Krok 2 – Usunięcie ręcznego proxy
* Usuń klasę `AddReservationAuditProxy`.
* W `HotelConfiguration.addReservationUseCase(...)` zwracaj zwykłe `new AddReservationUseCase(...)`
  z tymi samymi trzema zależnościami.

**Sprawdź:** z logu zniknęły linie `AUDIT ...`. Za chwilę wrócą, tym razem z aspektu.

### Krok 3 – Audyt (pakiet `pl.training.common.audit`)
Cel: każde wywołanie metody oznaczonej `@Audited` z warstwy `application` zostawia wpis w dzienniku audytu,
zarówno po sukcesie, jak i po wyjątku.

* `@Audited` – własna adnotacja na metody z atrybutem `String value()` (nazwa akcji, np. `@Audited("ADD_ROOM")`):
  * `@Target(ElementType.METHOD)` – można ją stawiać tylko na metodach
  * `@Retention(RetentionPolicy.RUNTIME)` – **konieczne**, bo inaczej adnotacja nie będzie widoczna w czasie
    działania programu i aspekt jej nie znajdzie
* `AuditEntry` – rekord `(Instant timestamp, String action, Outcome outcome, String details)` z zagnieżdżonym
  enumem `Outcome { SUCCESS, FAILURE }`.
* `AuditLog` – bean (`@Component`) przechowujący wpisy na liście:
  * `add(AuditEntry)` dodaje wpis i loguje go przez `java.util.logging.Logger`, podobnie jak robiło to usunięte proxy,
    np. `AUDIT ADD_RESERVATION SUCCESS args=[...] result=...`
  * `getEntries()` zwraca kopię listy, żeby nikt z zewnątrz nie zmodyfikował dziennika
  * obie metody mają być `synchronized`, tak jak w `HashMapRoomRepository`
* `AuditAspect` – klasa z `@Aspect` i `@Component` oraz `@Order(1)`, `AuditLog` wstrzyknięty przez konstruktor:
  * nazwany punkt przecięcia `applicationLayer()` z wyrażeniem `execution(public * pl.training.hotel.application..*(..))`
  * porada `@AfterReturning(value = "applicationLayer() && @annotation(audited)", returning = "result")`
    z parametrami `(JoinPoint joinPoint, Audited audited, Object result)`. Zapisuje wpis `SUCCESS` z akcją
    `audited.value()` i szczegółami `args=<argumenty> result=<wynik>`
    (argumenty: `Arrays.toString(joinPoint.getArgs())`).
  * porada `@AfterThrowing(value = "applicationLayer() && @annotation(audited)", throwing = "exception")`
    z parametrami `(JoinPoint joinPoint, Audited audited, RuntimeException exception)`. Zapisuje wpis `FAILURE`
    ze szczegółami `args=<argumenty> exception=<prosta nazwa klasy wyjątku>`. Porada nie łapie wyjątku,
    on nadal trafia do wywołującego.
* Oznacz metody adnotacjami:
  * `AddRoomUseCase.handle` – `@Audited("ADD_ROOM")`
  * `AddReservationUseCase.handle` – `@Audited("ADD_RESERVATION")`
* `AuditLog` i `AuditAspect` znajdzie istniejący `@ComponentScan`. Samo `@Aspect` **nie** czyni klasy beanem:
  bez `@Component` (albo metody `@Bean`) Spring nie wie o aspekcie i nic się nie dzieje.

**Sprawdź:**
* każde dodanie pokoju i każda rezerwacja daje linię `AUDIT ... SUCCESS`, a rezerwacja kolidująca linię
  `AUDIT ADD_RESERVATION FAILURE ... exception=RoomNotAvailableException`
* w `Application` zaloguj tymczasowo `addReservationUseCase.getClass()` – zobaczysz klasę proxy CGLIB,
  a nie `AddReservationUseCase`

### Krok 4 – Polityka długości pobytu (pakiet `pl.training.hotel.adapters`)
Cel: hotel nie przyjmuje rezerwacji dłuższych niż 14 nocy. Reguła jest konfigurowalna i sprawdzana przez aspekt,
zanim przypadek użycia w ogóle się wykona. Przy okazji ćwiczysz drugi sposób rejestracji aspektu: zwykłą metodą
`@Bean` zamiast skanowania.

* Utwórz plik `src/main/resources/application.properties`:
  ```properties
  hotel.stay-policy.max-nights=14
  ```
  i podłącz go do kontenera adnotacją `@PropertySource("classpath:application.properties")` na `HotelConfiguration`.
* `StayPolicyProperties` – zwykły rekord `(int maxNights)`, bez adnotacji Springa (`@ConfigurationProperties` jest
  dostępne tylko w Spring Boocie). Zarejestruj go w `HotelConfiguration` metodą `@Bean`, która przyjmuje wartość
  przez parametr `@Value("${hotel.stay-policy.max-nights}") int maxNights`.
* `StayPolicyViolationException` – `RuntimeException` z konstruktorem przyjmującym komunikat.
* `StayPolicyAspect` – klasa z samym `@Aspect`, **bez** `@Component`, z `StayPolicyProperties` przekazywanym
  w konstruktorze. Zarejestruj ją metodą `@Bean` w `HotelConfiguration`; dla Springa to zwykły bean, który
  akurat jest aspektem.
  * porada `@Before` na metodzie `AddReservationUseCase.handle` z wiązaniem argumentów:
    ```java
    @Before(value = "execution(* pl.training.hotel.application.AddReservationUseCase.handle(..)) && args(roomNumber, stayPeriod, guests)",
            argNames = "roomNumber,stayPeriod,guests")
    public void checkStayLength(RoomNumber roomNumber, StayPeriod stayPeriod, int guests)
    ```
  * jeśli `stayPeriod.nights()` przekracza `maxNights`, rzuć `StayPolicyViolationException` z komunikatem
    w rodzaju `Stay in room 101 exceeds 14 night(s)`. Wyjątek z `@Before` sprawia, że metoda celu w ogóle się nie wykona.
  * `argNames` jest tu **wymagane**. Bez `-parameters` Spring nie zna nazw trzech parametrów, a jeden z nich jest
    typu prostego (`int`), więc nie potrafi ich jednoznacznie dopasować. Bez `argNames` kontener nie wystartuje
    z błędem `AmbiguousBindingException: Found 3 candidate variable names but only one candidate binding slot when
    matching primitive args`. Możesz to sprawdzić, na chwilę usuwając `argNames`.
* W `Application`, po rezerwacji kolidującej, dodaj rezerwację tego samego pokoju na 30 nocy
  (np. od `today.plusDays(10)` do `today.plusDays(40)`), złap `StayPolicyViolationException` i zaloguj jego komunikat.

**Sprawdź:** w logu jest komunikat o przekroczeniu 14 nocy oraz wpis `AUDIT ADD_RESERVATION FAILURE ...
exception=StayPolicyViolationException`. Audyt widzi ten wyjątek, bo `AuditAspect` (`@Order(1)`) jest zewnętrzną
warstwą, a `StayPolicyAspect` (bez `@Order`) wewnętrzną.

### Krok 5 – Ograniczanie liczby wywołań (pakiet `pl.training.common.aop`)
Cel: metoda oznaczona `@Throttled(permits = N, periodInSeconds = T)` może zostać wywołana najwyżej N razy
w dowolnym okresie T sekund. Kolejne wywołanie kończy się wyjątkiem. To przykład porady `@Around`,
która sama decyduje, czy wywołać metodę.

* `@Throttled` – adnotacja na metody (`RUNTIME`) z atrybutami `int permits()` i `int periodInSeconds() default 1`.
* `ThrottlingException` – `RuntimeException` z konstruktorem przyjmującym komunikat.
* `ThrottlingAspect` – `@Aspect` i `@Component`:
  * porada `@Around("@annotation(throttled)")` o sygnaturze
    `Object throttle(ProceedingJoinPoint joinPoint, Throttled throttled) throws Throwable`.
    `throws Throwable` jest potrzebne, bo `proceed()` może przepuścić dowolny wyjątek metody celu.
  * **przesuwne okno czasowe**, liczone osobno dla każdej metody: zapamiętuj momenty ostatnich wywołań
    w `Map<String, Deque<Instant>>` (`ConcurrentHashMap`). Kluczem jest `joinPoint.getSignature().toLongString()`,
    a kolejkę dla nowej metody utwórz przez `computeIfAbsent`.
  * przy każdym wywołaniu, w bloku `synchronized` na kolejce danej metody (`ArrayDeque` nie jest bezpieczna wątkowo):
    1. usuń z początku kolejki momenty starsze niż `teraz - periodInSeconds`, bo już wypadły z okna
    2. jeśli w kolejce zostało `permits` lub więcej wpisów, rzuć `ThrottlingException`
       (np. `Limit of 3 call(s) per 1 s exceeded for <sygnatura metody>`)
    3. w przeciwnym razie dopisz bieżący moment na koniec kolejki
  * na koniec wywołaj `joinPoint.proceed()` i **zwróć jego wynik**. Jeśli zapomnisz o `return`, metoda celu się
    wykona, ale wywołujący dostanie `null`.
* Oznacz `GetRoomsUseCase.handle` adnotacją `@Throttled(permits = 3, periodInSeconds = 1)`.
* W `Application`, po wypisaniu listy pokoi, wywołaj `getRoomsUseCase.handle(new PageSpec(0, 10))` jeszcze 3 razy
  w pętli, w `try`/`catch (ThrottlingException)`, i zaloguj komunikat wyjątku.

**Sprawdź:** czwarte wywołanie w ciągu sekundy kończy się komunikatem o przekroczeniu limitu.
Jeśli między wywołaniami dodasz `Thread.sleep(1100)`, limit nie zostanie przekroczony.

### Krok 6 – Podsumowanie scenariusza
Na końcu `Application.main` pobierz z kontenera `AuditLog` i zaloguj liczbę wpisów: `Audit log contains %d entries`.

Oczekiwany wynik (fragment):
```
INFO: AUDIT ADD_ROOM SUCCESS args=[DOUBLE, Money[amount=300.0, currency=PLN]] result=Room{...}
...
INFO: AUDIT ADD_RESERVATION FAILURE args=[RoomNumber[value=101], StayPeriod[...], 2] exception=RoomNotAvailableException
INFO: Room 101 is not available in the requested period
INFO: AUDIT ADD_RESERVATION FAILURE args=[RoomNumber[value=101], StayPeriod[...], 2] exception=StayPolicyViolationException
INFO: Stay in room 101 exceeds 14 night(s)
...
INFO: Limit of 3 call(s) per 1 s exceeded for public pl.training.common.ResultPage pl.training.hotel.application.GetRoomsUseCase.handle(pl.training.common.PageSpec)
...
INFO: Audit log contains 7 entries
```
Wpisy audytu: 3 × `ADD_ROOM SUCCESS`, 2 × `ADD_RESERVATION SUCCESS`, 2 × `ADD_RESERVATION FAILURE`.

---

## Do sprawdzenia
* Co wypisze `container.getBean(AddReservationUseCase.class).getClass()`? Skąd ta nazwa klasy?
* Co się stanie, gdy zamiast usunąć `AddReservationAuditProxy` zostawisz ją jako implementację beana
  `addReservationUseCase`? (Wskazówka: spójrz na modyfikatory tej klasy.)
* Nadaj `StayPolicyAspect` wyższy priorytet niż `AuditAspect`. Czy zbyt długi pobyt nadal trafia do audytu? Dlaczego?
  Czy wystarczy postawić `@Order` na metodzie `@Bean`, która rejestruje aspekt?
* Dlaczego `AuditAspect` działa bez `argNames`, a `StayPolicyAspect` nie? Co zmieni dodanie flagi `-parameters`
  do `maven-compiler-plugin`?
* Zmień typ parametru `exception` w `AuditAspect` na `IllegalArgumentException`. Które błędy przestaną trafiać do audytu?
* Dodaj do `GetRoomsUseCase` metodę, która trzy razy woła `this.handle(...)`. Czy throttling zadziała? Dlaczego?
* Czym różni się `@AfterThrowing` od `@Around` z blokiem `try`/`catch`? Którą poradą dałoby się zamienić wyjątek
  na wartość domyślną?

## Zadania dodatkowe (opcjonalne)
1. **Pomiar czasu (`@Around`)** – aspekt logujący czas wykonania każdej publicznej metody warstwy `application`.
   Wspólny punkt przecięcia przenieś do klasy `pl.training.common.aop.Pointcuts` (publiczne metody `@Pointcut`)
   i odwołuj się do niego pełną nazwą, np. `pl.training.common.aop.Pointcuts.applicationLayer()`.
2. **Ponawianie (`@Around`)** – adnotacja `@Retry(attempts = 3)` i aspekt, który przy wyjątku wywołuje
   `proceed()` ponownie, aż do wyczerpania prób. Zastanów się, przy których wyjątkach ponawianie ma sens.
3. **`@After`** – porada logująca zakończenie każdej metody oznaczonej `@Audited` niezależnie od wyniku.
   Sprawdź, w jakiej kolejności względem `@AfterReturning` i `@AfterThrowing` się wykonuje.

## Uruchomienie
```
mvn compile exec:java -Dexec.mainClass=pl.training.Application
```
albo metoda `Application.main` uruchomiona z IDE.
