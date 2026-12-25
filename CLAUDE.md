# BuildLedger

A small REST API for construction change orders: create a project with a budget,
request a change, approve it, and see the budget update.

This is a portfolio project. Success means a reviewer can run it with one command
and Conner can explain any part of it without notes. Prefer simple, readable code
over clever or complete code.

## Working with Conner

- Conner directs, reviews and tests. Claude writes the code.
- Use plain English and define new terms once.
- Build one layer at a time, in the order under "Layers", then stop for review.
- At the end of each layer:
  1. Explain what each piece does and why, following one real request through it.
  2. Ask 2-3 quiz questions an interviewer might ask. Wait for the answers, then
     correct any gaps.
  3. Suggest one small change for Conner to make without AI.
- Don't start the next layer until Conner says to.

## Git

- Claude may commit, push feature branches and open pull requests without asking.
- Never push to `main`, merge, force-push or rewrite pushed history. Conner merges.
- Ask before creating the GitHub repo or changing its visibility or settings.
- One branch per layer, with small commits that each do one thing.
- Run the full test suite before every push. Never push failing tests.

## Stack

- Java (current LTS), Maven, Jersey (JAX-RS)
- Oracle Database Free, plain JDBC (no ORM, so the SQL stays visible), PL/SQL
- JUnit, with integration tests against a real Oracle container
- Docker Compose, OpenAPI, GitHub Actions

Check current versions and compatibility in official docs before pinning them.
Ask before adding any other dependency.

## Business rules

- A change order belongs to one project and has a description, an amount and a status.
- Allowed status changes: `DRAFT` -> `SUBMITTED` -> `APPROVED` or `REJECTED`.
  Nothing else is allowed.
- Only drafts can be edited, and only by the person who created them.
- Only that person can submit the draft.
- Approval limits by role:
  - `PROJECT_MANAGER`: up to and including $10,000
  - `DIRECTOR`: any amount
- Amounts can be negative (a credit) but not zero. Limits apply to the absolute value.
- Nobody can approve or reject their own change order.
- Current budget = original budget + approved change orders.
- Approval changes the status and writes the history record in one transaction:
  both happen or neither does.
- If two people approve the same order at once, exactly one succeeds.

Ask before adding or changing a rule.

## Where things live

- Jersey resources: HTTP only. Read the request, call a service, return a response.
- Services: input checks and coordination.
- Repositories: all JDBC and SQL.
- PL/SQL package: edit drafts, submit, approve and reject. It is the single authority on status, role
  limits, self-approval and history, and it locks the row. Don't copy these rules
  into Java.

## Code conventions

- Use `BigDecimal` in Java and `NUMBER(14,2)` in Oracle for money. Never `double`.
- Errors return JSON in one consistent format: 400 bad input, 403 not allowed,
  404 not found, 409 wrong status.
- Comments explain why, not what.

## Security

- There is no login. Requests name a made-up user in the `X-Demo-User` header.
  This is not real security, and the README must say so clearly.
- Bind to localhost only. Don't deploy it or use real data.
- Use bind variables for all SQL. Never build SQL by joining strings.
- Keep passwords in a git-ignored `.env`. Commit only `.env.example` with placeholders.
- The app's database user gets only the permissions it needs, never an admin account.
- Never return stack traces or database error text to the caller.

## Tests

Every business rule needs a test, including:
- each blocked status change
- exactly $10,000 and $10,000.01 for a project manager
- self-approval
- two approvals at the same moment
- a failure partway through approval leaving nothing changed

Never weaken or skip a test to make it pass.

## Layers

1. Project setup, Docker Compose and database tables
2. PL/SQL approval package
3. Repositories and services
4. REST endpoints and error handling
5. OpenAPI docs, GitHub Actions, dependency and code scanning
6. README and publishing

Write tests with each layer, not at the end.

## README

- Cover: the problem, how to run it, example requests, a simple diagram, design
  choices, and known limits.
- Include a short, specific "How AI was used" section: Claude wrote most of the
  code; Conner set the rules, reviewed and tested it. Only claim review and testing
  that actually happened.
- Don't claim it is production-ready.

## Out of scope

Logins, a front end, hosting, file uploads, notifications and reports beyond the
project budget. Suggest additions, but don't build them without approval.
