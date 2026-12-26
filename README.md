# audience-insight
A demo project that performs text edits to social media content based on user comments, verifying them
for technical salience before applying them asynchronously.  The self-correcting video pipeline reads 
comments from your social channels, ignores opinion, extracts concrete technical corrections, fact-
checks them against the **last published version** of the video, and republishes only when something 
actually changed, on a cadence that is configurable globally and per channel (four hours by default).

Java 25 · Spring Boot 4.2.1 · Spring AI 2.1.1 · Spring Data JPA · MySQL 9.7.4.1 · RabbitMQ 4

## What it does

```
social channels ──► comments ──► triage ──► extract ──► de-duplicate ──► fact-check ──► stage
                                                                                         │
              due channel window + pending change log entries? ◄─────────────────────────┘
                     │ yes
                     ▼
            fix the video's script text, bump version, republish
```

1. **Ingest** comments, keyed by `(platform, commentId)`. A comment is stored once, ever.
2. **Triage** each comment: subjective/opinion → rejected and logged.
3. **Extract** a concrete correction (target segment + replacement text) from technical comments.
4. **De-duplicate** the change against the change log using a content fingerprint.
5. **Fact-check** the correction against the **last published script**, not against staged edits.
6. **Stage** accurate changes. Nothing is modified yet.
7. **Publish**, only when the channel window is due **and** the change log has at least one staged
   change: apply every staged correction to the video's text, then hand the corrected snapshot to the
   platform publisher. No change since the last upload means no new publication.

The published script only ever changes inside the publish window, so "accurate based on the last
version of the video" is always evaluated against what viewers can currently see. The text is fixed
*before* the platform call; if the platform rejects the republish, the transaction rolls back and the
staged corrections survive.

## Queue pipeline and traffic-based isolation

RabbitMQ sits between ingestion and analysis. Every ingested comment is published only after its
database transaction commits, so a fast worker cannot read a row that is not visible yet.

```
ingest ──► evaluation queue ──► SpamFilter ──► CommentFilter ──► action queue ──► analysis
                │                                                    │
                └── shared by default, or one pair per channel ◄─────┘
```

- **`SpamFilter` runs first.** Blank, too-short, link-farm and obvious spam comments are rejected
  without a model call.
- **`CommentFilter` runs second.** It keeps only technical comments with a concrete correction that
  is different from the current published script and is not already in the change log. Subjective,
  incomplete, unknown-segment and duplicate corrections are rejected with an auditable outcome.
- **The action consumer** re-checks the correction against the last published version, stages it, and
  leaves publishing to the cadence scheduler.
- **Queue topology is dynamic.** A channel starts on the shared evaluation/action queues. Every
  rebalance interval the traffic advisor looks at the channel's sliding-window comment count and
  decides whether to give it a dedicated queue pair. With an OpenAI key this decision is made by
  Spring AI; otherwise a deterministic advisor with hysteresis is used. When traffic drops, the
  dedicated queues are drained back into the shared queues before they are deleted.
- **Every queue has a dead-letter path** (`comments.dead-letter`) so poison messages do not block a
  channel.

All `/api/**` calls require HTTP Basic authentication. The examples below omit the credentials for
brevity; add `-u operator:$APP_SECURITY_PASSWORD` (or your configured username/password).

Manual topology controls are available at runtime:

```bash
curl -s localhost:8080/api/queues | jq
curl -s -X POST localhost:8080/api/queues/evaluate | jq
curl -s -X POST localhost:8080/api/queues/channels/{channelId}/evaluate | jq
curl -s -X POST 'localhost:8080/api/queues/channels/{channelId}/dedicated?reason=noisy' | jq
curl -s -X DELETE 'localhost:8080/api/queues/channels/{channelId}/dedicated?reason=quiet' | jq
```

Set `APP_QUEUES_ENABLED=false` to run without RabbitMQ; the scheduler then falls back to the direct
analysis path.

## Quick start (demo, no API key required)

