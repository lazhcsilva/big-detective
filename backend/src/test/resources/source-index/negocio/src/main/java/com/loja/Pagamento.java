package com.loja;

interface Pagamento {
    String processar(String pedido);
}

class Pix implements Pagamento {
    public String processar(String pedido) {
        return pedido;
    }
}

class Cartao implements Pagamento {
    public String processar(String pedido) {
        return pedido;
    }
}
