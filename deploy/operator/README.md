# Deploying common-credential-provider with the ILM operator

This directory holds a `Connector` custom-resource manifest
(`common-credential-provider.connector.yaml`) for deploying this connector
into a Kubernetes cluster where the ILM operator manages its lifecycle, as an
alternative to the Helm chart at
[`deploy/charts/common-credential-provider`](../charts/common-credential-provider)
(see [Relation to the Helm chart](#relation-to-the-helm-chart) below for
which to use when).

From one `Connector` object the operator renders a Deployment, a Service,
and a dedicated ServiceAccount, then keeps them converged. When the
manifest's `registration` block is present, the operator also registers the
connector with ILM Core once it reports `Running`, using the connector's
own in-cluster Service URL
(`http://<name>.<namespace>.svc.cluster.local:<port>`); Core discovers the
Secret Provider interface by calling `GET /v2/info`.

The operator registers the v2 generation of the connector only. The same
connector also serves the v1 Credential Provider (credential kinds `Basic`,
`ApiKey` and `SoftKeyStore`); register it by hand as described in
[4. Register the v1 Credential Provider](#4-register-the-v1-credential-provider).

## 1. Prepare the prerequisites

The image `hub.omnitrustregistry.com/ilm/common-credential-provider` is
public, so the cluster needs no pull secret.

The connector stores secrets in PostgreSQL. Create a database and a user
that may create a schema in it; on its first start the connector creates the
schema named by `DB_SCHEMA` (`common_secret` by default) and migrates it.

Create the two Secrets the manifest's `secretRefs` name, in the target
namespace. The database credentials, with the keys the Helm chart's own
Secret uses:

```bash
kubectl -n <NAMESPACE> create secret generic common-credential-provider-secret \
  --from-literal=username=<DB_USERNAME> \
  --from-literal=password=<DB_PASSWORD>
```

The key that encrypts the stored secrets, any strong passphrase:

```bash
kubectl -n <NAMESPACE> create secret generic common-credential-provider-encryption \
  --from-literal=ENCRYPTION_KEY="$(openssl rand -base64 32)"
```

Create the encryption key before the first start and keep it for the life of
the database: back it up with the database, and never change it. Secrets
stored under one key cannot be read with another. Without the Secret the pod
does not start; if `ENCRYPTION_KEY` is removed from the manifest, the
connector falls back to a built-in default key that is public in the source
code.

## 2. Install the ILM operator and its CRDs

The `Connector` CRD and its controller live in the ILM operator's own
repository; install them there first if the target cluster does not
already have them. Confirm the CRD is present:

```bash
kubectl get crd connectors.otilm.com
```

## 3. Apply the Connector CR

Edit `common-credential-provider.connector.yaml`, replacing every
`<PLACEHOLDER>` (see [Placeholders](#placeholders) below), then:

```bash
kubectl apply -f common-credential-provider.connector.yaml
kubectl -n <NAMESPACE> get connector common-credential-provider
kubectl -n <NAMESPACE> get deploy,pods,svc -l app.kubernetes.io/name=common-credential-provider
```

Watch it become `Running` and, if `registration` is set, registered:

```bash
kubectl -n <NAMESPACE> logs deploy/common-credential-provider -f
```

The connector migrates its schema before it serves requests and stops when
it cannot reach the database, so a pod that restarts during start-up usually
cannot reach PostgreSQL with the given `JDBC_URL` and credentials; the log
says which.

## 4. Register the v1 Credential Provider

Register the same Service URL a second time, without a version, so that Core
also discovers the v1 Credential Provider through `GET /v1`. Through the ILM
UI, add a connector with the URL
`http://common-credential-provider.<NAMESPACE>.svc.cluster.local:8080` and
authentication type `None`; or through the API:

```bash
curl -X POST -H "Content-Type: application/json" \
  --data '{"name": "Common-Credential-Provider-v1", "url": "http://common-credential-provider.<NAMESPACE>.svc.cluster.local:8080", "authType": "none"}' \
  <ILM_CORE_API_URL>/v1/connector/register
```

Then follow
[`docs/site/integration-guide.md`](../../docs/site/integration-guide.md) to
create credentials and vaults.

## Relation to the Helm chart

Both deployment paths set the same environment variables; they differ only
in who reconciles the resulting Deployment:

- Use the Helm chart at
  [`deploy/charts/common-credential-provider`](../charts/common-credential-provider)
  for a normal Kubernetes deployment managed with `helm install`/`helm
  upgrade`. The chart builds `JDBC_URL` from its `database` values, creates
  `common-credential-provider-secret` from them unless `existingSecret` names
  another Secret, and reads `ENCRYPTION_KEY` from the Secret named by
  `encryptionKey.existingSecret`.
- Use this `Connector` manifest when the ILM operator manages the
  connector's lifecycle instead, for example alongside other connectors and
  platform components the operator already owns in the same cluster.

## Placeholders

| Placeholder | Meaning |
|---|---|
| `<NAMESPACE>` | Target Kubernetes namespace for the Connector, e.g. `ilm`. |
| `<IMAGE_TAG>` | The image tag to deploy, e.g. a released version such as `1.5.0`. |
| `<JDBC_URL>` | JDBC URL of the PostgreSQL database, e.g. `jdbc:postgresql://postgres.ilm.svc:5432/ilmdb?characterEncoding=UTF-8`. |
| `<DB_USERNAME>`, `<DB_PASSWORD>` | Database credentials stored in `common-credential-provider-secret`. |
| `<ILM_CORE_API_URL>` | ILM Core's base API URL, `/api` prefix included, e.g. `http://core.<PLATFORM_NAMESPACE>.svc.cluster.local:8080/api`. Required only when the manifest's `registration` block is kept. |

## Notes

- `spec.service.port` must equal the `PORT` value in `spec.env`; the
  connector's registered URL is built from `service.port`.
- Health probe paths are `/v2/health/liveness` and `/v2/health/readiness`;
  metrics are served at `/v1/metrics`.
- Registration runs once. The operator does not deregister on CR delete;
  remove the Core-side connector registrations by hand if the CR is deleted.
- Deleting the CR leaves the database and both Secrets in place. Keep the
  encryption key as long as the database holds secrets.