The application is packaged as a Docker image and runs with MySQL in Docker:

```bash
APP_SECURITY_PASSWORD=demo docker compose up -d --build
curl -s localhost:8080/actuator/health
```

This starts `video-feedback-app` on port 8080, `video-feedback-mysql` on port 3306, and
`video-feedback-rabbitmq` with the management UI on port 15672. The app waits for MySQL and RabbitMQ
to become healthy, creates/updates its schema, and is ready when `/actuator/health` returns `UP`. The
local image is built from the multi-stage [`Dockerfile`](Dockerfile).

The bundled database image is `mysql:9.7.4.1`. If you previously ran the MySQL 8.4 compose
stack, remove its old volume once before starting: `docker compose down -v`. For real data,
dump/restore or use MySQL Shell's upgrade checker instead of reusing the 8.4 data directory.

```bash
docker compose logs -f app
docker compose down        # stop
docker compose down -v     # stop and delete the MySQL volume
```

To run the app from Maven instead of Docker, start the infrastructure containers:

```bash
docker compose up -d mysql rabbitmq
mvn test
APP_DEMO_SEED=true APP_SECURITY_PASSWORD=demo mvn spring-boot:run
```

The app uses `jdbc:mysql://localhost:3306/video_feedback` with user/password `video_feedback` by
default. Override with `DB_URL`, `DB_USERNAME` and `DB_PASSWORD`. The schema is in
[`docs/schema.sql`](docs/schema.sql); `DB_DDL_AUTO=update` (the default) creates it automatically on
first start. The persistence layer is standard JPA; MySQL is the bundled runtime, not a code-level
dependency.

In a second shell:

```bash
curl -s -u operator:demo -X POST localhost:8080/api/pipeline/poll | jq
curl -s -u operator:demo -X POST localhost:8080/api/pipeline/analyze | jq
curl -s -u operator:demo -X POST localhost:8080/api/pipeline/publish | jq
curl -s -u operator:demo localhost:8080/api/videos | jq
```

The demo seeds one YouTube channel and one video. The demo comment source returns four comments:

| comment | outcome |
| --- | --- |
| "Absolutely love this video…" | `REJECTED_SUBJECTIVE` |
| "Correction: npm run build -> npm run compile" | staged, then applied on publish |
| a second comment asking for the same edit | `REJECTED_DUPLICATE` (change-log hash) |
| "Is the version 2.3 or 2.4? Not sure." | `REJECTED_NOT_ACTIONABLE` |

## The loop in detail

### Comment-level de-duplication

`social_comment` has a unique constraint on `(platform, comment_id)`. Re-ingesting a comment returns
`ALREADY_KNOWN` and it is never reviewed twice.

### Change-level de-duplication

Every concrete correction gets a SHA-256 fingerprint of
`videoId + normalized(segmentKey) + normalized(proposed narration)`. Formatting, case and punctuation
differences hash the same. Before staging, the change log is searched for a blocking entry with that
hash (`STAGED`, `APPLIED`, `REJECTED_INACCURATE`, `REJECTED_UNCERTAIN`). If one exists, the comment is
recorded as `REJECTED_DUPLICATE` with `duplicateOfId` pointing at the original decision.

`REJECTED_STALE` is deliberately not blocking: when a segment changes first, the correction is
re-queued for evaluation against the new version.

### Accuracy against the last published version

`VideoSegment.narration` is the published script and is only mutated by the publish step. The
reviewer receives a snapshot of it (`VideoContext`) and must return `ACCURATE` with enough confidence
before a change can be staged. `INACCURATE` and `UNCERTAIN` are logged with their rationale.

### Stale-change protection

At publish time each staged entry records the previous narration it was validated against. If the
segment no longer matches (another change won), the entry becomes `REJECTED_STALE` and its comment is
queued for re-evaluation instead of overwriting newer content.

### Publishing cadence and no-op publishes

