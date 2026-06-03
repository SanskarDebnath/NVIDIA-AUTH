# Nova Agent UI

Browser-based local coding agent with a Spring Boot backend and React/MUI frontend.

## Structure

- `backend/` - Spring Boot API, AI provider calls, file tools, command tools, browser open, Postgres connector.
- `frontend/` - React + MUI dashboard.
- `old/` - archived terminal scripts only. The active app does not load anything from this folder.

## Backend

The backend reads env values from:

1. `backend/.env`
2. root `.env`
3. system environment variables

Run from `backend/`:

```powershell
mvn spring-boot:run
```

Maven must be installed or a Maven wrapper must be added.

## Frontend

Run from `frontend/`:

```powershell
npm install
npm run dev
```

Open `http://localhost:5173`.
