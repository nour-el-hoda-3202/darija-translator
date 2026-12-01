package ma.darija.translator.llm;

/** Raised when the LLM provider cannot produce a translation. */
public class LlmException extends Exception {

    public LlmException(String message) {
        super(message);
    }

    public LlmException(String message, Throwable cause) {
        super(message, cause);
    }
}
