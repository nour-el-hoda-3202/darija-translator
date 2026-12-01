package ma.darija.translator;

import ma.darija.translator.security.UserStore;
import ma.darija.translator.service.TranslationService;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UnitTests {

    @Test
    void userStoreValidatesCredentials() {
        UserStore store = new UserStore(Map.of("alice", "pwd"));
        assertTrue(store.validate("alice", "pwd"));
        assertFalse(store.validate("alice", "bad"));
        assertFalse(store.validate("bob", "pwd"));
        assertFalse(store.validate(null, null));
    }

    @Test
    void scriptParsing() {
        assertEquals(TranslationService.Script.ARABIC, TranslationService.Script.parse(null));
        assertEquals(TranslationService.Script.LATIN, TranslationService.Script.parse("Latin"));
        assertEquals(TranslationService.Script.LATIN, TranslationService.Script.parse("arabizi"));
        assertThrows(IllegalArgumentException.class, () -> TranslationService.Script.parse("klingon"));
    }

    @Test
    void serviceCleansLlmOutput() throws Exception {
        TranslationService svc = new TranslationService(new ma.darija.translator.llm.LlmClient() {
            public String generate(String s, String u) {
                return "```\nTranslation: \"صباح الخير\"\n```";
            }

            public String name() {
                return "fake";
            }
        }, 100);
        assertEquals("صباح الخير", svc.translate("Good morning", "English", TranslationService.Script.ARABIC));
    }
}
