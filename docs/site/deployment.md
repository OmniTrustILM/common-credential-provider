---
sidebar_position: 2
---

# Deployment

The connector is one container backed by a PostgreSQL database. It keeps no state in memory, so
several replicas can share one database.

Image: `hub.omnitrustregistry.com/ilm/common-credential-provider`, public, listening on port 8080,
running as uid 10001 on a read-only root filesystem with a small in-memory `/tmp`.

Before either path below, prepare:

- a PostgreSQL database and a user that may create a schema in it;
- an encryption key in a Kubernetes Secret, as described in [Encryption key](#encryption-key).

## With the ILM operator (recommended)

The ILM operator renders the Deployment, Service and ServiceAccount from one `Connector` resource
and registers the connector with ILM Core once it runs.

1. Create the Secret `common-credential-provider-secret` with the database credentials under the
   keys `username` and `password`, and the Secret `common-credential-provider-encryption` with the
   key `ENCRYPTION_KEY`, in the target namespace:

   ```bash
   kubectl -n <NAMESPACE> create secret generic common-credential-provider-secret \
     --from-literal=username=<DB_USERNAME> --from-literal=password=<DB_PASSWORD>
   key="$(openssl rand -base64 32)" && [ -n "$key" ] && \
     kubectl -n <NAMESPACE> create secret generic common-credential-provider-encryption \
       --from-literal=ENCRYPTION_KEY="$key"
   unset key
   ```

2. Copy the sample `deploy/operator/common-credential-provider.connector.yaml` from the repository
   and replace its placeholders: the namespace, the image tag, the JDBC URL and the Core API URL.
3. Apply it and wait for the resource to report `Running`:

   ```bash
   kubectl apply -f common-credential-provider.connector.yaml
   kubectl -n <NAMESPACE> get connector common-credential-provider
   ```

4. Core registers the connector in the state waiting for approval. An administrator approves it in
   ILM before a vault can use it.

The operator registers the v2 generation only, which serves the Secret Provider. To use the
credential kinds of the v1 Credential Provider, register the same URL once more by hand, as
described in [Integration guide](integration-guide.md#registering-the-connector).

The operator renders a NetworkPolicy for the connector. It admits traffic to the Service port from
every pod in the connector's namespace and from the operator's pods, which check the connector's
health, and drops all other inbound traffic. The connector's API is unauthenticated, so only ILM
Core should reach it:

- Run the connector in Core's namespace, and keep pods that must not read secrets out of that
  namespace; the generated policy admits all of them.
- If Core runs in another namespace, add a NetworkPolicy of your own that admits Core's pods to
  port 8080. NetworkPolicies add up, so the generated one stays in place.
- To replace the generated policy with a narrower one, set `spec.networkPolicy.enabled: false` in
  the `Connector` and apply your own, admitting Core and the operator's pods. The operator deletes
  the policy it created.

The operator does not deregister the connector when the resource is deleted; remove the
registrations in ILM by hand. `deploy/operator/README.md` in the repository has the full procedure
and the placeholders.

## With Helm

The chart is published to `oci://hub.omnitrustregistry.com/ilm-helm/common-credential-provider`.

```bash
kubectl -n ilm create secret generic ccp-database \
  --from-literal=username=<DB_USERNAME> --from-literal=password=<DB_PASSWORD>
key="$(openssl rand -base64 32)" && [ -n "$key" ] && \
  kubectl -n ilm create secret generic common-credential-provider-encryption \
    --from-literal=ENCRYPTION_KEY="$key"
unset key

helm show values --version <CHART_VERSION> oci://hub.omnitrustregistry.com/ilm-helm/common-credential-provider > values.yaml
helm install --namespace ilm --version <CHART_VERSION> -f values.yaml \
  --set database.host=<DB_HOST> --set database.name=<DB_NAME> \
  --set global.database.pgBouncer.enabled=false \
  --set existingSecret=ccp-database \
  --set encryptionKey.existingSecret=common-credential-provider-encryption \
  <RELEASE> oci://hub.omnitrustregistry.com/ilm-helm/common-credential-provider
helm test --namespace ilm <RELEASE>
```

`<RELEASE>` is the Helm release name of your choice, for example `ilm-common-credential-provider`.

Pass `--version` with the chart version to install. Without it, Helm takes the highest version
that is not a pre-release: before the first release of the chart from this repository that is
`0.0.0`, the latest development build. `--version 0.0.0` selects the latest development build.

A development chart (`0.0.0` or `-develop`) defaults to the image of a release that may not exist
yet. Add `--set image.tag=develop-latest --set image.pullPolicy=Always` to run the latest
development image with it.

Database settings:

- The chart builds `JDBC_URL` from `database.host`, `database.port` and `database.name`
  (or the same keys under `global.database`). With `global.database.pgBouncer.enabled`, the
  default, it connects through PgBouncer at `pg-bouncer-service:5432` instead, as in the ILM
  platform chart; turn it off to connect to the database directly.
- `existingSecret` names a Secret with the keys `username` and `password`. Left empty, the chart
  creates `common-credential-provider-secret` from `database.username` and `database.password`,
  which Helm then stores in its release history; prefer `existingSecret`. The name
  `common-credential-provider-secret` itself cannot be given as `existingSecret`.

By default the chart does not register the connector. Let the chart
[register it](#register-the-connector-with-the-chart), or add it in ILM as a connector with the URL
of its Service, `http://common-credential-provider-service.ilm.svc.cluster.local:8080`, and
authentication type none: once as version v2 for the Secret Provider, and once without a version for
the v1 Credential Provider; see [Integration guide](integration-guide.md#registering-the-connector).

By default the chart creates no NetworkPolicy, so every pod in the cluster can reach the
unauthenticated connector API. [Restrict the network access](#restrict-network-access) before you
install it.

`deploy/charts/common-credential-provider/README.md` in the repository lists every chart value and
covers upgrade and uninstall.

### Restrict network access

The connector does not authenticate its callers, so admit only ILM Core. With a chart released after
1.5.0, add this to `values.yaml`. The example fits a platform that its Helm chart installed in the
same namespace:

```yaml
networkPolicy:
  enabled: true
  ingress:
    - podSelector:
        matchLabels:
          app.kubernetes.io/name: platform-core
    - podSelector:
        matchLabels:
          app.kubernetes.io/component: test-connection
```

The second entry admits the pod that `helm test` starts. If you leave out `ingress`, the policy
admits all pods in the namespace. If the ILM operator installed the platform, the label of Core is
`app.kubernetes.io/name: core`.

If Core runs in another namespace, name the namespace and the pods in one entry. An entry with only
a `namespaceSelector` admits every pod of that namespace:

```yaml
    - namespaceSelector:
        matchLabels:
          kubernetes.io/metadata.name: <PLATFORM_NAMESPACE>
      podSelector:
        matchLabels:
          app.kubernetes.io/name: platform-core
```

If the ILM platform chart deploys the connector, set `networkPolicy` under `commonCredentialProvider`
and also admit the job that registers the connectors:

```yaml
    - podSelector:
        matchLabels:
          batch.kubernetes.io/job-name: <PLATFORM_RELEASE>-register-connectors-job
```

A policy takes effect only if the network plugin of the cluster enforces NetworkPolicies.

### Register the connector with the chart

A chart released after 1.5.0 can register the connector after each installation and upgrade, unless
the number of replicas is 0. Add this to `values.yaml`:

```yaml
registration:
  platformUrl: http://core-service.ilm.svc.cluster.local:8080/api
  versions:
    - version: v1
      name: Common-Credential-Connector
    - version: v2
      name: Common-Credential-Connector-v2
```

`platformUrl` is the address of ILM Core with `/api` at the end. If the ILM operator installed the
platform, use the service `core` instead of `core-service`.

A failed registration does not make the installation or the upgrade fail, but Helm waits up to three
minutes while the chart tries again. The log of the job shows the result for one hour:

```bash
kubectl -n ilm logs --tail=-1 \
  -l app.kubernetes.io/component=registration,otilm.com/connector=common-credential-provider
```

It says `Registered` or `Not registered` for each version, with the reason below.
`Already registered` means that the platform already has a connector with this name, or with this
URL and version. A later change of a name or of the URL does not change a connector that is already
registered. An administrator approves the new connectors in ILM.

Keep only the versions you need: v1 is the Credential Provider, and v2 the Secret Provider.

## Configuration reference

The connector reads its configuration from the environment.

<!-- ilm:parameters -->
| Variable | Default | Chart value | Meaning |
|---|---|---|---|
| `JDBC_URL` | none, required | `database.*` | JDBC URL of the PostgreSQL database, for example `jdbc:postgresql://postgres:5432/ilmdb?characterEncoding=UTF-8`. |
| `JDBC_USERNAME` | none, required | `existingSecret`, key `username` | Database user. Read from a Secret. |
| `JDBC_PASSWORD` | none, required | `existingSecret`, key `password` | Database password. Read from a Secret. |
| `ENCRYPTION_KEY` | built-in, public | `encryptionKey.existingSecret`, `encryptionKey.secretKey` | Passphrase from which the key that encrypts stored secrets is derived. Read from a Secret. Required in every real installation; must never change. See [Encryption key](#encryption-key). |
| `DB_SCHEMA` | `common_secret` | `additionalEnv.variables` | Database schema the connector creates and uses. |
| `PORT` | `8080` | `service.port` | Port the connector listens on. Keep it equal to the Service port. |
| `INCLUDE_ERROR` | `always` | `includeError` | `always`, `never` or `on_param`: whether Spring Boot's fallback error response carries the exception message (`on_param`: only when the request asks for it). Error responses from the connector's own exception handlers carry the message regardless. |
| `JAVA_OPTS` | empty | `javaOpts` | Options passed to the Java virtual machine, for example `-Xmx256m`. |
<!-- /ilm:parameters -->

The chart and the operator manifest read the database credentials and the encryption key from
Secrets; neither writes them into the workload.

### Encryption key

The connector encrypts the content of every stored secret with AES-GCM, under a key derived with
PBKDF2 from `ENCRYPTION_KEY`. Any strong string serves; a random value such as the output of
`openssl rand -base64 32` is a good choice.

- **Without a key the connector uses a built-in default that is public in its source code.** Anyone
  with a copy of the database can then read the stored secrets. An installation from the chart
  without `encryptionKey.existingSecret` is in this state.
- **Set the key before the first start.** With Helm, create the Secret and set
  `encryptionKey.existingSecret` (and `encryptionKey.secretKey` if the key in the Secret is not
  `ENCRYPTION_KEY`). With the operator, the manifest's `secretRefs` entry
  `common-credential-provider-encryption` projects the key into `ENCRYPTION_KEY`.
- **Never change the key once secrets are stored.** Secrets stored under one key cannot be read with
  another, and the connector has no re-encryption. Back the key up together with the database, and
  keep it when the connector is removed.
- **The key must not be empty.** Kubernetes accepts a Secret whose `ENCRYPTION_KEY` is empty, but
  the connector refuses to start with an empty or blank key. The commands above stop before
  creating the Secret when key generation fails.
- **When moving an existing installation to `encryptionKey.existingSecret`,** put exactly the key
  it has used so far into the Secret. If the Deployment has no `ENCRYPTION_KEY` entry, that is the
  built-in default, `secrets.encryption.key` in `src/main/resources/application.yml`. Remove any
  `ENCRYPTION_KEY` entry from `additionalEnv.variables` at the same time: that entry
  wins over the Secret.

An installation that already stores secrets under the built-in default must keep it: setting a key
later makes those secrets unreadable. Move such secrets by reading them through ILM, installing a
new connector with its own key and database, and creating them again there.

## Upgrade notes

- The connector migrates its schema with Flyway on start, before it serves requests. The history
  table is `common_secret_schema_history` in the connector's schema. Migrations run out of order
  (`out-of-order`), so a migration added in a maintenance release still applies after a later one.
- Replicas that start together take turns: Flyway holds a database lock while it migrates.
- Back up the database before an upgrade; a migration cannot be undone by downgrading the image.
- **Upgrading from 1.4.x** applies a migration that adds the secret namespace to the primary key.
  A 1.4.x pod reads and deletes secrets by name and type alone, so it must not run beside a 1.5.0
  pod: stop every 1.4.x replica before the first 1.5.0 pod starts.
  - With Helm, scale the Deployment to zero, wait until its pods are gone, then upgrade;
    `helm upgrade` restores the replica count.
    `<RELEASE>` is the name that `helm list --namespace ilm` shows:

    ```bash
    kubectl -n ilm scale deployment common-credential-provider-deployment --replicas=0
    kubectl -n ilm wait --for=delete pod -l app.kubernetes.io/name=common-credential-provider --timeout=120s
    helm upgrade --namespace ilm --version <CHART_VERSION> -f values.yaml <other options> \
      <RELEASE> oci://hub.omnitrustregistry.com/ilm-helm/common-credential-provider
    ```

  - With the operator, a new image tag rolls the Deployment with the apps/v1 default
    `RollingUpdate`, which starts a new pod before the old one stops. Set `spec.strategy.type:
    Recreate` in the `Connector`, either before or together with the new `spec.image.tag`; the
    operator then terminates the old pods before the new one starts.
- Keep `ENCRYPTION_KEY` unchanged across upgrades.

## What a chart cannot do

- It does not approve the connector in ILM, also when the chart
  [registers it](#register-the-connector-with-the-chart).
- It does not create the database, the database user or the encryption key Secret.
- It does not create vaults, vault profiles or credentials; they are created in ILM.
