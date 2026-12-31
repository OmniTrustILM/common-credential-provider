---
sidebar_position: 3
---

# Integration guide

The connector has no target system to prepare. This guide registers it in ILM, creates credentials
of each kind, and uses it as a vault for secrets.

## Registering the connector

The connector serves two generations of the connector interface at one URL, and ILM registers each
generation as a connector of its own:

| Registration | Serves | Discovered from |
|---|---|---|
| v2 | Secret Provider: vaults, vault profiles and secrets | `GET /v2/info` |
| v1 | Credential Provider: credential kinds `Basic`, `ApiKey`, `SoftKeyStore` | `GET /v1` |

The ILM operator registers the v2 generation when its manifest keeps the `registration` block.
Register the v1 generation by hand. With Helm, register both, by hand or
[with the chart](deployment.md#register-the-connector-with-the-chart). In the examples below the
connector runs in the namespace `ilm`; with Helm its Service is
`common-credential-provider-service`, with the operator it is `common-credential-provider`.

Through the API, with the Core API URL including its `/api` prefix:

```bash
# v2 generation (Secret Provider); not needed when the operator registered it
curl -X POST -H "Content-Type: application/json" \
  --data '{"name": "Common-Credential-Provider", "version": "v2", "url": "http://common-credential-provider-service.ilm.svc.cluster.local:8080", "authType": "none", "customAttributes": []}' \
  <ILM_CORE_API_URL>/v2/connector/register

# v1 generation (Credential Provider)
curl -X POST -H "Content-Type: application/json" \
  --data '{"name": "Common-Credential-Provider-v1", "url": "http://common-credential-provider-service.ilm.svc.cluster.local:8080", "authType": "none"}' \
  <ILM_CORE_API_URL>/v1/connector/register
```

Through the ILM web interface, open **Connectors**, add a connector with the same URL and
authentication type **No Auth**, once for each generation.

A registered connector waits for approval. An administrator approves each registration in ILM
before credentials or vaults can use it. The connector accepts calls without authentication, so keep
it reachable only from ILM Core. The NetworkPolicy the operator renders admits every pod in the
connector's namespace, and the chart renders one only if you
[enable it](deployment.md#restrict-network-access).

## Creating credentials

A credential holds what another connector or platform object needs to authenticate to a system,
for example the username and password an authority uses for its CA. Create it in ILM on the v1
registration; the connector validates the values and ILM stores them.

Through the ILM web interface, open **Credentials**, add a credential, choose this connector as the
credential provider and pick the kind. The form shows the attributes of the kind:

| Kind | Attributes |
|---|---|
| `Basic` | **Username** (required), **Password** (required, secret) |
| `ApiKey` | **API Key** (required, secret) |
| `SoftKeyStore` | **Key Store Type** (`PKCS12` or `JKS`, required), **Key Store** (file, required), **Key Store Password** (required, secret), and optionally **Trust Store Type**, **Trust Store** (file) and **Trust Store Password** |

For `SoftKeyStore` the connector opens the key store with the password before the credential is
saved, and does the same with the trust store when one is given; a trust store needs all three of
its attributes. A wrong password or type is reported as a validation error.

Through the API, list the attributes of a kind first and then create the credential with them, as
the Core API reference describes for credentials:

```bash
curl <ILM_CORE_API_URL>/v1/connectors/<CONNECTOR_UUID>/attributes/credentialProvider/Basic
```

The credential then appears wherever ILM asks for a credential, for example in the attributes of an
authority whose connector signs in with a username and password.

## Storing secrets

On the v2 registration the connector acts as a vault: ILM stores secrets in it and reads them back.

1. **Create a vault.** In ILM, create a vault on this connector. Its only attribute is
   **Namespace**, optional. Vaults with different namespaces keep their secrets apart; a vault
   without a namespace uses the root scope. Choose the namespace when you create the vault: the
   secrets a vault sees follow from it. The connection check always succeeds, because the store is
   the connector's own database.
2. **Create a vault profile** on the vault. The connector defines no attributes for vault profiles;
   the profile decides who in ILM may use the secrets behind it.
3. **Create secrets** in the vault profile. Pick the secret type and enter its content; the connector
   needs no further attributes for any type. ILM records the vault profile as the secret's source.
4. **Update** a secret in ILM to store new content. The connector keeps the previous content as an
   older version and returns the latest unless ILM asks for a given version. **Delete** removes every
   version.

To isolate teams or environments, create one vault per namespace, for example `team-a` and `team-b`,
and give each team access to the vault profiles of its own vault. A secret named `db-password` can
then exist in both without either team seeing the other's.

## Verification

- `GET /v2/health` on the connector reports `UP` with the state of the database connection;
  `/v2/health/liveness` and `/v2/health/readiness` serve the probes.
- `GET /v2/info` lists the v2 interfaces and `GET /v1` the credential kinds.
- In ILM, both registrations show the connector as connected after approval.
- Creating a secret in a vault and reading its content back through ILM confirms the database and
  the encryption key.

## Known limitations

- Secret rotation is not supported; the connector refuses a rotate request. Update the secret
  instead.
- The connector does not store credentials; ILM Core does. Removing the connector does not remove
  them, but they can no longer be validated.
- The namespace of a vault scopes its secrets. A vault that is recreated with another namespace does
  not see the secrets of the previous one.

## Troubleshooting

| Symptom | Cause and remedy |
|---|---|
| The pod restarts during start-up | The connector cannot reach the database or migrate its schema. The log names the cause: a wrong `JDBC_URL`, wrong credentials, or a user that may not create the schema. |
| Reading a secret fails after a restart, while creating new ones works | `ENCRYPTION_KEY` changed. Restore the key the secrets were stored with; they cannot be read with another. |
| No credential kinds are offered for this connector | Only the v2 generation is registered. Register the v1 generation as shown in [Registering the connector](#registering-the-connector). |
| A secret is not found although it exists | It was created through a vault with another namespace, or without one. Use a vault with the same namespace. |
| A `SoftKeyStore` credential is refused | The key store does not open with the given password and type, or the trust store attributes are incomplete. |
