package com.loja;

import javax.ejb.EJB;

public class PedidoBean {
    @EJB
    private PedidoService pedidos;

    public String confirmar(Long id) {
        return pedidos.finalizar(id);
    }
}
