# travel-api

A personal travel diary app: a Spring Boot backend and a Flutter mobile app.

## Repository layout

- `backend/` - Spring Boot API
- `mobile/` - Flutter app
- `docker-compose.yml` - local PostgreSQL database and the optional railway routing server
- `docker/rail-routing/` - image of the optional railway routing server (train routes come from Transitous by default)

## Requirements

Docker Engine with Docker Compose v2.

## Start the database

```bash
cp .env.example .env   # then set your own POSTGRES_PASSWORD and JWT_SECRET in .env
docker compose up -d --wait
```

Check that it works (`db` should be `healthy`):

```bash
docker compose ps
docker compose exec db pg_isready -U travel_api -d travel_api
```

The database listens on `127.0.0.1:5432` by default; change `POSTGRES_PORT` in `.env` if that port is taken. Data is kept in the `pgdata` volume.

```bash
docker compose down      # stop, data stays
docker compose down -v   # stop and delete all data
```

## Car routes

`CAR` legs follow the roads from the public OSRM server (`https://router.project-osrm.org`).

- No road route, or a stop farther than `max-snap-distance-meters` from the nearest road: the trip is not saved; the response is `400` with `fieldErrors` for that leg, for example `segments[1]` ("Nie znaleziono trasy. Zmień punkty docelowe lub środek transportu na \"inny\"."). Every leg without a route is reported.
- OSRM not reachable, a timeout, an error answer or too many waiting requests: the leg is saved as a straight line and the backend logs a warning. Saving the trip again calculates that straight car line again.

## Train routes

`TRAIN` legs follow the railway tracks. The backend gets them from one of two sources, chosen with `TRAIN_ROUTE_PROVIDER` (`app.routing.train-provider`):

