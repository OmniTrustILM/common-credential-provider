{{/*
What is fixed for this connector and not a choice of the user. The README of chart-lib describes the settings:
https://github.com/OmniTrustILM/helm-common#settings
*/}}
{{- define "common-credential-provider.settings" -}}
{{- /* the default is the chart name, which is an alias with capital letters in the platform chart */}}
containerName: common-credential-provider
names:
  deployment: common-credential-provider-deployment
  service: common-credential-provider-service
  secret: common-credential-provider-secret
testPath: /v1
env:
  - name: PORT
    value: {{ .Values.service.port | quote }}
  - name: LOGGING_LEVEL_COM_OTILM
    value: {{ .Values.logging.level | quote }}
  - name: JAVA_OPTS
    value: {{ .Values.javaOpts | quote }}
  - name: INCLUDE_ERROR
    value: {{ .Values.includeError | quote }}
  {{- if .Values.encryptionKey.existingSecret }}
  - name: ENCRYPTION_KEY
    valueFrom:
      secretKeyRef:
        name: {{ .Values.encryptionKey.existingSecret | quote }}
        key: {{ .Values.encryptionKey.secretKey | default "ENCRYPTION_KEY" | quote }}
  {{- end }}
{{- /* values.yaml has the keys of the older charts, so a key that is missing was set to null by the user */}}
legacyValues: true
database:
  env: jdbc
{{- end -}}
