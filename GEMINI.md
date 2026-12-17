# HComic Backend

Java 21, Spring Boot, PostgreSQL, Redis, Flyway. Code theo package tính năng trong `src/main/java/com/comic/h/`.

## Lệnh (Windows; Linux/macOS dùng `./mvnw`)
- Chạy: `.\mvnw.cmd spring-boot:run`
- Test: `.\mvnw.cmd test`
- Build: `.\mvnw.cmd clean package -DskipTests`
- Docker: `docker compose up -d --build`

## Quy ước (dễ sai nếu không biết)
- Xóa Redis cache: luôn qua `SafeCacheEvictor.evictAfterCommit` (chỉ xóa sau khi DB commit, có try-catch để lỗi Redis không làm fail transaction).
- Schema DB chỉ đổi bằng Flyway (`src/main/resources/db/migration/V*__*.sql`); `ddl-auto=validate`.
- OSIV tắt: truy cập quan hệ lazy phải nằm trong `@Transactional`.
- Ảnh upload: luôn qua `ImageProcessor` (WebP, chất lượng 80%) rồi mới lưu vào `upload/`.
- Quyền sửa truyện: ngoài `@PreAuthorize`, phải gọi `ComicSecurityEvaluator.verifyOwnership`.
- Không trả Entity ra API: dùng DTO + MapStruct (`@Mapper(componentModel = "spring")`).
- OAuth2 & Stateless Auth: lưu authorization request tạm qua `HttpCookieOAuth2AuthorizationRequestRepository` (lưu JSON trên Redis `oauth2:auth_request:<uuid>` TTL 180s, cookie `oauth2_auth_request` chỉ chứa UUID opaque token với `HttpOnly`, `SameSite=Lax`, `Secure` theo request), không dùng `HttpSession` và không dùng Java serialization. `redirect_uri` phải được `OAuth2RedirectUriValidator` kiểm tra theo allowlist `app.oauth2.authorized-redirect-uris` (khớp `scheme`, `host`, `port`); `OAuth2AuthenticationSuccessHandler` chỉ trả one-time `?code=<uuid>` (Redis `oauth2:exchange_code:<code>` TTL 60s) để FE đổi lấy `AuthResponse` qua `POST /api/auth/oauth2/exchange`, không gắn JWT/refresh token lên URL. Scope Google đặt `profile,email`; `OAuth2AuthenticationSuccessHandler` phải xử lý linh hoạt cả `UserPrincipal` lẫn `DefaultOidcUser` để tránh `ClassCastException`. User OAuth2 không có password cục bộ (password nullable); `CustomUserDetailsService` phải fallback chuỗi rỗng `""` tránh `IllegalArgumentException` khi password null.
- Ban user & thu hồi phiên: `JwtAuthenticationFilter` phải kiểm tra `userDetails.isAccountNonLocked() && userDetails.isEnabled()` và trả `403` JSON nếu user bị khóa; `AdminUserServiceImpl.banUser` phải gọi `refreshTokenService.deleteByUser(user)` để thu hồi refresh token ngay lập tức; `AuthServiceImpl.refreshToken` (dùng `noRollbackFor = {ForbiddenException.class, BadRequestException.class}`) và `OAuth2AuthenticationSuccessHandler` phải kiểm tra `Boolean.TRUE.equals(user.getIsBanned())` trước khi cấp token.
- Seed tài khoản khởi tạo: `DataInitializer` chỉ tạo thư mục upload và tài khoản `ADMIN` khi `ADMIN_USERNAME` và `ADMIN_PASSWORD` được cấu hình đầy đủ và mật khẩu đạt chuẩn mạnh (>= 12 ký tự gồm chữ hoa, chữ thường, số, ký tự đặc biệt); tài khoản demo (`user`, `translator`) chỉ seed trong `DevDataInitializer` với `@Profile({"dev", "local"})`.
- CORS & WebSocket STOMP: danh sách origin cho phép cấu hình qua `app.cors.allowed-origins` (`${CORS_ALLOWED_ORIGINS:http://localhost:3000}`) qua `CorsProperties` và áp dụng cho cả `SecurityConfig` lẫn `WebSocketConfig` (không dùng wildcard `*` kèm `allowCredentials(true)`). `WebSocketAuthChannelInterceptor` từ chối frame `CONNECT` (ném `MessageDeliveryException`) nếu có header `Authorization` nhưng token không hợp lệ hoặc user bị khóa/vô hiệu hóa; chỉ cho phép anonymous `SUBSCRIBE` các topic comment công khai (`/topic/comics/*/comments`, `/topic/chapters/*/comments`), còn các destination khác và mọi frame `SEND` đều yêu cầu đã xác thực.
- Docker Compose & Secrets: không hardcode mật khẩu/secret fallback trong `compose.yaml`, `.env.example` hay `README.md`; các biến nhạy cảm (`DB_PASSWORD`, `JWT_SECRET`, `REDIS_PASSWORD`) bắt buộc dùng cú pháp `${VAR:?VAR must be set}` trong `compose.yaml`.
- Security Hardening (SEC-07): `JwtTokenProvider.validateToken` phải catch `SecurityException` và `JwtException` để trả `false` (401) thay vì 500; `ImageProcessor` kiểm tra kích thước ảnh qua `ImageInputStream` + `ImageReader` trước khi decode (tối đa `8000x8000` px và `40 MP`, `max-file-size=15MB`) chống Pixel Bomb DoS; `GlobalExceptionHandler` trả message cố định `"An unexpected internal error occurred"` cho lỗi 500; `application-prod.properties` tắt Swagger/OpenAPI (`springdoc.api-docs.enabled=false`, `springdoc.swagger-ui.enabled=false`), không mở `/h2-console/**` và `GET /api/auth/hello`; `RateLimitingFilter` giới hạn tần suất theo IP trên Redis (fail-open khi Redis lỗi) cho `/api/auth/{login,register,refresh}` (10/phút) và upload ảnh (20/phút); `CustomOAuth2UserService` yêu cầu `email_verified == true` trước khi tự động link tài khoản `LOCAL` theo email.
- Môi trường test: `src/test/resources/application.properties` phải dùng `ddl-auto=update` và tắt Flyway (`spring.flyway.enabled=false`) để tránh Hibernate `create-drop` xóa mất bảng trong DB local làm hỏng lịch sử Flyway.

## Tài liệu
Cấu trúc, entrypoint, luồng chính: `docs/repo_map.md` (chỉ đọc khi cần).