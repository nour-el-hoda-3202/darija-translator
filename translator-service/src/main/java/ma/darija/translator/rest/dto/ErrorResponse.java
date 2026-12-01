package ma.darija.translator.rest.dto;

/** JSON error payload. */
public record ErrorResponse(int status, String error, String message) {
}