- Global default: every **4 hours** (`app.publish.interval=PT4H`). The default is not silent: the
  `POST /api/channels` response contains a `notice` that states the effective cadence and the URLs
  for changing it.
- Each channel can override the cadence. `channel.publish_interval_seconds` is `NULL` when the
  channel inherits the global default.
  ```bash
  # per channel
  curl -X PUT localhost:8080/api/channels/{channelId}/publish-interval \
       -H 'Content-Type: application/json' -d '{"interval":"1h"}'

  # go back to the global default
  curl -X DELETE localhost:8080/api/channels/{channelId}/publish-interval

  # global default
  curl -X PUT localhost:8080/api/config/publish-interval \
       -H 'Content-Type: application/json' -d '{"interval":"2h"}'
  ```
- Accepted formats: ISO-8601 (`PT4H`), shorthand (`2h`, `30m`, `45s`, `1d`) or whole seconds (`90`).
- The scheduler ticks at the **shortest active cadence** (global default or any channel override), and
  each video is released only when its own channel window is due. Changing a channel or the global
  cadence reschedules the loop immediately.
- **No change since the last upload → no publication.** `publishDue` only considers videos with
  staged change-log entries that are newer than `video.lastPublishedAt`. A manual
  `POST /api/videos/{id}/publish` also refuses to bump the version when the change log is empty.
- All due staged changes are grouped into one new version per publish. If the platform call fails, the
  transaction rolls back and the changes stay staged for the next window.

## Managing channels at runtime

A channel has a **website** (for example `YouTube`) and a **channel name**.

```bash
# add with the global default cadence; the response notice tells you the default and how to change it
curl -X POST localhost:8080/api/channels -H 'Content-Type: application/json' \
     -d '{"website":"YouTube","name":"My Tech Channel"}'

# add with a channel-specific cadence
curl -X POST localhost:8080/api/channels -H 'Content-Type: application/json' \
     -d '{"website":"YouTube","name":"My Second Channel","publishInterval":"1h"}'

# list active channels (includes effective publishInterval and publishIntervalSource)
curl localhost:8080/api/channels

# remove (soft delete: the channel row and its history are kept, processing stops)
curl -X DELETE localhost:8080/api/channels/{channelId}

# list including removed channels
curl 'localhost:8080/api/channels?includeInactive=true'
```

Adding the same website and name again reactivates the existing channel. Comments are polled only
for active channels, and analysis skips videos whose channel is inactive.

## API

| Method | Path | Purpose |
| --- | --- | --- |
| `POST` | `/api/channels` | Add (or reactivate) a channel, optionally with `publishInterval` |
| `GET` | `/api/channels` | List channels (`?includeInactive=true`) |
| `GET` | `/api/channels/{id}` | Get a channel |
| `DELETE` | `/api/channels/{id}` | Remove a channel (soft delete) |
| `PUT` | `/api/channels/{id}/publish-interval` | Set a channel-specific publish cadence |
| `DELETE` | `/api/channels/{id}/publish-interval` | Reset the channel to the global cadence |
| `GET` | `/api/channels/{id}/oauth` | OAuth connection status for the channel's platforms |
| `GET` | `/api/channels/{id}/oauth/{provider}` | One platform connection status |
| `GET` | `/api/channels/{id}/oauth/{provider}/authorize` | Build the provider authorization URL |
| `DELETE` | `/api/channels/{id}/oauth/{provider}` | Disconnect the channel's grant |
| `GET` | `/api/oauth/{provider}/callback` | Provider redirect target; exchanges the code |
| `POST` | `/api/videos` | Create a video with its segments |
| `GET` | `/api/videos` | List video summaries |
| `GET` | `/api/videos/{id}` | Video with current published segments |
| `GET` | `/api/videos/{id}/versions` | Published versions and publisher receipts |
| `GET` | `/api/videos/{id}/changes` | Change log (every decision, with rationale) |
| `GET` | `/api/videos/{id}/comments` | Comments and their outcomes |
| `POST` | `/api/videos/{id}/comments` | Ingest a comment (webhook style, idempotent) |
| `POST` | `/api/videos/{id}/analyze` | Run the review loop for one video |
| `POST` | `/api/videos/{id}/publish` | Publish that video now (still skipped when unchanged) |
| `POST` | `/api/pipeline/poll` | Poll all active channels now |
| `POST` | `/api/pipeline/analyze` | Analyze all videos now |
| `POST` | `/api/pipeline/publish` | Publish all videos with staged changes |
| `GET` | `/api/queues` | Current queue mode and traffic per channel |
| `POST` | `/api/queues/evaluate` | Run the traffic advisor immediately |
| `POST` | `/api/queues/channels/{id}/evaluate` | Re-evaluate one channel |
| `POST` | `/api/queues/channels/{id}/dedicated` | Move one channel to dedicated queues |
| `DELETE` | `/api/queues/channels/{id}/dedicated` | Drain and fold one channel back to shared queues |
| `GET` | `/api/config` | Provider and job cadence |
| `PUT` | `/api/config/publish-interval` | Change publish cadence at runtime |
| `PUT` | `/api/config/analysis-interval` | Change analysis cadence at runtime |

