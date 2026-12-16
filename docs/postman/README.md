# Postman collection

`common-credential-provider.postman_collection.json` is a manual test collection for this
connector's own HTTP interface. Use it to exercise a locally running connector by hand, with no
ILM Core involved. Import it together with `common-credential-provider.postman_environment.json`
and select the **Common Credential Provider - Local** environment, so the requests resolve
`{{connectorUrl}}` and the scripts save their variables there.

## Starting the connector locally

The connector stores secrets in PostgreSQL, so it needs a database. With Docker, from the
repository root:

```bash
docker network create ccp-local
docker run -d --name ccp-postgres --network ccp-local \
  -e POSTGRES_DB=ccp -e POSTGRES_USER=ccp -e POSTGRES_PASSWORD=ccp \
  postgres:18-alpine

docker build -t common-credential-provider:local .
docker run --rm --name ccp --network ccp-local -p 8080:8080 \
  -e JDBC_URL=jdbc:postgresql://ccp-postgres:5432/ccp \
  -e JDBC_USERNAME=ccp -e JDBC_PASSWORD=ccp \
  -e ENCRYPTION_KEY=local-test-key \
  common-credential-provider:local
```

Or run it without a container against a PostgreSQL on `localhost:5432`:

```bash
JDBC_URL=jdbc:postgresql://localhost:5432/ccp JDBC_USERNAME=ccp JDBC_PASSWORD=ccp \
ENCRYPTION_KEY=local-test-key mvn spring-boot:run
```

The connector creates its schema (`common_secret`, or `DB_SCHEMA`) on startup. `ENCRYPTION_KEY`
encrypts stored secret content. Any non-blank value works for local testing; keep the same value
across restarts if you keep the database.

## Variables

The environment holds no secrets. The request bodies carry only dummy test values.

| Variable | Purpose |
|---|---|
| `connectorUrl` | Base URL of the running connector (default `http://localhost:8080`). |
| `namespace` | Vault namespace the secret requests use. Empty means the root scope; set a name to run the walkthrough in a named scope. |
| `namespaceAttributeUuid` | UUID of the `data_namespace` attribute. Saved again by `GET /v2/attributes`. |
| `secretName` | Name of the walkthrough secret. Set by the create request on every run. |

## Folders

1. **Connector baseline**: info, health and metrics.
2. **Legacy v1 endpoints**: supported functions and health.
3. **Credential provider v1**: attribute definitions and validation for `ApiKey`, `Basic` and
   `SoftKeyStore`. To validate a real key store, put its base64 content and password in the
   request body locally and do not commit them. The request expects HTTP 422 for its dummy key store,
so change that assertion to HTTP 200 for a valid one.
4. **Attributes v2**: the attribute registry and its callback.
5. **Secret provider v1: vaults**: vault, vault profile, secret and rotation attributes.
6. **Secret provider v1: secret walkthrough**: create, read, update, read versions 1 and latest,
   delete, then confirm the secret is gone. Run it in order; it can be run again at any time.

## Running with newman

```bash
npx newman run docs/postman/common-credential-provider.postman_collection.json \
  -e docs/postman/common-credential-provider.postman_environment.json \
  --env-var connectorUrl=http://localhost:8080
```

Add `--env-var namespace=team-a` to run the secret requests in a named scope.
