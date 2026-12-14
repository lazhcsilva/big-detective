package com.loja;

import javax.inject.Inject;
import javax.ejb.Stateless;

@Stateless
public class PedidoService {
    @Inject
    private Pagamento pagamento;

    public String finalizar(Long id) {
        if (id == null) {
            throw new IllegalArgumentException("id");
        }
        return pagamento.processar(buscar(id));
    }

    private String buscar(Long id) {
        return id.toString();
    }

    private String buscar(String codigo) {
        return codigo;
    }

    public String importar(String codigo) {
        return buscar(codigo);
    }

    public void repetir(int restantes) {
        if (restantes > 0) repetir(restantes - 1);
    }

    public void enviar() {
        externo.Fila.publicar();
    }
}