Create a video:

```bash
curl -X POST localhost:8080/api/videos -H 'Content-Type: application/json' -d '{
  "title": "Benchmarking Postgres 15",
  "platform": "YouTube",
  "externalId": "yt-abc123",
  "channelId": "<channel-id>",
  "segments": [
    {"segmentKey": "intro", "heading": "Introduction", "narration": "…"},
    {"segmentKey": "code-sample", "heading": "Build", "narration": "Run npm run build to compile."}
  ]
}'
```

Connect a YouTube channel (the channel owner opens the returned URL and grants consent):

```bash
curl localhost:8080/api/channels/{channelId}/oauth/youtube/authorize
# open the authorizationUrl in a browser; Google redirects to
# /api/oauth/youtube/callback?code=...&state=...
curl localhost:8080/api/channels/{channelId}/oauth/youtube
```

Ingest a comment:

```bash
curl -X POST localhost:8080/api/videos/{videoId}/comments \
     -H 'Content-Type: application/json' \
     -d '{"commentId":"yt-comment-1","author":"viewer","text":"Correction: npm run build -> npm run compile"}'
```

## Security model

The HTTP API is protected by Spring Security using stateless HTTP Basic authentication. Configure
the operator credentials with `APP_SECURITY_USER` and `APP_SECURITY_PASSWORD`. If no password is
configured, Spring Boot's generated password is logged once at startup; set an explicit password in
production. `APP_SECURITY_ENABLED=false` is available only for local development and logs a warning.

The OAuth callback (`/api/oauth/{provider}/callback`) and `/actuator/health` are public; every other
API endpoint requires authentication.

Social-platform credentials never enter the AI prompt or a RabbitMQ message. The queue envelope
carries an `AccountKey(platform, channelId)` plus comment/video data, and the publish request carries
the same key. Only when the Spring-managed publisher executes an action does
`ChannelOAuthService` resolve the encrypted refresh token and obtain a short-lived access token.
AI output is therefore an action selection, not an authorization decision.

## AI providers

`app.ai.provider` accepts:

| value | behaviour |
| --- | --- |
| `auto` (default) | Spring AI OpenAI reviewer when a key is configured, otherwise the heuristic reviewer |
| `openai` | Spring AI `ChatClient` with the OpenAI starter; fails fast without a key |
| `heuristic` | deterministic offline reviewer (explicit `old -> new` corrections only) |

```bash
export OPENAI_API_KEY=sk-...
export OPENAI_MODEL=gpt-4o-mini   # optional
APP_AI_PROVIDER=openai mvn spring-boot:run
```

Prompts are plain Spring AI templates in `src/main/resources/prompts/`:

- `triage.st` — subjective vs. technical
- `extract.st` — target segment + full replacement narration
- `accuracy.st` — fact-check against the published script

