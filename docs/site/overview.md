---
sidebar_position: 1
---

# Common Credential Provider

The Common Credential Provider gives ILM two things from one container: the basic credential kinds
that other connectors use to authenticate to the systems they manage, and a vault in which ILM can
store secrets. It is a v1 Credential Provider and a v2 Secret Provider.

## What it connects to

Nothing outside the platform. ILM Core calls the connector; the connector calls no other system.

- **Credentials (v1).** The connector defines and validates the attributes of each credential
  kind. ILM Core stores the credential and hands it to the connector or platform object that uses
  it, for example an authority that signs in to a CA with a username and password. The connector
  keeps no copy.
- **Secrets (v2).** The connector stores the secrets ILM writes to it in its own PostgreSQL
  database, encrypted with a key it is given at start, and returns them to ILM on request. Each
  update keeps the previous content as an older version.

## Supported functions

| Item | Value |
|---|---|
| v1 function group | `credentialProvider`, kinds `Basic`, `ApiKey` and `SoftKeyStore` |
| v2 interfaces | `secret` v1, `attributes` v2, `info` v2, `health` v2, `metrics` v1 (feature `openMetrics`) |
| Credential kinds | `Basic`: username and password. `ApiKey`: an API key. `SoftKeyStore`: a key store file (PKCS12 or JKS) with its password, and optionally a trust store with its type and password |
| Secret operations | Create, read (latest or a given version), update (adds a version), delete (all versions) |
| Secret types | Every secret type ILM defines, for example basic authentication, API key, key store, private key, secret key and generic; the connector needs no type-specific attributes |
| Vault attributes | `Namespace`, optional: scopes the secrets of a vault (see below) |

### Namespaces

A vault created on this connector may name a namespace. The namespace is part of a secret's
identity:

- Secrets in one namespace are not visible from, and cannot be changed through, a vault with another
  namespace.
- The same secret name can exist independently in different namespaces.
- A vault without a namespace uses the root scope, which is a namespace of its own: it sees only
  secrets created without a namespace.

Several vaults with different namespaces on one connector therefore keep their secrets apart, as
namespaces do in HashiCorp Vault.

## Requirements

- ILM platform 2.21.0 or later.
- PostgreSQL, reachable from the connector, with a user that may create a schema. The connector
  creates its schema (`common_secret` by default) and migrates it on start.
- An encryption key for the stored secrets, a strong passphrase kept in a Kubernetes Secret. It must
  never change once secrets are stored; see [Deployment](deployment.md#encryption-key).
- Kubernetes on `amd64` or `arm64`, with the ILM operator 1.0.0 or later for the operator path.

## Sizing

The figures are estimates, not measurements.

| Item | Value |
|---|---|
| Replicas | 1 minimum, 2 for high availability |
| Requests of the connector container | CPU `100m`, memory `270M`; no limits |
| Database | `128Mi` to start with; it grows with the number of secret versions |

The database figure assumes about 10,000 stored secret versions of up to 4 KiB each, encrypted
content, attributes and primary-key index included. Credentials take no space: ILM Core stores them.
Key stores and large generic secrets take more per version.

## Limitations

- Secret rotation is not supported; the connector refuses a rotate request. Update the secret instead.
- The vault connection check does nothing: the store is the connector's own database.
- Credentials of the v1 Credential Provider are validated, not stored, by the connector.
- The ILM operator registers only the v2 generation (Secret Provider). The v1 Credential Provider is
  registered by hand; see [Integration guide](integration-guide.md#registering-the-connector).
- Without an encryption key the connector encrypts with a built-in default key that is public in its
  source code. Set a key before the first start.

## Further reading

- [Deployment](deployment.md)
- [Integration guide](integration-guide.md)
