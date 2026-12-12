package br.com.bugdetective.shared.exception;

/** A mensagem é pública e não deve conter dados sensíveis ou detalhes técnicos. */
public class ResourceNotFoundException extends RuntimeException {
    public ResourceNotFoundException(String publicMessage) {
        super(publicMessage);
    }
}
