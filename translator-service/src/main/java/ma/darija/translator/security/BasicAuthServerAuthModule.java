package ma.darija.translator.security;

import jakarta.security.auth.message.AuthException;
import jakarta.security.auth.message.AuthStatus;
import jakarta.security.auth.message.MessageInfo;
import jakarta.security.auth.message.MessagePolicy;
import jakarta.security.auth.message.callback.CallerPrincipalCallback;
import jakarta.security.auth.message.callback.GroupPrincipalCallback;
import jakarta.security.auth.message.module.ServerAuthModule;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import javax.security.auth.Subject;
import javax.security.auth.callback.Callback;
import javax.security.auth.callback.CallbackHandler;
import javax.security.auth.callback.UnsupportedCallbackException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;

/**
 * HTTP Basic authentication implemented as a <b>Jakarta Authentication</b>
 * {@link ServerAuthModule} (Servlet Container Profile).
 * <p>
 * The container calls {@link #validateRequest} before the request reaches the
 * Jakarta REST resource. On success the module hands the caller principal and
 * its groups to the container through the {@link CallbackHandler}, so that
 * {@code SecurityContext#getUserPrincipal()} works inside the resource.
 */
public class BasicAuthServerAuthModule implements ServerAuthModule {

    private static final Class<?>[] SUPPORTED = {HttpServletRequest.class, HttpServletResponse.class};

    private final UserStore users;
    private final String realm;
    private CallbackHandler handler;

    public BasicAuthServerAuthModule(UserStore users, String realm) {
        this.users = users;
        this.realm = realm;
    }

    @Override
    public void initialize(MessagePolicy requestPolicy, MessagePolicy responsePolicy,
                           CallbackHandler handler, Map<String, Object> options) {
        this.handler = handler;
    }

    @Override
    public Class<?>[] getSupportedMessageTypes() {
        return SUPPORTED.clone();
    }

    @Override
    public AuthStatus validateRequest(MessageInfo messageInfo, Subject clientSubject, Subject serviceSubject)
            throws AuthException {
        HttpServletRequest request = (HttpServletRequest) messageInfo.getRequestMessage();
        HttpServletResponse response = (HttpServletResponse) messageInfo.getResponseMessage();

        Credentials credentials = parse(request.getHeader("Authorization"));
        if (credentials != null && users.validate(credentials.username(), credentials.password())) {
            notifyContainer(clientSubject, credentials.username());
            return AuthStatus.SUCCESS;
        }

        if (!isMandatory(messageInfo)) {
            // Public resource: proceed anonymously (empty CallerPrincipalCallback).
            notifyContainer(clientSubject, null);
            return AuthStatus.SUCCESS;
        }

        // Challenge the client. JavaScript clients (extension, mobile app) send
        // "X-Requested-With: XMLHttpRequest": no challenge for them, otherwise the
        // browser would pop up its native login dialog and block the fetch().
        if (!"XMLHttpRequest".equalsIgnoreCase(request.getHeader("X-Requested-With"))) {
            response.setHeader("WWW-Authenticate", "Basic realm=\"" + realm + "\", charset=\"UTF-8\"");
        }
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        try {
            String msg = credentials == null ? "Authentication required" : "Invalid username or password";
            response.getWriter().write("{\"status\":401,\"error\":\"Unauthorized\",\"message\":\"" + msg + "\"}");
        } catch (IOException ignored) {
            // the status code is enough
        }
        return AuthStatus.SEND_CONTINUE;
    }

    @Override
    public AuthStatus secureResponse(MessageInfo messageInfo, Subject serviceSubject) {
        return AuthStatus.SEND_SUCCESS;
    }

    @Override
    public void cleanSubject(MessageInfo messageInfo, Subject subject) {
        if (subject != null) {
            subject.getPrincipals().clear();
        }
    }

    private void notifyContainer(Subject clientSubject, String username) throws AuthException {
        try {
            if (username == null) {
                handler.handle(new Callback[]{new CallerPrincipalCallback(clientSubject, (String) null)});
            } else {
                handler.handle(new Callback[]{
                        new CallerPrincipalCallback(clientSubject, username),
                        new GroupPrincipalCallback(clientSubject, users.rolesOf(username).toArray(String[]::new))
                });
            }
        } catch (IOException | UnsupportedCallbackException e) {
            AuthException ae = new AuthException("Callback handling failed");
            ae.initCause(e);
            throw ae;
        }
    }

    private static boolean isMandatory(MessageInfo messageInfo) {
        Object flag = messageInfo.getMap().get("jakarta.security.auth.message.MessagePolicy.isMandatory");
        // When the container does not tell us, be secure by default.
        return flag == null || Boolean.parseBoolean(String.valueOf(flag));
    }

    /** Parses an {@code Authorization: Basic base64(user:password)} header. */
    static Credentials parse(String header) {
        if (header == null || !header.regionMatches(true, 0, "Basic ", 0, 6)) {
            return null;
        }
        try {
            String decoded = new String(Base64.getDecoder().decode(header.substring(6).trim()), StandardCharsets.UTF_8);
            int idx = decoded.indexOf(':');
            if (idx <= 0) return null;
            return new Credentials(decoded.substring(0, idx), decoded.substring(idx + 1));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    record Credentials(String username, String password) {
    }
}
