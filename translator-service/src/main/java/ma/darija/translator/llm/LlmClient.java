package ma.darija.translator.llm;

/**
 * Abstraction over a Large Language Model provider.
 */
public interface LlmClient {

    /**
     * Sends a prompt to the model and returns its raw text answer.
     *
     * @param systemInstruction instructions describing the model's role
     * @param userPrompt        the user content
     * @return the generated text
     * @throws LlmException if the provider fails or returns an unusable answer
     */
    String generate(String systemInstruction, String userPrompt) throws LlmException;

    /**
     * Same as {@link #generate} but asks the provider for a JSON answer when it
     * supports a JSON output mode.
     */
    default String generateJson(String systemInstruction, String userPrompt) throws LlmException {
        return generate(systemInstruction, userPrompt);
    }

    /** Human-readable name of the provider/model, e.g. {@code gemini/gemini-2.5-flash}. */
    String name();
}
