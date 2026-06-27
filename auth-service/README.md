# NeoBank Pro — Auth Service

JWT-based authentication and authorization microservice for the NeoBank Pro banking platform.

## Features
- Register / Login with BCrypt password hashing (strength 12)
- JWT access tokens (15 min expiry) + rotating refresh tokens (7 day expiry)
- Refresh token rotation with reuse-detection (auto-revokes all sessions if a used token is replayed)
- Logout via Redis-backed JWT blacklist (jti claim)
- Role-Based Access Control: ADMIN, MANAGER, CUSTOMER
- Global exception handling with consistent `ApiResponse<T>` wrapper
- Flyway-managed MySQL schema
- Scheduled cleanup job for expired/revoked refresh tokens
- Swagger UI / OpenAPI docs
- Dockerized, with docker-compose for one-command local stack

## Tech Stack
Java 21, Spring Boot 3.2.5, Spring Security 6, Spring Data JPA, MySQL 8, Redis 7.2, JJWT 0.12.5, Flyway, Lombok, MapStruct, JUnit 5 + Mockito + AssertJ.

## Run Locally (Docker Compose — recommended)
```bash
cd auth-service
docker-compose up --build
```
This starts MySQL, Redis, and the Auth Service together. Service will be available at `http://localhost:8081`.

## Run Locally (without Docker)
1. Start MySQL and Redis yourself (or via `docker-compose up mysql redis`)
2. Create database: `CREATE DATABASE neobank_auth;`
3. Set environment variables (or rely on defaults in `application.yml`):
   ```
   DB_HOST=localhost DB_PORT=3306 DB_NAME=neobank_auth DB_USERNAME=root DB_PASSWORD=root
   REDIS_HOST=localhost REDIS_PORT=6379
   ```
4. Run: `mvn spring-boot:run`

Flyway will auto-create the `users` and `refresh_tokens` tables on startup.

## API Endpoints

| Method | Endpoint | Auth | Description |
|--------|----------|------|-------------|
| POST | `/api/v1/auth/register` | No | Register new customer |
| POST | `/api/v1/auth/login` | No | Login, get access + refresh token |
| POST | `/api/v1/auth/refresh` | Refresh token | Rotate refresh token, get new access token |
| POST | `/api/v1/auth/logout` | JWT | Blacklist access token, revoke refresh tokens |
| POST | `/api/v1/auth/change-password` | JWT | Change password, invalidates all sessions |

Swagger UI: `http://localhost:8081/swagger-ui.html`

## Quick Test (curl)

**Register:**
```bash
curl -X POST http://localhost:8081/api/v1/auth/register \
  -H "Content-Type: application/json" \
  -d '{"firstName":"John","lastName":"Doe","email":"john@neobank.com","password":"Secure@123","phoneNumber":"9876543210"}'
```

**Login:**
```bash
curl -X POST http://localhost:8081/api/v1/auth/login \
  -H "Content-Type: application/json" \
  -d '{"email":"john@neobank.com","password":"Secure@123"}'
```

**Access protected endpoint:**
```bash
curl -X POST http://localhost:8081/api/v1/auth/change-password \
  -H "Authorization: Bearer <accessToken>" \
  -H "Content-Type: application/json" \
  -d '{"currentPassword":"Secure@123","newPassword":"NewSecure@456"}'
```

**Refresh token:**
```bash
curl -X POST http://localhost:8081/api/v1/auth/refresh \
  -H "Content-Type: application/json" \
  -d '{"refreshToken":"<refreshToken>"}'
```

**Logout:**
```bash
curl -X POST http://localhost:8081/api/v1/auth/logout \
  -H "Authorization: Bearer <accessToken>"
```

## Run Tests
```bash
mvn test
```
Tests use H2 in-memory DB and Mockito-mocked Redis — no external dependencies needed.

## Security Notes for Production
- Replace `JWT_SECRET` with a securely generated 256-bit+ key, injected via a secrets manager (AWS Secrets Manager / K8s Secret) — never commit it
- Set `ddl-auto: validate` (already done) and rely solely on Flyway for schema changes
- Put this service behind the API Gateway; it should not be directly internet-facing in production
- Enable HTTPS/TLS termination at the Ingress or Load Balancer level
