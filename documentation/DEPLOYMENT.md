# Deployment

## Images

Each service has a Dockerfile: `frontend/`, `backend/`, `ai-service/`. `docker-compose.yml` wires them together and binds every port to `127.0.0.1`.

## Production checklist

1. Set `SPRING_PROFILES_ACTIVE=prod`. This disables demo seeding and Swagger, turns on secure cookies and stops logging reset links.
2. Set `JWT_SECRET` to at least 32 random bytes (`openssl rand -base64 48`).
3. Set strong values for `DB_PASSWORD` and `AI_SERVICE_KEY`. The defaults are for development only.
4. Put a TLS-terminating reverse proxy in front. Route `/ws` to the backend (with WebSocket upgrade) and everything else to the frontend. Disable response buffering for `/api/v1/ai/` so chat can stream.
5. Set `CORS_ORIGINS` to the public origin, and build the frontend with `NEXT_PUBLIC_WS_URL=wss://<your-host>/ws`. Both `NEXT_PUBLIC_WS_URL` and `BACKEND_URL` are fixed at frontend **build** time.
6. Set `APP_URL` to the public URL (used in invitation and reset links) and configure Spring's `spring.mail.*` properties for email.
7. Do not expose PostgreSQL, Redis or the ai-service publicly.
8. Back up the `db-data` and `uploads` volumes.

## Migrations

Flyway runs on backend startup. Add new migrations as `V2__...sql` in `backend/src/main/resources/db/migration`; never edit an applied one.

## Scaling

The backend assumes one instance as shipped: uploads are on local disk and WebSocket sessions are in memory. Running replicas requires shared file storage and cross-instance notification fan-out.
