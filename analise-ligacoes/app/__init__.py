from .vault import carregar as _carregar_vault

# Antes de qualquer módulo do pacote: eles leem os.environ ao serem importados.
_carregar_vault()
