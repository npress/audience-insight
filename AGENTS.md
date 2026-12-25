# AGENTS.md

Repository memory for future agent sessions.

## Stack (do not change casually)

- Java **25**, Spring Boot **4.2.1**, Spring AI **2.1.1** (BOM), Maven.
- Portable JPA/Hibernate persistence; MySQL 9.7.4.1 is the bundled Docker runtime and the Testcontainers
  integration database. No H2 dependency. Spring MVC; `spring-ai-starter-model-openai`.
- Package root: `com.example.videofeedback`.

## Commands

```bash
mvn test        # 54 tests: 49 Mockito unit tests + 5 MySQL Testcontainers tests
mvn verify      # tests + package
docker compose up -d --build   # app + MySQL, app on :8080
docker compose up -d mysql     # database only, for mvn spring-boot:run
APP_DEMO_SEED=true mvn spring-boot:run
```

Run Maven **online the first time** in a fresh sandbox: the surefire 3.6.1 dependencies may not be in
`~/.m2` and `-o` fails the test phase.

## Layout

- `domain/` — entities and enums (`Video`, `VideoSegment`, `Channel`, `SocialComment`,
  `ChangeLogEntry`, `VideoVersion`, `ChannelOAuthConnection`, `AppSetting`). `VideoSegment.narration`
  is the **published** script; only `PublishService` mutates it.
- `repository/` — Spring Data JPA repositories.
- `ai/` — `ReviewAiService`, Spring AI implementation, heuristic implementation, `PromptLibrary`;
  prompts in `src/main/resources/prompts/*.st`.
- `service/` — the loop: `CommentPollingService` → `CommentIngestionService` →
  `CommentAnalysisService` → `PublishService`; scheduling in `IntervalJobManager` /
  `DynamicIntervalJob`; `SettingsService` for runtime cadence.
- `adapter/` — `VideoPublisher` implementations (`LocalVideoPublisher`, `YouTubeVideoPublisher`
  in `adapter/youtube/`, plus `RoutingVideoPublisher`) and `CommentSource` extension points.
- `oauth/` — per-channel OAuth connection flow, `OAuthProvider` extension point, AES-GCM token
  cipher, and the YouTube/Google implementation in `oauth/youtube/`.
- `web/` — REST controllers, DTOs, `RestExceptionHandler`.
- `demo/` — seeded demo data and demo comment source (`app.demo.seed=true`).

## Invariants

- Comment de-dup: unique `(platform, comment_id)`; ingestion returns `ALREADY_KNOWN` on repeats.
- Change de-dup: SHA-256 fingerprint in `ChangeFingerprint`, checked via
  `ChangeLogRepository.findKnownByHash` against `ChangeStatus.DEDUP_BLOCKING`.
- Accuracy is judged against the last published `VideoContext` only. Staged changes are not applied
  until the publish window.
- Publish groups all staged changes into one new version; a stale entry (previous narration no longer
  matches) is rejected and its comment reopened.
- Publishing failure rolls back the transaction; staged entries survive for the next window.
- Text is fixed before the platform call: `PublishService` applies staged changes to `VideoSegment`
  and passes the corrected snapshot to `VideoPublisher`. Never publish the old narration.
- No staged change newer than `Video.lastPublishedAt` → no new version and no platform call. Manual
  publish obeys this too.
- Cadence resolution: channel override (`channel.publish_interval_seconds`) else global
  `app_setting` key `publish.interval`. The scheduler tick is the minimum active cadence.
- Channel creation returns a `notice` explaining the default cadence and the two endpoints for
  changing it. Do not remove that onboarding text.
- OAuth is per channel: `channel_oauth_connection` is unique on `(channel_id, provider)` and stores
  only an AES-GCM encrypted refresh token. Never add access tokens, passwords, or plaintext refresh
  tokens to the schema. `PublishRequest.channelId` selects the grant; YouTube publishing must fail
  clearly when that channel has no connection.
