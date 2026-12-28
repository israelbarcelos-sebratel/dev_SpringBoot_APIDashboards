# Segredos no HashiCorp Vault (staging)

Com `VAULT_ROLE_ID` e `VAULT_SECRET_ID` na stack, o serviço lê `secret/dashboards/staging` ao iniciar. Sem `VAULT_ROLE_ID`, valem as
variáveis do Portainer, como antes.

- **No Vault:** `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USER`, `DB_PASSWORD`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MASSIVA_GATEWAY_*` e `GPU_TOKEN` (na stack, `HISTORICO_GPU_TOKEN`). Mesmo nome das variáveis; o valor de lá vence o da stack.
- **Continuam na stack:** `APP_DB_PASSWORD` (o container `app-db` precisa dela), `ADMIN_EMAILS` e os endereços `*_BFF_ORIGIN`.
- **Vault selado, fora ou IDs errados:** o serviço não sobe. Depois de reiniciar o servidor, desbloqueie o Vault primeiro.
  Se ele cair com o serviço no ar, nada acontece.
- **Trocar um valor:** mude no Vault e reinicie o serviço.
- **Voltar ao modo antigo:** preencha as variáveis na stack e apague `VAULT_ROLE_ID`.
- **Quem lê:** `matrix-api` e `native-api` pelo perfil `vault` do Spring; `analise-ligacoes` por `app/vault.py`.
