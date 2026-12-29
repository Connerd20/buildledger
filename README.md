# BuildLedger

A small REST API for construction change orders, built with Java and Oracle. Create a
project with a budget, request a change, get it approved, and see the budget update.

This is a learning and portfolio project. It is not production-ready: **it has no
login**, so run it only on your own computer and don't put real data in it.

## The problem

Construction plans change after the budget is agreed. A *change order* is a request to
add work (a cost) or remove it (a credit). Two things need to be reliable:

- Only the right person can approve a change, and only once.
- The budget always matches the changes that were approved.

BuildLedger enforces these rules:

- A change order goes from `DRAFT` to `SUBMITTED`, then to `APPROVED` or `REJECTED`.
  No other status change is allowed.
- Only the person who created a draft can edit or submit it.
- Nobody can approve or reject their own change order.
- A project manager can approve up to and including $10,000. A director can approve any
  amount. A credit counts by its size, so a -$50,000 credit needs a director.
- Current budget = original budget + approved change orders.

## Run it

You need [Docker](https://www.docker.com/products/docker-desktop/) with Docker Compose.
You don't need to install Java, Maven or Oracle.

1. Copy the example settings, then choose your own password in `.env`:

   ```sh
   cp .env.example .env
   ```

2. Start everything:

   ```sh
   docker compose up --build
   ```

The first start downloads Oracle, so it can take a while. It's ready when you see
`BuildLedger is ready on port 8080`.

| Address | What it is |
|---|---|
| http://localhost:8080/projects | The API |
| http://localhost:8081 | The API documentation |

To stop it and **delete everything in its database**, run `docker compose down`. Do this
too if you change the password, because it is only set when the database is created.

## Try it

There are three made-up users: `maria` and `sam` are project managers, and `dana` is a
director. The `X-Demo-User` header says who is making the request.

These examples are for a Mac, Linux or Git Bash terminal. Maria requests a change to
project 1:

```sh
curl -X POST http://localhost:8080/projects/1/change-orders \
  -H "X-Demo-User: maria" -H "Content-Type: application/json" \
  -d '{"description": "Add a second door", "amount": 5000}'
```

The response includes the new change order's `id`. Put that number in place of `ID`:

```sh
# Maria submits it, and Sam approves it
curl -X POST http://localhost:8080/change-orders/ID/submit -H "X-Demo-User: maria"
curl -X POST http://localhost:8080/change-orders/ID/approve -H "X-Demo-User: sam"

# See who did what, and the new budget
curl http://localhost:8080/change-orders/ID/history
curl http://localhost:8080/projects/1
```

If Maria tries to approve her own change order while it is waiting for approval, she gets:

```json
{"status": 403, "message": "You can't approve or reject your own change order"}
```

## API documentation

Every endpoint is described in [docs/openapi.yaml](docs/openapi.yaml). While the project
is running, http://localhost:8081 shows the same file as a readable page. A test fails if
the endpoints in that file don't match the ones in the code.

## Run the tests

This needs the same `.env` file, and starts the database if it isn't running:

```sh
docker compose run --rm test
```

The tests use a real Oracle database and real HTTP requests. They cover the approval
limits to the cent, two people approving at the same moment, and an approval that fails
partway through.

They use the same database as the API and leave some test projects behind. Run
`docker compose down` to clear them.

## How it works

```mermaid
flowchart LR
    caller[Caller] -->|HTTP and JSON| resources[Resources]
    subgraph Java API
        resources --> services[Services]
        services --> repositories[Repositories]
    end
    subgraph Oracle
        package[Approval package] --> tables[(Tables)]
    end
    repositories -->|Edit, submit, approve, reject| package
    repositories -->|Create and read| tables
```

- **Resources** handle HTTP: read the request, call a service, return a response.
- **Services** check the input and run each action as one transaction.
- **Repositories** contain all the SQL in the Java code.
- **The approval package** is PL/SQL, code that runs inside Oracle. It decides whether an
  edit or status change is allowed.

### Built with

- Java 25, Maven and Jersey (REST endpoints), on Java's built-in web server
- Oracle Database Free, PL/SQL and plain JDBC
- JUnit for tests
- Docker Compose, OpenAPI and Swagger UI
- GitHub Actions, CodeQL, OSV-Scanner and Dependabot for automatic checks

### Design decisions

- **The approval rules live in the database, in one place.** The API's database account
  can't change a status or edit an order directly. It has to call the approval package,
  so a mistake in the Java code can't skip the rules.
- **Approving locks the change order.** If two people approve at the same moment, the
  second waits, then is refused because the order is already approved.
- **The status and its history are saved together.** If either fails, neither is saved.
- **The current budget is calculated, never stored,** so it can't become outdated.
- **Money is never stored as a floating-point number,** which can't hold cents exactly.
  It uses `BigDecimal` in Java and `NUMBER(14,2)` in Oracle.
- **Plain JDBC instead of a mapping library** keeps the SQL visible. Values are always
  passed separately from the SQL, so input can't be run as a command.
- **Errors all look the same:** a `status` and a `message`. Unexpected errors are logged,
  and the caller sees only a general message.

## Project layout

| Path | What's there |
|---|---|
| `src/main/java/com/buildledger/web` | Endpoints and error handling |
| `src/main/java/com/buildledger/project` | Projects |
| `src/main/java/com/buildledger/changeorder` | Change orders |
| `src/main/java/com/buildledger/common` | Transactions and input checks |
| `src/test/java/com/buildledger` | Tests |
| `db/init` | Tables, demo data, approval package and the API's database account |
| `docs/openapi.yaml` | API documentation |
| `compose.yaml`, `Dockerfile` | How everything runs |
| `.github` | Automatic tests, security scans and update checks |

## Known limits

- There is no login. Anyone who can reach the API can claim to be any user.
- It uses HTTP, not HTTPS. Docker makes it reachable only from your own computer.
- Users can't be added or changed through the API, and nothing can be deleted.
- Lists return everything at once, with no pages or filters.
- Every request opens a new database connection, which would be slow with many users.
- `docker compose down` deletes the data. There are no backups.
- The database scripts run only when the database is first created, so there is no way
  to upgrade an existing one.

## How AI was used

Claude, an AI assistant, wrote most of the code, tests and documentation, including this
README. The project's author chose what to build and set the business rules. The
instructions Claude worked from are in [CLAUDE.md](CLAUDE.md).
