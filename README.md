# SHOWSPHERE – Your World. Your Shows.

A full-stack event discovery and booking application using HTML/CSS/Vanilla JavaScript, Java 21, Spring Boot 3.5.3, Maven, SQLite and a C split-bill executable.

## Requirements
- JDK 21
- Apache Maven 3.9+
- GCC / MinGW-w64 (for the optional C calculation executable)
- Windows 10/11 and VS Code

## Run on Windows
1. Extract this ZIP to a normal writable folder (for example `C:\Users\YOURNAME\Desktop\SHOWSPHERE_NEW`).
2. Open that folder in VS Code.
3. In a terminal, run `java -version`, `javac -version`, and `mvn -version`.
4. Run `cd backend`.
5. Run `mvn spring-boot:run`.
6. Open `http://localhost:8080` in your browser. Spring Boot serves the frontend and API from the same origin.

The SQLite database is created at `backend/showsphere.db` on first startup. The schema and sample event records are initialized from `backend/src/main/resources/schema.sql`. Keep this file to preserve your data; do not delete it to restart the application.

## First administrator
Open `http://localhost:8080/admin.html`. On a fresh database, use the first-admin form. Choose a strong password of at least 12 characters. The endpoint only works while no admin account exists. Then log in at `login.html` and reopen the admin dashboard.

## User workflow
- Register at `register.html` and log in.
- Explore events, open an event, select quantity and confirm booking.
- Use My bookings to print a confirmation or submit a cancellation request.
- Admin reviews cancellation requests. Approval restores the event seats. This app does not process payments or refunds.
- Create a group from an existing booking using its numeric booking ID; enter member names separated by commas. Contributions are allocated in cents so the total is preserved. Update each member's payment status.

## C split-bill module
Compile from the project root:
- Windows MinGW: `gcc c-module\split.c -o c-module\split.exe -lm`
- Run: `c-module\split.exe 1000.00 3`

The Java backend compiles `c-module/split.c` with GCC when a group is created, runs the resulting executable, reads each member contribution and verifies that the contributions sum to the booking total. Keep the project folders together and ensure `gcc` is available on PATH. If GCC is missing, group creation reports a clear server error rather than pretending the C calculation ran.

## API overview
- `POST /api/auth/register`, `/api/auth/login`, `/api/auth/logout`; `GET /api/auth/me`
- `GET /api/events`, `GET /api/events/{id}`
- `POST /api/bookings`, `GET /api/bookings`, `GET /api/bookings/{id}`
- `POST /api/bookings/{id}/cancellation`
- `POST /api/groups`, `GET /api/groups`, `GET /api/groups/{id}`
- `PATCH /api/groups/{groupId}/members/{memberId}`
- `GET /api/notifications`, `PATCH /api/notifications/{id}/read`
- Admin: `/api/admin/*`

## Important security and deployment notes
- Passwords are stored as BCrypt hashes. Session cookies are HttpOnly and SameSite=Lax.
- The first-admin bootstrap endpoint is disabled automatically after an admin exists. Protect the database file and use HTTPS when deployed.
- No payment gateway is connected; booking confirmation means the booking was committed to SQLite, not that payment was collected.
- Cancellation approval does not issue a refund.
- This is a local-development application, not yet production-hardened. Add CSRF protection, HTTPS, rate limiting, audit logging, backups and a formal admin provisioning process before public deployment.

## Test checklist
Perform these checks after starting the server: open home page; register a new user; log in; search/filter events; book tickets and verify the available seat count decreases; view and print booking; create group and verify contribution sum; update a member payment status; request cancellation; log in as admin and approve it; verify booking is cancelled and seats restored; restart server and verify records persist.

## Architecture
Browser pages → same-origin REST API → Spring MVC controller → JdbcTemplate / SQLite. Spring Boot initializes the persistent SQLite schema at startup. The standalone C utility demonstrates the cent-based split algorithm.