## Publishing to YouTube

`LocalVideoPublisher` is the default: it logs the republish and returns a local receipt. Set
`YOUTUBE_PUBLISH_ENABLED=true` to replace it with `YouTubeVideoPublisher`, which updates the YouTube
video's description with the **corrected script** through the YouTube Data API v3
(`videos.update`).

Authentication is per channel. Each channel owner authorizes the app through Google OAuth 2.0;
the app never stores a user's Google password, access token, or a shared refresh token. It stores
only the refresh token, encrypted with AES-256-GCM, mapped to that application `channelId`.

The OAuth layer is provider-agnostic: a `channel_oauth_connection` row is keyed by
`(channelId, provider)`, so another platform can later use its own OAuth 2.0 client and token
without changing the schema. YouTube is the only provider wired in this first release.

### One-time Google setup

1. Create a Google Cloud project and enable the **YouTube Data API v3**.
2. Configure the OAuth consent screen and create an OAuth 2.0 **Web application** client.
3. Add the callback URL that matches `YOUTUBE_REDIRECT_URI`, for example
   `https://your-app.example.com/api/oauth/youtube/callback`.
4. Export the client credentials and a persistent encryption key:

```bash
export YOUTUBE_PUBLISH_ENABLED=true
export YOUTUBE_CLIENT_ID=...
export YOUTUBE_CLIENT_SECRET=...
export YOUTUBE_REDIRECT_URI=https://your-app.example.com/api/oauth/youtube/callback
export APP_OAUTH_ENCRYPTION_KEY="$(openssl rand -base64 32)"
```

The encryption key must be base64-encoded 32 bytes and must stay stable across restarts. Keep it in
a secret manager, not in the database or source control. Losing it makes existing grants
undecryptable; the channel owner must authorize again.

### Connect each channel

1. Create or find the application channel (`POST /api/channels`).
2. Call `GET /api/channels/{channelId}/oauth/youtube/authorize` and send the returned
   `authorizationUrl` to the channel owner.
3. The owner signs in to Google and grants the requested YouTube scope.
4. Google redirects to `GET /api/oauth/youtube/callback?code=...&state=...`; the app validates the
   one-time state, exchanges the code, encrypts the refresh token, and saves it against the
   `channelId`.
5. `GET /api/channels/{channelId}/oauth/youtube` shows whether the channel is connected. The response
   never contains a token.
6. `DELETE /api/channels/{channelId}/oauth/youtube` revokes the local grant. Revoke the app in the
   owner's Google account too if the grant must be invalidated at Google.

The authorization request uses `access_type=offline` and `prompt=consent`, so Google returns a
refresh token even on repeat connections. State values expire after `app.oauth.state-ttl` and are
single-use; they are kept in memory, so an app restart invalidates an in-flight authorization.

### Publish behaviour and constraints

- The local script text is fixed first; the publisher receives that corrected snapshot, never the
  old narration.
- The existing snippet and status are fetched first, so title, category, tags, language, visibility
  and other status fields are preserved while the description is replaced.
- `video.externalId` must be the YouTube video id, the platform must contain `youtube`, and the
  video must belong to a connected channel. The publisher uses that channel's grant; videos on other
  channels use their own grants.
- Description text is capped at YouTube's 5000-character limit.
- Only metadata is updated. Rendering and uploading replacement media is out of scope; if your
  corrections change the spoken content, render the new video before calling the publisher.
- Access tokens are requested from the encrypted refresh token on demand and cached in memory only.
- Success is recorded as a `video_version` with the YouTube receipt id.

## Configuration

