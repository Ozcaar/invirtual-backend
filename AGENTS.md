# InviRtual backend

## Workflow

- Keep each change focused. Read the affected contracts and implementation, propose files and checks, and wait for approval before editing. Confirm scope changes before proceeding.
- Read-only inspection is allowed. Get explicit authorization before installing dependencies, running builds, checks, servers or migrations, or writing to Git. Report changes, checks performed, pending checks and risks.

## Architecture

- Follow the [project architecture principles](https://linear.app/ozcaar/document/principios-de-arquitectura-api-agnostica-de-eventos-y-plantillas-fb3314b839e4) across all backend domains. Keep shared workflows and public contracts independent of concrete providers, designs and other variants. Isolate specific rules in small typed components using existing conventions.
- Select supported implementations through trusted server references and explicit mappings. Reject unsupported versions and combinations. Preserve strict validation, omitted values and explicit false. Avoid speculative abstractions and dependencies.
- Separate identity, contract versions, concurrency versions and server-authorized capabilities. Distinguish implementation support, permissions and user preferences. Keep private snapshots and secrets out of public responses.
- Preserve historical data, immutable revisions, idempotency, locks and payment recovery. Isolate verified compatibility exceptions and keep transaction boundaries intact.

## API and review

- Write OpenAPI in Spanish. Document public inputs, constraints, defaults, responses and actionable errors. Keep variant-specific details in their schemas. Omit fixtures, internal names, deployment settings and implementation plans.
- Before delivery, check whether adding a variant would require changing general controllers, workflows or operation descriptions. Review DTOs, examples, error messages and historical compatibility alongside the code.

##

- Never modify an already applied Flyway migration.
  Introduce a new versioned migration for subsequent
  schema changes.
