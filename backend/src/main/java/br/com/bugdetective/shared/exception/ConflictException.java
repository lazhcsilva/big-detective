package br.com.bugdetective.shared.exception;

/** A mensagem é pública e não deve conter dados sensíveis ou detalhes técnicos. */
public class ConflictException extends RuntimeException {
    public ConflictException(String publicMessage) {
        super(publicMessage);
    }
}