| Property | Default | Meaning |
| --- | --- | --- |
| `app.security.enabled` | `true` | Enable Spring Security on the HTTP API (`APP_SECURITY_ENABLED`) |
| `app.security.username` | `operator` | HTTP Basic operator username (`APP_SECURITY_USER`) |
| `app.security.password` | empty | HTTP Basic operator password (`APP_SECURITY_PASSWORD`); generated if empty |
| `app.ai.provider` | `auto` | Reviewer selection |
| `app.ai.min-triage-confidence` | `0.55` | Minimum confidence to treat a comment as technical |
| `app.ai.min-extraction-confidence` | `0.50` | Minimum confidence to accept an extracted correction |
| `app.ai.min-accuracy-confidence` | `0.65` | Minimum confidence to stage an accurate correction |
| `app.analysis.enabled` | `true` | Enable the analysis loop |
| `app.analysis.interval` | `PT15M` | Poll + analysis cadence |
| `app.analysis.run-on-startup` | `false` | Run one analysis cycle on startup |
| `app.publish.enabled` | `true` | Enable the publish loop |
| `app.publish.interval` | `PT4H` | Global default republish cadence (per-channel overrides allowed) |
| `app.publish.run-on-startup` | `false` | Run one publish cycle on startup |
| `app.queues.enabled` | `true` | Enable RabbitMQ ingestion, evaluation and action queues |
| `app.queues.rebalance-interval` | `PT5M` | How often the traffic advisor re-evaluates channels |
| `app.queues.promote-threshold` | `25` | Comments in the window needed to dedicate queues |
| `app.queues.demote-threshold` | `5` | Comments in the window that trigger fold-back |
| `app.queues.traffic-window` | `PT15M` | Sliding window used by the traffic advisor |
| `app.publish.youtube.enabled` | `false` | Use the YouTube Data API publisher |
| `app.publish.youtube.api-base-url` | `https://www.googleapis.com/youtube/v3` | YouTube API base URL |
| `app.oauth.encryption-key` | empty | Base64 32-byte AES-256 key for refresh tokens (`APP_OAUTH_ENCRYPTION_KEY`) |
| `app.oauth.state-ttl` | `PT10M` | Lifetime of a one-time OAuth state value |
| `app.oauth.youtube.client-id` | empty | Google OAuth client id (`YOUTUBE_CLIENT_ID`) |
| `app.oauth.youtube.client-secret` | empty | Google OAuth client secret (`YOUTUBE_CLIENT_SECRET`) |
| `app.oauth.youtube.redirect-uri` | `http://localhost:8080/api/oauth/youtube/callback` | Google callback URL (`YOUTUBE_REDIRECT_URI`) |
| `app.oauth.youtube.authorization-uri` | Google authorization endpoint | OAuth authorization endpoint |
| `app.oauth.youtube.token-uri` | Google token endpoint | OAuth token endpoint |
| `app.oauth.youtube.scopes` | `youtube.force-ssl` | YouTube Data API scope |
| `spring.datasource.url` | MySQL `video_feedback` | JDBC URL (`DB_URL`) |
| `spring.datasource.username` | `video_feedback` | DB user (`DB_USERNAME`) |
| `spring.datasource.password` | `video_feedback` | DB password (`DB_PASSWORD`) |
| `spring.jpa.hibernate.ddl-auto` | `update` | Schema management (`DB_DDL_AUTO`); use `validate` in production |
| `app.demo.seed` | `false` | Seed the demo channel, video and comment source |
| `spring.ai.openai.api-key` | `not-configured` | OpenAI key (`OPENAI_API_KEY`) |

The global interval set through `PUT /api/config/publish-interval` is stored in `app_setting`.
Per-channel overrides live on `channel.publish_interval_seconds`.

## Extending

- **Publish to another platform**: implement `VideoPublisher` and add a
  `RoutingVideoPublisher.Route` for its platform. The built-in adapters are `LocalVideoPublisher`
  (logs only) and `YouTubeVideoPublisher` (YouTube Data API, selected with
  `app.publish.youtube.enabled=true`). For a new OAuth platform, also implement `OAuthProvider`,
  expose it as a bean, and register its client credentials under `app.oauth.<provider>`. The generic
  `ChannelOAuthService` stores only that provider's encrypted refresh token keyed by channel; the
  `channel_oauth_connection` schema already has a `provider` column, so no schema change is needed.
  Make custom adapters idempotent on `(videoId, version)`; a retry after a failed database commit may
  replay the same publish.
