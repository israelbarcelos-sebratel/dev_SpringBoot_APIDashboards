"""Segredos do HashiCorp Vault colocados no ambiente antes de os módulos lerem os.environ (ver docs/VAULT.md).

Sem VAULT_ROLE_ID não faz nada. Com ele, o valor do Vault vence o da stack; se a leitura falhar, o serviço não sobe.
"""
import json
import os
import time
import urllib.error
import urllib.request

CAMINHO = "dashboards/staging"
NOMES = ("DB_HOST", "DB_PORT", "DB_NAME", "DB_USER", "DB_PASSWORD", "GPU_TOKEN", "ANALISE_TOKEN")
# Os processos filhos herdam o ambiente já preenchido: não precisam ir ao Vault de novo.
FEITO = "VAULT_CARREGADO"


def _pedir(url, corpo=None, token=None, tentativas=3, espera=2.0):
    pedido = urllib.request.Request(url, data=json.dumps(corpo).encode() if corpo else None)
    pedido.add_header("Content-Type", "application/json")
    if token:
        pedido.add_header("X-Vault-Token", token)
    for tentativa in range(1, tentativas + 1):
        try:
            with urllib.request.urlopen(pedido, timeout=10) as resposta:
                return json.load(resposta)
        except urllib.error.HTTPError as erro:
            motivo = f"Vault respondeu HTTP {erro.code}"
            if erro.code < 500:
                break
        except OSError:
            motivo = "Vault inacessível"
        if tentativa < tentativas:
            time.sleep(espera)
    # Só o motivo: o corpo da resposta e o pedido não vão para o log.
    raise RuntimeError(f"[vault] {motivo}. O serviço não vai subir.") from None


def carregar(ambiente=os.environ, espera=2.0):
    """Devolve os nomes carregados, nunca os valores."""
    papel = ambiente.get("VAULT_ROLE_ID", "").strip()
    if not papel or ambiente.get(FEITO):
        return []
    endereco = ambiente.get("VAULT_ADDR", "").strip().rstrip("/")
    segredo = ambiente.get("VAULT_SECRET_ID", "").strip()
    if not endereco or not segredo:
        raise RuntimeError("[vault] falta definir VAULT_ADDR ou VAULT_SECRET_ID. O serviço não vai subir.")
    login = _pedir(f"{endereco}/v1/auth/approle/login", {"role_id": papel, "secret_id": segredo}, espera=espera)
    dados = _pedir(f"{endereco}/v1/secret/data/{CAMINHO}", token=login["auth"]["client_token"], espera=espera)
    valores = dados["data"]["data"]
    carregados = [nome for nome in NOMES if valores.get(nome)]
    for nome in carregados:
        ambiente[nome] = str(valores[nome])
    ambiente[FEITO] = "1"
    return carregados
