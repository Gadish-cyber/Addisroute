# Deploy AddisRoute API

This project can host the Spring Boot API on Render and PostgreSQL on Neon. The Render blueprint
builds the root `Dockerfile`; Flyway applies the database schema automatically when the API starts.
The cloud database starts with an empty schema. Transport data must be imported separately from a
verified, properly licensed source.

## 1. Create the Neon database

1. Create a PostgreSQL project at [Neon](https://neon.tech/).
2. In the Neon dashboard, open **Connect** and copy the connection details for the database,
   including its hostname, database name, username, and password.
3. Keep the password private. Do not put database credentials in the Android app or source control.

## 2. Connect the source repository to Render

Render deploys this blueprint from a Git repository. This workspace currently has no Git repository,
so first create or use a private GitHub repository and push the project to it. Do not include
database passwords, import tokens, `.env` files, or Neon connection strings in that repository.

In Render, choose **New → Blueprint**, select the repository, and apply `render.yaml`. The blueprint
creates the `addisroute-api` web service and asks for its four secret environment variables:

| Environment variable | Value |
|---|---|
| `ADDISROUTE_DB_URL` | `jdbc:postgresql://<Neon-host>/<database>?sslmode=require` |
| `ADDISROUTE_DB_USERNAME` | Neon database username |
| `ADDISROUTE_DB_PASSWORD` | Neon database password |
| `ADDISROUTE_IMPORT_API_TOKEN` | A new, long random token for protected data imports |

Use the hostname and database name shown by Neon. Keep `sslmode=require` in the JDBC URL. Generate
the import token locally in PowerShell, for example:

```powershell
[Convert]::ToHexString([Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
```

Paste it directly into Render's secret environment-variable field. Do not send it in chat or commit
it to the repository. The import API remains disabled if the token is unset.

Wait for the Render service to finish building and pass its `/health` check. Its health response
should be `{"status":"ok","database":"connected"}`. Render assigns the public HTTPS address after
the service is created.

## 3. Point the Android app at the deployed API

In AddisRoute, open **Settings → Backend address** and enter the Render HTTPS address, for example
`https://addisroute-api.onrender.com` (use the actual address from the Render dashboard, without a
trailing path). Tap **Test & save**. HTTPS is supported by the Android app's network security
configuration.

## 4. Import transport data

The Neon database is not a copy of the development database and starts empty. Before importing,
prepare data from a documented and licensed source. Use the protected
`POST /api/v1/admin/import/json` or `/api/v1/admin/import/csv` endpoint and send the configured
`X-Import-Token` header. See [`IMPORTING_DATA.md`](IMPORTING_DATA.md) for the formats and validation
rules. Never mark demonstration or unverified records as verified.

## Operations

- The API and database credentials are separate: only Render receives the Neon credentials.
- Flyway creates or updates the schema on API startup; it does not populate transit records.
- Render's free web service may sleep when idle and take time to wake up. Use an always-on plan if
  the app needs consistent response times.
- Back up the Neon database before production data imports or schema changes.
- Keep the API on HTTPS and do not expose the database directly to the public internet.