- **Read comments from a real platform**: implement `CommentSource` (`website()` + `fetch(...)`) and
  expose it as a bean. The poller automatically uses it for every active channel with that website.
  Push-style integrations can call `POST /api/videos/{id}/comments` instead.
- **Another database**: the JPA mapping is ordinary JPA. Add the driver, set `DB_URL` /
  `DB_USERNAME` / `DB_PASSWORD`, translate [`docs/schema.sql`](docs/schema.sql) for that database,
  and choose `DB_DDL_AUTO=validate` once the schema is managed by migrations. Keep long narration
  columns as `text`/`clob`/`mediumtext` equivalents.

## Tests

Unit tests use JUnit 6 and Mockito. Repository and transaction interactions are mocked, so the unit
suite needs no database at all:

```bash
mvn test     # unit tests plus MySQL Testcontainers integration tests
mvn verify   # tests + package
```

The single integration class,
[`MySqlIntegrationTest`](src/test/java/com/example/videofeedback/integration/MySqlIntegrationTest.java),
boots the real Spring context against a `mysql:9.7.4.1` Testcontainer. It verifies the full pipeline,
comment/change de-duplication, corrected-text publishing, long narration columns, per-channel
cadence persistence, and the HTTP API. Testcontainers uses the local Docker daemon; if Docker is not
available the class is skipped (`@Testcontainers(disabledWithoutDocker = true)`), while all Mockito
unit tests still run.

The rest of the coverage includes subjective filtering, extraction, accuracy, staging, stale
handling, no-op publishing, per-channel cadence, the dynamic scheduler, HTTP controllers, Spring
Security access rules, account-key queue envelopes, OAuth token encryption and connection handling,
the YouTube OAuth and publishing adapters (against local HTTP servers), fingerprinting and the
heuristic reviewer.

## Docker deployment

The image is built in two stages: Maven compiles the Spring Boot jar with Java 25, then a Java 25 JRE
image runs it as a non-root user. The app exposes port 8080 and has an HTTP health check on
`/actuator/health`.

```bash
docker build -t video-feedback-loop:local .
docker run --rm -p 8080:8080 \
  -e DB_URL='jdbc:mysql://host.docker.internal:3306/video_feedback?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC' \
  -e DB_USERNAME=video_feedback \
  -e DB_PASSWORD=video_feedback \
  -e APP_SECURITY_USER=operator \
  -e APP_SECURITY_PASSWORD=... \
  -e APP_OAUTH_ENCRYPTION_KEY=... \
  -e YOUTUBE_CLIENT_ID=... \
  -e YOUTUBE_CLIENT_SECRET=... \
  -e YOUTUBE_REDIRECT_URI=https://your-app.example.com/api/oauth/youtube/callback \
  video-feedback-loop:local
```

`docker compose up -d --build` is the recommended deployment because it also supplies MySQL and the
database health dependency. Override the AI provider with `APP_AI_PROVIDER=openai` and
`OPENAI_API_KEY=...`; the default Docker Compose configuration uses the offline heuristic reviewer.

## Known limitations

- The in-memory `VideoLockRegistry` serialises work per video inside one process. With multiple
  instances, rely on the `@Version` optimistic lock on `Video` as well.
- The API uses HTTP Basic operator authentication. Terminate TLS at a gateway or reverse proxy and
  use a secret manager for `APP_SECURITY_PASSWORD` and `APP_OAUTH_ENCRYPTION_KEY`.
- OAuth state values are in-memory and single-instance. With multiple instances, use a shared
  state store or sticky routing for the short authorization window.
- YouTube is the first OAuth provider and publisher implementation. The `OAuthProvider` and
  `VideoPublisher` extension points are ready for additional platforms.
- The YouTube adapter updates the video description (the corrected script). It does not render or
  upload replacement media.