- The OAuth encryption key comes from `APP_OAUTH_ENCRYPTION_KEY` (base64 32 bytes). Never log or
  return refresh/access tokens; status endpoints expose only connection metadata.
- The HTTP API is guarded by Spring Security (`SecurityConfiguration`, stateless HTTP Basic). Only
  the OAuth callback and actuator health are public. `APP_SECURITY_PASSWORD` is required in
  production; an empty password leaves Spring Boot's generated user in effect.
- Queue envelopes and publish requests carry `AccountKey(platform, channelId)`, never a token.
  AI prompts/contexts also carry no account key or token. Resolve tokens only inside the publisher
  through `ChannelOAuthService` when the action executes.

## Database

- The JPA mapping is ordinary JPA. `docs/schema.sql` is the MySQL 9.7 DDL used by the Docker runtime and
  Testcontainers (including `channel.publish_interval_seconds` and `mediumtext` narration columns).
  Update it when entities change.
- `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` select the database; `DB_DDL_AUTO` defaults to `update`,
  use `validate` in production.
- Unit tests mock all repositories and `PlatformTransactionManager` through Mockito; they never open a
  database connection and must stay runnable without MySQL.
- The only database-backed test is
  `src/test/java/com/example/videofeedback/integration/MySqlIntegrationTest.java`. It starts
  `mysql:9.7.4.1` with Testcontainers and injects the JDBC URL through `@DynamicPropertySource`.
  `@Testcontainers(disabledWithoutDocker = true)` keeps the suite green when Docker is absent.
- Do not reintroduce a shared in-memory database for unit tests. Add focused `@ExtendWith(
  MockitoExtension.class)` tests instead; use the Testcontainers class for schema/JPA coverage.

## Testing conventions

- JUnit 6 (`org.junit.jupiter.api`) and Mockito. Use `@ExtendWith(MockitoExtension.class)` for unit
  tests; `@MockitoSettings(strictness = Strictness.LENIENT)` is acceptable where a shared fixture
  stubs repositories used by only some tests.
- Mock repositories, not domain objects. Build real entities (`Video`, `Channel`, `VideoSegment`,
  `ChangeLogEntry`) so the tests exercise production logic.
- Verify the publish order explicitly: `PublishServiceTest` captures `PublishRequest` and asserts the
  corrected narration reached the publisher before any version was saved.
- The integration class uses `@SpringBootTest(webEnvironment = RANDOM_PORT)`,
  `@LocalServerPort`, JDK `HttpClient`, and `tools.jackson.databind.json.JsonMapper`.
- Docker is required for `MySqlIntegrationTest`; if unavailable it is skipped rather than failed.

## Environment gotchas

- Spring Boot 4 defaults to **Jackson 3** (`tools.jackson.*`). `com.fasterxml` Jackson 2 is only a
  transitive dependency; do not autowire `com.fasterxml.jackson.databind.ObjectMapper` in tests.
- `spring-boot-starter-test:4.2.1` here does **not** provide `AutoConfigureMockMvc` or
  `TestRestTemplate`; use `@SpringBootTest(webEnvironment = RANDOM_PORT)` +
  `@LocalServerPort` (`org.springframework.boot.test.web.server`) + JDK `HttpClient` +
  `tools.jackson.databind.json.JsonMapper`.
- The integration context gets its datasource from the Testcontainers `MySQLContainer`; do not add a
  hardcoded `spring.datasource.url` there. Keep `@DynamicPropertySource` in sync with the container.
- Job beans start on `ApplicationReadyEvent`; disable them in tests with
  `app.analysis.enabled=false` / `app.publish.enabled=false`.
- Docker deployment is `Dockerfile` + `compose.yaml`: multi-stage Maven build on
  `maven:3.9-eclipse-temurin-25`, runtime on `eclipse-temurin:25-jre`, non-root user, health check on
  `/actuator/health`. The `app` service waits for the MySQL health check.
- Testcontainers and the Docker image both need a working Docker daemon. If the socket is not
  accessible to the current user, fix permissions before running `MySqlIntegrationTest`.
