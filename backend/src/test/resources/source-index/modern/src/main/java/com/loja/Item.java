package com.loja;

public record Item(String codigo) {
    public String rotulo() {
        return switch (codigo) {
            case "A" -> "Ativo";
            default -> codigo;
        };
    }
}
