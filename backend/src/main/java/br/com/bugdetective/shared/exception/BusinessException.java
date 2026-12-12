package br.com.bugdetective.shared.exception;

/** A mensagem é pública e não deve conter dados sensíveis ou detalhes técnicos. */
public class BusinessException extends IllegalArgumentException {
    public BusinessException(String publicMessage) {
        super(publicMessage);
    }
}
