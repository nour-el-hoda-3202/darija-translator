package ma.darija.translator.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory identity store. Passwords are kept as SHA-256 digests and compared
 * in constant time.
 */
public class UserStore {

    /** Role granted to every authenticated user; required by the security constraint. */
    public static final String ROLE_USER = "translator-user";

    private final Map<String, byte[]> digests = new ConcurrentHashMap<>();

    public UserStore(Map<String, String> usersAndPasswords) {
        usersAndPasswords.forEach((user, password) -> digests.put(user, sha256(password)));
    }

    /** @return true when the credentials are valid. */
    public boolean validate(String username, String password) {
        if (username == null || password == null) return false;
        byte[] expected = digests.get(username);
        // Always compute a digest to keep timing similar for unknown users.
        byte[] actual = sha256(password);
        return expected != null && MessageDigest.isEqual(expected, actual);
    }

    public Set<String> rolesOf(String username) {
        return Set.of(ROLE_USER);
    }

    public boolean isEmpty() {
        return digests.isEmpty();
    }

    private static byte[] sha256(String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
