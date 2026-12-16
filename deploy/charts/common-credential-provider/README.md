# Common Credential Provider - ILM

> This repository is part of the commercial open-source project ILM. You can find more information about the project at [ILM](https://github.com/OmniTrustILM/ilm) repository, including the contribution guide.

This repository contains [Helm](https://helm.sh/) charts as part of the ILM platform.

## Prerequisites
- Kubernetes 1.19+
- Helm 3.8.0+

## Using this Chart

### Installation

**Add Helm chart repository**

**Create namespace**

We’ll need to define a Kubernetes namespace where the resources created by the Chart should be installed:
```bash
kubectl create namespace ilm
```

**Create `values.yaml`**

> **Note**
> You can also use `--set` options for the helm to apply configuration for the chart.

Copy the default `values.yaml` of the chart version you install and modify the values accordingly:
```bash
helm show values --version <version> oci://hub.omnitrustregistry.com/ilm-helm/common-credential-provider > values.yaml
```
Now edit the `values.yaml` according to your desired stated, see [Configurable parameters](#configurable-parameters) for more information.

**Create the database credentials Secret**

Keep the database credentials out of `values.yaml`: create a Secret with the keys `username` and `password` and name it in `existingSecret`. The inline `database.username` and `database.password` remain for compatibility only; the chart then generates the Secret from them and Helm keeps them in its release history.
```bash
kubectl -n ilm create secret generic ccp-database \
  --from-literal=username=<DB_USERNAME> --from-literal=password=<DB_PASSWORD>
```

**Create the encryption key Secret**

The connector encrypts stored secrets with this key. Without it, it uses a built-in key that is public, and the key cannot be changed once secrets are stored. Back it up together with the database; see [Encryption key](https://github.com/OmniTrustILM/common-credential-provider/blob/main/docs/site/deployment.md#encryption-key).
```bash
key="$(openssl rand -base64 32)" && [ -n "$key" ] && \
  kubectl -n ilm create secret generic common-credential-provider-encryption \
    --from-literal=ENCRYPTION_KEY="$key"
unset key
```

**Install**

For the basic installation, choose a release name, for example `ilm-common-credential-provider`, and run:
```bash
helm install --namespace ilm --version <version> -f values.yaml \
  --set existingSecret=ccp-database \
  --set encryptionKey.existingSecret=common-credential-provider-encryption \
  <RELEASE> oci://hub.omnitrustregistry.com/ilm-helm/common-credential-provider
```

A development chart (`0.0.0` or `-develop`) defaults to the image of a release that may not exist
yet. Add `--set image.tag=develop-latest --set image.pullPolicy=Always` to run the latest
development image with it.

**Save your configuration**

Always make sure you save the `values.yaml` and all `--set` and `--set-file` options you used. You will need to use the same options when you upgrade to new versions with Helm. In case you are changing the configuration, save the new configuration.

### Upgrade

> **Warning**
> Be sure that you always save your previous configuration!

When upgrading from 1.4.x, first stop every 1.4.x pod and wait until they are gone, as described in the [upgrade notes](https://github.com/OmniTrustILM/common-credential-provider/blob/main/docs/site/deployment.md#upgrade-notes).

For upgrading the installation, update your configuration and run the command below with the release name that `helm list --namespace ilm` shows and the same `--set` options as before:
```bash
helm upgrade --namespace ilm --version <version> -f values.yaml <other options> <RELEASE> oci://hub.omnitrustregistry.com/ilm-helm/common-credential-provider
```

- Remove `image.tag` from a `values.yaml` copied from an older chart, or it keeps the old image.
- Add `existingSecret` only after creating that Secret with the current database credentials. An installation that keeps them in `database.username` and `database.password` upgrades without it.
- Do not add a new encryption key to an installation that already stores secrets; they would become unreadable.

### Uninstall

You can use the `helm uninstall` command to uninstall the application:
```bash
helm uninstall --namespace ilm <RELEASE>
```

## Configurable parameters

You can find current values in the [values.yaml](values.yaml).
You can also Specify each parameter using the `--set` or `--set-file` argument to `helm install`.

### Global parameters

Global values are used to define common parameters for the chart and all its sub-charts by exactly the same name.

| Parameter                                 | Default value          | Description                                                        |
|-------------------------------------------|------------------------|--------------------------------------------------------------------|
| global.replicaCount                       | `""`                   | Number of replicas for the application; overrides `replicaCount`   |
| global.image.registry                     | `""`                   | Global docker registry name                                        |
| global.image.repository                   | `""`                   | Global docker image repository name                                |
| global.image.pullSecrets                  | `[]`                   | Global array of secret names for image pull                        |
| global.volumes.ephemeral.type             | `""`                   | Global ephemeral volume type to be used                            |
| global.volumes.ephemeral.sizeLimit        | `""`                   | Global ephemeral volume size limit                                 |
| global.volumes.ephemeral.storageClassName | `""`                   | Global ephemeral volume storage class name for `storage` type      |
| global.volumes.ephemeral.custom           | `{}`                   | Global custom definition of the ephemeral volume for `custom` type |
| global.database.type                      | `""`                   | Type of the database, currently only `postgresql` is supported     |
| global.database.host                      | `""`                   | Host where is the database located                                 |
| global.database.port                      | `""`                   | Port on which is the database listening                            |
| global.database.name                      | `""`                   | Database name                                                      |
| global.database.username                  | `""`                   | Username to access the database                                    |
| global.database.password                  | `""`                   | Password to access the database                                    |
| global.database.pgBouncer.enabled         | `true`                 | Enable pgBouncer for database connection pooling and management    |
| global.database.pgBouncer.host            | `"pg-bouncer-service"` | Host where is the pgBouncer located                                |
| global.database.pgBouncer.port            | `5432`                 | Port on which is the pgBouncer listening                           |
| global.initContainers                     | `[]`                   | Global init containers                                             |
| global.sidecarContainers                  | `[]`                   | Global sidecar containers                                          |
| global.additionalVolumes                  | `[]`                   | Global additional volumes                                          |
| global.additionalVolumeMounts             | `[]`                   | Global additional volume mounts                                    |
| global.additionalPorts                    | `[]`                   | Global additional ports                                            |
| global.additionalEnv.variables            | `[]`                   | Global additional environment variables                            |
| global.additionalEnv.secrets              | `[]`                   | Global additional environment secrets                              |
| global.additionalEnv.configMaps           | `[]`                   | Global additional environment config maps                          |

### Local parameters

The following values may be configured:

| Parameter                                    | Default value                           | Description                                                                                                            |
|----------------------------------------------|-----------------------------------------|------------------------------------------------------------------------------------------------------------------------|
| nameOverride                                 | `common-credential-provider`                            | Override for the chart name. Used as the `app.kubernetes.io/name` selector label value and as input to the fullname helper. Pinned to keep selectors stable across chart renames; changing this requires manual cleanup of existing Deployments. |
| fullnameOverride                             | `""`                                                    | Override for the fully qualified app name.                                                                             |
| image.registry                               | `hub.omnitrustregistry.com`                             | Docker registry name for the image                                                                                     |
| image.repository                             | `ilm`                            | Docker image repository name                                                                                           |
| image.name                                   | `common-credential-provider` | Docker image name                                                                                                      |
| image.tag                                    | `""`                                    | Docker image tag; empty selects the chart's `appVersion`                                                               |
| image.digest                                 | `""`                                    | Docker image digest, will override tag if specified                                                                    |
| image.pullPolicy                             | `IfNotPresent`                          | Image pull policy; use `Always` with a moving tag such as `develop-latest`                                             |
| image.pullSecrets                            | `[]`                                    | Array of secret names for image pull                                                                                   |
| image.command                                | `[]`                                    | Override the default command                                                                                           |
| image.args                                   | `[]`                                    | Override the default args                                                                                              |
| image.securityContext.runAsNonRoot           | `true`                                  | Run the container as non-root user                                                                                     |
| image.securityContext.readOnlyRootFilesystem | `true`                                  | Run the container with read-only root filesystem                                                                       |
| image.resources                              | `{}`                                    | The resources for the container                                                                                        |
| podLabels                                    | `{}`                                    | Labels to be added to the pod                                                                                          |
| podAnnotations                               | `{}`                                    | Annotations to be added to the pod                                                                                     |
| podSecurityContext                           | `{}`                                    | Pod security context                                                                                                   |
| volumes.ephemeral.type                       | `memory`                                | Ephemeral volume type to be used                                                                                       |
| volumes.ephemeral.sizeLimit                  | `"1Mi"`                                 | Ephemeral volume size limit                                                                                            |
| volumes.ephemeral.storageClassName           | `""`                                    | Ephemeral volume storage class name for `storage` type                                                                 |
| volumes.ephemeral.custom                     | `{}`                                    | Custom definition of the ephemeral volume for `custom` type                                                            |
| logging.level                                | `"INFO"`                                | Allowed values are `"INFO"`, `"DEBUG"`, `"WARN"`, `"TRACE"`                                                            |
| service.type                                 | `"ClusterIP"`                           | Type of the service that is exposed                                                                                    |
| service.port                                 | `8080`                                  | Port number of the exposed service                                                                                     |
| javaOpts                                     | `""`                                    | Customize Java system properties                                                                                       |
| serviceAccount.create                        | `true`                                  | Specifies whether a service account should be created                                                                  |
| serviceAccount.annotations                   | `{}`                                    | Annotations to add to the service account                                                                              |
| serviceAccount.name                          | `"common-credential-provider-sa"`       | The name of the service account to use. If not set and create is true, a name is generated using the fullname template |

#### Customization parameters

| Parameter                | Default value | Description                        |
|--------------------------|---------------|------------------------------------|
| initContainers           | `[]`          | Init containers                    |
| sidecarContainers        | `[]`          | Sidecar containers                 |
| additionalVolumes        | `[]`          | Additional volumes                 |
| additionalVolumeMounts   | `[]`          | Additional volume mounts           |
| additionalPorts          | `[]`          | Additional ports                   |
| additionalEnv.variables  | `[]`          | Additional environment variables   |
| additionalEnv.secrets    | `[]`          | Additional environment secrets     |
| additionalEnv.configMaps | `[]`          | Additional environment config maps |

#### Probes parameters

For mode details about probes, see the [Kubernetes documentation](https://kubernetes.io/docs/tasks/configure-pod-container/configure-liveness-readiness-startup-probes/).

| Parameter                                  | Default value | Description                                                                        |
|--------------------------------------------|---------------|------------------------------------------------------------------------------------|
| image.probes.liveness.enabled              | `false`       | Enable/disable liveness probe                                                      |
| image.probes.liveness.custom               | `{}`          | Custom liveness probe command. When defined, it will override the default command  |
| image.probes.liveness.initialDelaySeconds  | `60`          | Initial delay seconds for liveness probe                                           |
| image.probes.liveness.timeoutSeconds       | `5`           | Timeout seconds for liveness probe                                                 |
| image.probes.liveness.periodSeconds        | `10`          | Period seconds for liveness probe                                                  |
| image.probes.liveness.successThreshold     | `1`           | Success threshold for liveness probe                                               |
| image.probes.liveness.failureThreshold     | `3`           | Failure threshold for liveness probe                                               |
| image.probes.readiness.enabled             | `true`        | Enable/disable readiness probe                                                     |
| image.probes.readiness.custom              | `{}`          | Custom readiness probe command. When defined, it will override the default command |
| image.probes.readiness.initialDelaySeconds | `15`          | Initial delay seconds for readiness probe                                          |
| image.probes.readiness.timeoutSeconds      | `5`           | Timeout seconds for readiness probe                                                |
| image.probes.readiness.periodSeconds       | `10`          | Period seconds for readiness probe                                                 |
| image.probes.readiness.successThreshold    | `1`           | Success threshold for readiness probe                                              |
| image.probes.readiness.failureThreshold    | `3`           | Failure threshold for readiness probe                                              |
| image.probes.startup.enabled               | `true`        | Enable/disable startup probe                                                       |
| image.probes.startup.custom                | `{}`          | Custom startup probe command. When defined, it will override the default command   |
| image.probes.startup.initialDelaySeconds   | `15`          | Initial delay seconds for startup probe                                            |
| image.probes.startup.timeoutSeconds        | `5`           | Timeout seconds for startup probe                                                  |
| image.probes.startup.periodSeconds         | `10`          | Period seconds for startup probe                                                   |
| image.probes.startup.successThreshold      | `1`           | Success threshold for startup probe                                                |
| image.probes.startup.failureThreshold      | `45`          | Failure threshold for startup probe                                                |

### Additional parameters

Additional parameters may be found in the [values.yaml](values.yaml) and dependencies.
See dependent charts for the description of available parameters.

## Existing credential Secret

| Parameter | Default | Description |
| --- | --- | --- |
| `existingSecret` | `""` | Namespace-local Secret containing `username`, `password` |
| `encryptionKey.existingSecret` | `""` | Existing Secret holding the key that encrypts stored secrets (`ENCRYPTION_KEY`); empty uses the built-in default key, which is public |
| `encryptionKey.secretKey` | `ENCRYPTION_KEY` | Key in `encryptionKey.existingSecret` that holds the encryption key |

A nonempty name takes precedence over inline credentials and suppresses the matching generated credential Secret. Empty keeps the current generated-Secret behavior. The referenced bundle must exist in the release namespace before the workload starts. Secret contents are not read during rendering; update the workload explicitly after changing external credentials.

Set `encryptionKey.existingSecret` before the first start and never change the key afterwards: secrets stored under one key cannot be read with another.
