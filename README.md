# Fitness Tracker

Django + DRF backend, React (Vite) frontend.

## Running with Docker

```sh
docker compose up -d --build
```

- Web app: http://localhost:8080
- API (direct): http://localhost:8000/api/

The frontend (nginx) serves the built React app and proxies `/api/` to the
backend, mirroring the Vite dev proxy. The backend runs gunicorn and executes
`migrate` + `seed` on startup.

SQLite data lives in `./data/db.sqlite3` (bind-mounted into the container as
`/data/db.sqlite3` via `FITNESS_DB_PATH`). The backend runs `migrate` + `seed`
on startup, so deleting the database and re-running `docker compose up` gives
a fresh, seeded database.

## Backups & restore

```sh
backup/backup.sh              # dump DB to data/backups/fitness-<timestamp>.json (keeps last 10)
backup/restore.sh             # restore the most recent backup
backup/restore.sh <file.json> # restore a specific backup (snapshots current state first)
```

Backups run automatically via cron at 03:00 daily
(`crontab -l`; log at `data/backup.log`).

Stop with `docker compose down` (add `-v` if you ever switch to named volumes).

## Local development (without Docker)

Backend:

```sh
cd backend
../venv/bin/python manage.py runserver  # port 8000
```

Frontend:

```sh
cd frontend
npm run dev  # port 5173, proxies /api to 127.0.0.1:8000
```