- `transitous` (default): the external service [Transitous](https://transitous.org). Nothing has to run or be stored on our server.
- `openrailrouting`: an own [OpenRailRouting](https://github.com/geofabrik/OpenRailRouting) server, see [Railway routing server](#railway-routing-server-optional) below.

### Transitous

[Transitous](https://transitous.org) is a free, community-run public transport router (MOTIS) that works on published timetables. The backend asks it for a train connection between the two stops and saves the shape of its trains.

- The search starts at midnight UTC on each of the next seven days and asks for the next train connections (`timetableView=false`). It stops at the first usable train connection. The date of the trip is not used: timetables of past days are not available. A day that Transitous does not answer is skipped, so one timeout does not hide a connection on a later day. A whole week is seven requests only when no earlier day has a usable connection.
- Only trains (`transitModes=RAIL`). Of the connections that have a train shape, the one with the fewest transfers is used. Train and metro legs are kept; walking to and from the stations is left out, and the two chosen stops are added at the ends, so the line on the map runs from one place to the other. The distance is measured along this line. The search is meant for a trip from one city to another.
- Stops are often city centres: up to `max-station-access` (120 min by default, the Transitous maximum) is allowed to get to the first station and from the last one.
- No train connection on any of the seven days: the trip is not saved; the response is `400` with `fieldErrors` for that leg, for example `segments[1]` ("Nie znaleziono trasy. Zmień punkty docelowe lub środek transportu na \"inny\"."). Every leg without a route is reported.
- Transitous not reachable, a timeout, an error answer or too many waiting requests on the days that were searched, and no usable connection found: the leg is saved as a straight line and the backend logs a warning, as for car routes. Saving the trip again calculates that straight train line again.
- Requests are at least 1 s apart (`min-request-interval`) and carry a `User-Agent` with the app name and a contact. Tests never call the real service.
- A connection exists only where Transitous has timetables: a railway without published timetables gives no route.

Conditions of the [usage policy](https://transitous.org/api/) that the project must meet:

- the code is open source and the project is not commercial;
- no more than about 720 route requests a day without contacting the Transitous team;
- the app links to the Transitous [data sources](https://transitous.org/sources/) in a visible place and follows the OpenStreetMap attribution guidelines. Maps that show a train route add the link "Trasy kolejowe: Transitous" next to the OSM credit.

## Railway routing server (optional)

Used only with `TRAIN_ROUTE_PROVIDER=openrailrouting`. [OpenRailRouting](https://github.com/geofabrik/OpenRailRouting) 1.2 routes along railway tracks. It runs as the `rail` service in an optional Compose profile, so `docker compose up` without the profile starts only the database.

The data covers Poland and the Czech Republic. You need about 3 GB of downloads and several GB of free disk space; the import uses about 1.5 GB of memory.

Prepare the data once (`.env` must exist, see above):

```bash
docker compose build rail                  # build the server from the v1.2 sources
docker compose run --rm rail download      # download both countries from Geofabrik and verify checksums
docker compose run --rm rail filter        # keep only railways (w/railway), merge, delete the full files
docker compose run --rm rail import        # build the routing graph
```

Start and check it:

```bash
docker compose up -d --wait rail
curl "http://localhost:8989/route?point=52.2288,21.0032&point=50.0672,19.9474&profile=all_tracks_1435&points_encoded=false&instructions=false"
```

- Points in the request are `latitude,longitude`; the returned geometry (`paths[0].points.coordinates`) is `[longitude, latitude]`; `paths[0].distance` is in metres.
- A point outside the data or far from any track gives `400` ("Cannot find point").
- The port is `127.0.0.1:8989`; change `RAIL_ROUTING_PORT` in `.env` if it is taken.
- Downloads and the graph are kept in the `raildata` volume, never in the repository. To refresh the data, run `download`, `filter` and `import` again, then `docker compose restart rail`.

How the backend uses it (with `TRAIN_ROUTE_PROVIDER=openrailrouting`):

- The address comes from `RAIL_ROUTING_BASE_URL` (default `http://localhost:8989`). If you change `RAIL_ROUTING_PORT`, set this variable to the new address too.
- A stop far from any track or outside the data, or tracks that are not connected: the trip is not saved, with the same `400` as for Transitous.
- The service is not running, a timeout or another error: the leg is saved as a straight line with the great-circle distance and the backend logs a warning.
- Trips saved earlier keep their straight train legs until that leg changes. Train kilometres in the statistics become track kilometres for new or changed legs.

Stop it with `docker compose --profile rail down` (plain `docker compose down` leaves this service running). To delete only the railway data afterwards: `docker volume rm travel-api_raildata`.

OpenRailRouting is licensed under Apache-2.0. Map data © [OpenStreetMap](https://www.openstreetmap.org/copyright) contributors, available under the ODbL; show this attribution wherever the routes are displayed.

## Backend

Java 21, Spring Boot 4.1.2, Gradle 9.8.2 (Kotlin DSL, wrapper in `backend/`), SpringDoc OpenAPI 3.2.0. Base package: `pl.travelapi`.

Run (the database must be running and `.env` created as above):

```bash
cd backend
./gradlew bootRun
```

Swagger UI: `http://localhost:8080/swagger-ui.html`

### Authentication

The API is stateless and uses signed JWT access tokens (HS256). Send the token with every request except the public ones:

```
Authorization: Bearer <token>
```

- Public: `/api/v1/auth/**` and Swagger (`/swagger-ui.html`, `/v3/api-docs`). A token sent to a public path is ignored, so an expired token kept in the app never blocks login or registration.
- Everything else requires a valid token; otherwise the response is `401` in the format below.
- The token carries the user id in the `sub` claim and expires after `JWT_EXPIRATION` (default `24h`). There is no refresh token: after expiry the user logs in again.
- Changing the password (`PUT /api/v1/users/me/password`) revokes every token issued before the change: such a token gets `401`. The response of that request carries a new token for the device that made the change. The check costs one primary-key lookup per request.
- `JWT_SECRET` (at least 32 bytes) must be set in `.env`; the application does not start without it. Tests use their own secret from `backend/src/test/resources/config/application.yml`.
- In a controller: `@AuthenticationPrincipal Jwt jwt`, then `JwtTokenService.userId(jwt)`.
- Log in with `POST /api/v1/auth/login` (`email`, `password`). Response:

```json
{
  "accessToken": "eyJhbGciOiJIUzI1NiJ9...",
  "tokenType": "Bearer",
  "expiresAt": "2026-11-24T19:00:00Z",
  "user": { "id": 1, "email": "anna@example.com", "displayName": "Anna" }
}
```

  An unknown e-mail and a wrong password return the same `401` ("Nieprawidłowy e-mail lub hasło").
- Attempt limits (in memory, counters reset when the backend restarts):
  - login: at most 5 failed attempts per e-mail and client IP address, and 20 failed attempts per client IP address, in 15 minutes. After that every login attempt from that e-mail and address (or from that address) is answered with `429` for 15 minutes, even with the correct password. A successful login clears the counter of that e-mail and address. Unknown e-mails are counted exactly like existing ones;
  - registration: at most 10 attempts per client IP address per hour (successful or not), then `429`;
  - password change: at most 5 wrong current passwords per user in 15 minutes, then `429` for 15 minutes, even with the correct password; a correct current password clears the counter;
  - a `429` response has the usual error body (`detail`: "Zbyt wiele prób. Spróbuj ponownie za N min.") and a `Retry-After` header with the number of seconds to wait;
  - the client address is the TCP peer address; `X-Forwarded-For` is not trusted. Behind a reverse proxy this must be revisited, otherwise all users share one address;
  - limits are set in `app.auth.limits.*` in `application.yml`.
- Registering an e-mail that already has an account returns `409` with a neutral message ("Nie udało się utworzyć konta. Jeśli masz już konto, zaloguj się."). Without e-mail verification the status code still shows that the address is registered; the registration limit above is the protection against checking many addresses.
- In Swagger UI, click **Authorize** and paste the `accessToken` to call protected endpoints.

### Profile

Profile of the logged-in user (token required). There is no id in the path: everyone reads and edits only their own profile.

`GET /api/v1/users/me`:

```json
{
  "id": 1,
  "email": "anna@example.com",
  "displayName": "Anna",
  "bio": null,
  "isPublic": false
}
```

`PATCH /api/v1/users/me` changes `displayName`, `bio` and `isPublic` and returns the updated profile (same shape as above). It is a partial update:

- an omitted field or `null` is left unchanged, so e.g. `{"isPublic": true}` only switches visibility;
- `displayName`: 1-50 characters, not blank; `bio`: at most 300 characters; both are trimmed;
- `"bio": ""` removes the bio (it becomes `null`);
- the e-mail cannot be changed (an `email` field is ignored).

Invalid data returns `400` with `fieldErrors` (e.g. `"displayName": "Nazwa wyświetlana nie może być pusta."`); nothing is saved then. If the account no longer exists while the token is still valid, the response is `404`.

`PUT /api/v1/users/me/password` changes the password of the logged-in user:

```json
{ "currentPassword": "old-password", "newPassword": "new-password-1" }
```

- `newPassword` follows the registration rules: 8-64 characters and at most 72 bytes in UTF-8; it must differ from the current password;
- `200`: the same body as `POST /api/v1/auth/login` (`accessToken`, `tokenType`, `expiresAt`, `user`). The app replaces its token with the new one. Every token issued earlier (other devices, a stolen token) stops working and gets `401`;
- a wrong current password is `400` with `fieldErrors.currentPassword` ("Obecne hasło jest nieprawidłowe."), not `401`, so the app does not log the user out; the same new password is `400` with `fieldErrors.newPassword`;
- more than 5 wrong current passwords per user in 15 minutes give `429` with `Retry-After`; if the account no longer exists, the response is `404`.

### Visited countries

`GET /api/v1/countries/visited` (token required) returns the countries of the logged-in user, derived automatically from trip stops:

```json
[
  { "code": "PL", "name": "Polska", "tripCount": 3 },
  { "code": "CZ", "name": "Czechy", "tripCount": 2 },
  { "code": "AT", "name": "Austria", "tripCount": 1 }
]
```

- A country counts as visited when a trip has at least one stop in it. `tripCount` is the number of different trips with a stop there; several stops in one country in the same trip count once.
- `code` is ISO 3166-1 alpha-2, `name` is the Polish name from the stops.
- Order: most trips first, ties by name in Polish alphabetical order (as in the `statistics_countries` mockup). The app can display the list as is; its length is the number of visited countries.
- Optional `?year=YYYY` (1900-2100) counts only trips that **start** in that year. Without it, the whole history is used.
- No trips (or none in the year) returns `[]`. An invalid year returns `400` with `"fieldErrors": {"year": "Rok musi być liczbą od 1900 do 2100."}`.

### Statistics

`GET /api/v1/statistics` (token required) returns aggregated statistics of the logged-in user's trips:

```json
{
  "totalTrips": 5,
  "totalDistanceKm": 11628.00,
  "distanceByTransportMode": { "CAR": 1030.00, "PLANE": 9043.00, "TRAIN": 1510.00, "OTHER": 45.00 },
  "visitedCountriesCount": 3,
  "visitedCountries": [
    { "code": "PL", "name": "Polska", "tripCount": 3 },
    { "code": "CZ", "name": "Czechy", "tripCount": 2 },
    { "code": "AT", "name": "Austria", "tripCount": 1 }
  ],
  "visitedPlacesCount": 12,
  "availableYears": [2026, 2025, 2024]
}
```

- Optional `?year=YYYY` (1900-2100) counts only trips that **start** in that year; the whole trip (all its legs and stops) belongs to that year. Without it, the whole history is used. An invalid year returns `400` with `fieldErrors.year`, as above.
- `totalDistanceKm` is the sum of the trips' `totalDistanceKm`. `distanceByTransportMode` always has all four keys (`0` for a mode that was not used), and its values add up to `totalDistanceKm`. Percentages for the chart are calculated by the app.
- `visitedCountries` is the same list, in the same order, as `GET /api/v1/countries/visited` with the same `year`; `visitedCountriesCount` is its length.
- A **visited place** is a unique stop: the same place name and the same country. Letter case and spaces around the name are ignored, so `Kraków` and `kraków` in `PL` are one place. A place visited in several trips counts once.
- `availableYears` lists the years in which the user's trips start, newest first. It always covers the whole history (it does not depend on `year`), so the app can build the year filter (`Wszystko`, `2026`, `2025`, ...) from it.
- No trips (or none in the year): `0` everywhere and empty lists (`availableYears` is empty only when the user has no trips at all).

### Community

Read-only access to other travelers (token required). Only users who set `"isPublic": true` in `PATCH /api/v1/users/me` are visible. No community response contains an e-mail address, a password hash or the owner's id inside a trip.

`GET /api/v1/community/travelers` lists public travelers, sorted by display name:

```json
[
  { "id": 1, "displayName": "Anna", "tripCount": 5 },
  { "id": 4, "displayName": "Bartek", "tripCount": 0 }
]
```

- Optional `?q=` filters by a fragment of the display name, ignoring case and surrounding spaces; `%` and `_` are plain text. A blank or omitted `q` returns all public travelers; no match returns `[]`.

`GET /api/v1/community/travelers/{userId}` returns a public profile: `displayName`, `bio` (may be `null`) and `statistics` from the whole history, in the same shape as `GET /api/v1/statistics`.

`GET /api/v1/community/travelers/{userId}/trips` returns the traveler's trips, in **the same format and order as `GET /api/v1/trips`** (newest first):

```json
[
  { "id": 12, "title": "Europa", "startDate": "2026-05-01", "endDate": "2026-05-10", "stopCount": 3, "totalDistanceKm": 2398.82 }
]
```

`GET /api/v1/community/travelers/{userId}/trips/{tripId}` returns one trip with its stops and legs (each with `distanceKm` and `geometry`), in **the same format as `GET /api/v1/trips/{id}`**, so the app can reuse its trip details and map screens.

Errors (`404`, the same for every community endpoint with `{userId}`):

- `"detail": "Nie znaleziono użytkownika."`: the account does not exist **or** its profile is private. Both cases look the same, so nobody can tell whether a private account exists.
- `"detail": "Nie znaleziono podróży."` (only `.../trips/{tripId}`): the trip does not exist or belongs to another user than `{userId}`.

Visibility is checked on every request and nothing is cached: once a traveler switches the profile to private, the profile and all their trips return `404` immediately.

### API error format

Every error is an RFC 9457 `ProblemDetail` (`application/problem+json`). `title` and `detail` are user-facing (Polish) and can be shown in the app as they are. Validation errors also carry `fieldErrors` (field name -> message). Messages come straight from the validation annotations, so **request DTOs must define Polish `message`s** (e.g. `@Email(message = "Podaj poprawny adres e-mail.")`). An error of the whole object (class-level constraint) has no field; its message is returned as `detail`. Standard Spring errors (unknown path, wrong HTTP method, unsupported media type) are returned in the same format with Polish texts.

```json
{
  "type": "about:blank",
  "title": "Nieprawidłowe żądanie",
  "status": 400,
  "detail": "Przesłane dane są nieprawidłowe.",
  "instance": "/api/v1/auth/register",
  "fieldErrors": { "email": "Podaj poprawny adres e-mail." }
}
```

| Status | When |
|--------|------|
| 400 | invalid or unreadable request body |
| 401 | missing/invalid token or bad credentials |
| 403 | authenticated but not allowed |
| 404 | resource not found (`ResourceNotFoundException`) or unknown path |
| 405 / 415 | wrong HTTP method / unsupported media type |
| 409 | conflict, e.g. registering an e-mail that already has an account (`ConflictException`, neutral message) |
| 429 | too many login, registration or password change attempts (`TooManyRequestsException`), `Retry-After` header in seconds |
| 500 | unexpected error, generic message, no stack trace |

## UI mockups

Mockups of the main screens, the color palette, the component sheet and the navigation map: [docs/mockups](docs/mockups/README.md).
